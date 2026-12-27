package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import com.typesafe.config.Config;
import models.OrderItem;
import play.db.Database;
import play.libs.Json;
import play.libs.ws.WSClient;
import play.libs.ws.WSResponse;
import play.mvc.*;

import javax.inject.Inject;
import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Quản lý chi tiết đơn hàng và đồng bộ thay đổi tồn kho với ProductService. */
@With(JwtAction.class)
public class OrderItemController extends Controller {

    @Inject
    Database db;

    @Inject
    WSClient ws;

    @Inject
    Config config;

    /**
     * Liệt kê toàn bộ chi tiết đơn hàng.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @return mảng JSON chứa các chi tiết đơn hàng
     */
    public Result getAllOrderItems(Http.Request request) {
        List<OrderItem> items = new ArrayList<>();

        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM order_items ORDER BY id DESC")) {
            while (rs.next()) {
                items.add(mapOrderItem(rs));
            }
            return ok(Json.toJson(items));
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi lấy danh sách mặt hàng: " + e.getMessage()));
        }
    }

    /**
     * Lấy một chi tiết đơn hàng theo ID.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @param id ID chi tiết đơn hàng
     * @return dữ liệu chi tiết đơn dạng JSON hoặc HTTP 404 nếu không tìm thấy
     */
    public Result getOrderItemById(Http.Request request, Integer id) {
        try (Connection conn = db.getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT * FROM order_items WHERE id = ?")) {
            stmt.setInt(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return ok(Json.toJson(mapOrderItem(rs)));
                }
            }
            return notFound(Json.newObject().put("error", "Không tìm thấy mặt hàng"));
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi lấy thông tin mặt hàng: " + e.getMessage()));
        }
    }

    /**
     * Thêm sản phẩm vào đơn pending sau khi kiểm tra và trừ tồn kho.
     * Tên sản phẩm, giá bán và giá vốn được chụp từ ProductService tại thời điểm thêm.
     *
     * @param request yêu cầu JSON chứa {@code order_id}, {@code product_id} và {@code quantity}
     * @return kết quả tạo chi tiết đơn dưới dạng bất đồng bộ
     */
    public CompletionStage<Result> createOrderItem(Http.Request request) {
        JsonNode json = request.body().asJson();
        if (json == null
            || !json.path("order_id").canConvertToInt()
            || !json.path("product_id").canConvertToInt()
            || !json.path("quantity").canConvertToInt()) {
            return completed(badRequest(Json.newObject()
                .put("error", "order_id, product_id và quantity là bắt buộc")));
        }

        int orderId = json.get("order_id").asInt();
        int productId = json.get("product_id").asInt();
        int quantity = json.get("quantity").asInt();
        if (orderId <= 0 || productId <= 0 || quantity <= 0) {
            return completed(badRequest(Json.newObject()
                .put("error", "ID và số lượng phải lớn hơn 0")));
        }

        try {
            if (!isPendingOrder(orderId)) {
                return completed(notFound(Json.newObject()
                    .put("error", "Không tìm thấy đơn hàng đang chờ xử lý")));
            }
        } catch (SQLException e) {
            return completed(internalServerError(Json.newObject()
                .put("error", "Lỗi khi kiểm tra đơn hàng: " + e.getMessage())));
        }

        String authHeader = request.header("Authorization").orElse("");
        String productServiceUrl = config.getString("productservice.url");
        return ws.url(productServiceUrl + "/products/" + productId)
            .addHeader("Authorization", authHeader)
            .get()
            .thenCompose(productResponse -> {
                if (productResponse.getStatus() != 200) {
                    return completed(badGateway(Json.newObject()
                        .put("error", "Không thể lấy thông tin sản phẩm từ ProductService")));
                }

                JsonNode product = productResponse.asJson();
                if (!product.path("quantity").canConvertToInt()
                    || !product.hasNonNull("price")
                    || !product.hasNonNull("cost")
                    || !product.hasNonNull("name")) {
                    return completed(badGateway(Json.newObject()
                        .put("error", "ProductService trả về dữ liệu sản phẩm không hợp lệ")));
                }

                int stock = product.get("quantity").asInt();
                if (stock < quantity) {
                    return completed(badRequest(Json.newObject()
                        .put("error", "Sản phẩm không đủ tồn kho")
                        .put("available_quantity", stock)));
                }

                BigDecimal unitPrice = new BigDecimal(product.get("price").asText());
                BigDecimal unitCost = new BigDecimal(product.get("cost").asText());
                if (unitPrice.signum() < 0 || unitCost.signum() < 0) {
                    return completed(badGateway(Json.newObject()
                        .put("error", "Giá sản phẩm không hợp lệ")));
                }

                return updateProductQuantity(productServiceUrl, authHeader, productId, stock - quantity)
                    .thenCompose(stockResponse -> {
                        if (stockResponse.getStatus() != 200) {
                            return completed(badGateway(Json.newObject()
                                .put("error", "Không thể cập nhật tồn kho sản phẩm")));
                        }

                        try {
                            int itemId = insertOrderItem(
                                orderId,
                                productId,
                                product.get("name").asText(),
                                quantity,
                                unitPrice,
                                unitCost
                            );
                            return completed(created(Json.newObject()
                                .put("message", "Tạo mặt hàng thành công")
                                .put("id", itemId)));
                        } catch (SQLException e) {
                            return updateProductQuantity(productServiceUrl, authHeader, productId, stock)
                                .handle((restoreResponse, restoreFailure) -> {
                                    if (restoreFailure != null || restoreResponse.getStatus() != 200) {
                                        return internalServerError(Json.newObject()
                                            .put("error", "Không lưu được mặt hàng và không thể hoàn lại tồn kho"));
                                    }
                                    return internalServerError(Json.newObject()
                                        .put("error", "Lỗi khi tạo mặt hàng: " + e.getMessage()));
                                });
                        }
                    });
            })
            .exceptionally(failure -> badGateway(Json.newObject()
                .put("error", "Không thể giao tiếp với ProductService: " + failure.getMessage())));
    }

    /**
     * Cập nhật chi tiết đơn pending và điều chỉnh tồn kho theo phần chênh lệch số lượng.
     *
     * @param request yêu cầu JSON chứa số lượng mới và, nếu là quản trị viên, giá bán tùy chọn
     * @param id ID chi tiết đơn hàng
     * @return kết quả cập nhật dưới dạng bất đồng bộ
     */
    public CompletionStage<Result> updateOrderItem(Http.Request request, Integer id) {
        JsonNode json = request.body().asJson();
        if (json == null || (!json.has("quantity") && !json.has("unit_price"))) {
            return completed(badRequest(Json.newObject()
                .put("error", "Cần cung cấp quantity hoặc unit_price")));
        }
        if (json.has("quantity") && !json.get("quantity").canConvertToInt()) {
            return completed(badRequest(Json.newObject().put("error", "quantity không hợp lệ")));
        }

        OrderItemData item;
        try {
            item = findOrderItem(id);
            if (item == null) {
                return completed(notFound(Json.newObject().put("error", "Không tìm thấy mặt hàng")));
            }
            if (!isPendingOrder(item.orderId)) {
                return completed(conflict(Json.newObject()
                    .put("error", "Chỉ được sửa mặt hàng của đơn đang chờ xử lý")));
            }
        } catch (SQLException e) {
            return completed(internalServerError(Json.newObject()
                .put("error", "Lỗi khi đọc mặt hàng: " + e.getMessage())));
        }

        int quantity = json.has("quantity") ? json.get("quantity").asInt() : item.quantity;
        if (quantity <= 0) {
            return completed(badRequest(Json.newObject().put("error", "quantity phải lớn hơn 0")));
        }
        BigDecimal unitPrice;
        try {
            unitPrice = json.has("unit_price")
                ? new BigDecimal(json.get("unit_price").asText())
                : item.unitPrice;
        } catch (NumberFormatException e) {
            return completed(badRequest(Json.newObject().put("error", "unit_price không hợp lệ")));
        }
        if (unitPrice.signum() < 0) {
            return completed(badRequest(Json.newObject().put("error", "unit_price không được âm")));
        }

        int quantityDelta = quantity - item.quantity;
        if (quantityDelta == 0) {
            return updateOrderItemInDatabase(item, quantity, unitPrice)
                .handle((updated, failure) -> {
                    if (failure != null) {
                        return internalServerError(Json.newObject()
                            .put("error", "Lỗi khi cập nhật mặt hàng: " + failure.getMessage()));
                    }
                    return updated
                        ? ok(Json.newObject().put("message", "Cập nhật mặt hàng thành công"))
                        : internalServerError(Json.newObject().put("error", "Không thể cập nhật mặt hàng"));
                });
        }

        String authHeader = request.header("Authorization").orElse("");
        String productServiceUrl = config.getString("productservice.url");
        return ws.url(productServiceUrl + "/products/" + item.productId)
            .addHeader("Authorization", authHeader)
            .get()
            .thenCompose(productResponse -> {
                if (productResponse.getStatus() != 200
                    || !productResponse.asJson().path("quantity").canConvertToInt()) {
                    return completed(badGateway(Json.newObject()
                        .put("error", "Không thể lấy tồn kho từ ProductService")));
                }

                int stock = productResponse.asJson().get("quantity").asInt();
                int updatedStock = stock - quantityDelta;
                if (updatedStock < 0) {
                    return completed(badRequest(Json.newObject()
                        .put("error", "Sản phẩm không đủ tồn kho")
                        .put("available_quantity", stock)));
                }

                return updateProductQuantity(productServiceUrl, authHeader, item.productId, updatedStock)
                    .thenCompose(stockResponse -> {
                        if (stockResponse.getStatus() != 200) {
                            return completed(badGateway(Json.newObject()
                                .put("error", "Không thể cập nhật tồn kho sản phẩm")));
                        }
                        return updateOrderItemInDatabase(item, quantity, unitPrice)
                            .handle((updated, failure) -> failure == null && updated)
                            .thenCompose(updated -> {
                                if (updated) {
                                    return completed(ok(Json.newObject()
                                        .put("message", "Cập nhật mặt hàng thành công")));
                                }
                                return restoreStockAfterFailure(
                                    productServiceUrl, authHeader, item.productId, stock,
                                    "Không thể lưu mặt hàng và tồn kho đã được hoàn lại"
                                );
                            });
                    });
            })
            .exceptionally(failure -> badGateway(Json.newObject()
                .put("error", "Không thể giao tiếp với ProductService: " + failure.getMessage())));
    }

    /**
     * Xóa chi tiết khỏi đơn pending và hoàn lại số lượng vào kho.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @param id ID chi tiết đơn hàng
     * @return kết quả xóa dưới dạng bất đồng bộ
     */
    public CompletionStage<Result> deleteOrderItem(Http.Request request, Integer id) {
        OrderItemData item;
        try {
            item = findOrderItem(id);
            if (item == null) {
                return completed(notFound(Json.newObject().put("error", "Không tìm thấy mặt hàng")));
            }
            if (!isPendingOrder(item.orderId)) {
                return completed(conflict(Json.newObject()
                    .put("error", "Chỉ được xóa mặt hàng của đơn đang chờ xử lý")));
            }
        } catch (SQLException e) {
            return completed(internalServerError(Json.newObject()
                .put("error", "Lỗi khi đọc mặt hàng: " + e.getMessage())));
        }

        String authHeader = request.header("Authorization").orElse("");
        String productServiceUrl = config.getString("productservice.url");
        return ws.url(productServiceUrl + "/products/" + item.productId)
            .addHeader("Authorization", authHeader)
            .get()
            .thenCompose(productResponse -> {
                if (productResponse.getStatus() != 200
                    || !productResponse.asJson().path("quantity").canConvertToInt()) {
                    return completed(badGateway(Json.newObject()
                        .put("error", "Không thể lấy tồn kho để hoàn lại sản phẩm")));
                }

                int stock = productResponse.asJson().get("quantity").asInt();
                return updateProductQuantity(
                    productServiceUrl, authHeader, item.productId, stock + item.quantity
                ).thenCompose(stockResponse -> {
                    if (stockResponse.getStatus() != 200) {
                        return completed(badGateway(Json.newObject()
                            .put("error", "Không thể hoàn lại tồn kho sản phẩm")));
                    }
                    return deleteOrderItemFromDatabase(item)
                        .handle((deleted, failure) -> failure == null && deleted)
                        .thenCompose(deleted -> {
                            if (deleted) {
                                return completed(ok(Json.newObject()
                                    .put("message", "Xóa mặt hàng thành công")));
                            }
                            return restoreStockAfterFailure(
                                productServiceUrl, authHeader, item.productId, stock,
                                "Không thể xóa mặt hàng và tồn kho đã được khôi phục"
                            );
                        });
                });
            })
            .exceptionally(failure -> badGateway(Json.newObject()
                .put("error", "Không thể giao tiếp với ProductService: " + failure.getMessage())));
    }

    private int insertOrderItem(int orderId, int productId, String productName, int quantity,
                                BigDecimal unitPrice, BigDecimal unitCost) throws SQLException {
        try (Connection conn = db.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int itemId;
                try (PreparedStatement stmt = conn.prepareStatement(
                    "INSERT INTO order_items " +
                    "(order_id, product_id, product_name, quantity, unit_price, unit_cost, total_price) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                    stmt.setInt(1, orderId);
                    stmt.setInt(2, productId);
                    stmt.setString(3, productName);
                    stmt.setInt(4, quantity);
                    stmt.setBigDecimal(5, unitPrice);
                    stmt.setBigDecimal(6, unitCost);
                    stmt.setBigDecimal(7, unitPrice.multiply(BigDecimal.valueOf(quantity)));
                    stmt.executeUpdate();
                    try (ResultSet keys = stmt.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("Không nhận được ID mặt hàng");
                        }
                        itemId = keys.getInt(1);
                    }
                }
                updateOrderTotalAmount(conn, orderId);
                conn.commit();
                return itemId;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    private CompletionStage<Boolean> updateOrderItemInDatabase(
        OrderItemData item, int quantity, BigDecimal unitPrice
    ) {
        return CompletableFuture.supplyAsync(() -> {
            try (Connection conn = db.getConnection()) {
                conn.setAutoCommit(false);
                try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE order_items SET quantity = ?, unit_price = ?, total_price = ? WHERE id = ?")) {
                    stmt.setInt(1, quantity);
                    stmt.setBigDecimal(2, unitPrice);
                    stmt.setBigDecimal(3, unitPrice.multiply(BigDecimal.valueOf(quantity)));
                    stmt.setInt(4, item.id);
                    if (stmt.executeUpdate() != 1) {
                        conn.rollback();
                        return false;
                    }
                    updateOrderTotalAmount(conn, item.orderId);
                    conn.commit();
                    return true;
                } catch (SQLException e) {
                    conn.rollback();
                    throw e;
                }
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        });
    }

    private CompletionStage<Boolean> deleteOrderItemFromDatabase(OrderItemData item) {
        return CompletableFuture.supplyAsync(() -> {
            try (Connection conn = db.getConnection()) {
                conn.setAutoCommit(false);
                try (PreparedStatement stmt = conn.prepareStatement("DELETE FROM order_items WHERE id = ?")) {
                    stmt.setInt(1, item.id);
                    if (stmt.executeUpdate() != 1) {
                        conn.rollback();
                        return false;
                    }
                    updateOrderTotalAmount(conn, item.orderId);
                    conn.commit();
                    return true;
                } catch (SQLException e) {
                    conn.rollback();
                    throw e;
                }
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        });
    }

    private CompletionStage<Result> restoreStockAfterFailure(
        String productServiceUrl, String authHeader, int productId, int previousStock, String successMessage
    ) {
        return updateProductQuantity(productServiceUrl, authHeader, productId, previousStock)
            .handle((response, failure) -> {
                if (failure != null || response.getStatus() != 200) {
                    return internalServerError(Json.newObject()
                        .put("error", "Thao tác đơn hàng thất bại và không thể khôi phục tồn kho"));
                }
                return internalServerError(Json.newObject().put("error", successMessage));
            });
    }

    private CompletionStage<WSResponse> updateProductQuantity(
        String productServiceUrl, String authHeader, int productId, int quantity
    ) {
        return ws.url(productServiceUrl + "/products/" + productId)
            .addHeader("Authorization", authHeader)
            .put(Json.newObject().put("quantity", quantity));
    }

    private boolean isPendingOrder(int orderId) throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT status FROM orders WHERE id = ?")) {
            stmt.setInt(1, orderId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() && "pending".equalsIgnoreCase(rs.getString("status"));
            }
        }
    }

    private OrderItemData findOrderItem(int id) throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT * FROM order_items WHERE id = ?")) {
            stmt.setInt(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new OrderItemData(
                    rs.getInt("id"),
                    rs.getInt("order_id"),
                    rs.getInt("product_id"),
                    rs.getInt("quantity"),
                    rs.getBigDecimal("unit_price")
                );
            }
        }
    }

    private void updateOrderTotalAmount(Connection conn, int orderId) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
            "UPDATE orders SET total_amount = " +
            "(SELECT ISNULL(SUM(total_price), 0) FROM order_items WHERE order_id = ?) WHERE id = ?")) {
            stmt.setInt(1, orderId);
            stmt.setInt(2, orderId);
            if (stmt.executeUpdate() != 1) {
                throw new SQLException("Không thể cập nhật tổng tiền đơn hàng");
            }
        }
    }

    private OrderItem mapOrderItem(ResultSet rs) throws SQLException {
        return new OrderItem(
            rs.getInt("id"),
            rs.getInt("order_id"),
            rs.getInt("product_id"),
            rs.getString("product_name"),
            rs.getInt("quantity"),
            rs.getBigDecimal("unit_price"),
            rs.getBigDecimal("unit_cost"),
            rs.getBigDecimal("total_price")
        );
    }

    private static CompletionStage<Result> completed(Result result) {
        return CompletableFuture.completedFuture(result);
    }

    private Result badGateway(JsonNode body) {
        return status(502, body);
    }

    private Result conflict(JsonNode body) {
        return status(409, body);
    }

    private static class OrderItemData {
        private final int id;
        private final int orderId;
        private final int productId;
        private final int quantity;
        private final BigDecimal unitPrice;

        private OrderItemData(int id, int orderId, int productId, int quantity, BigDecimal unitPrice) {
            this.id = id;
            this.orderId = orderId;
            this.productId = productId;
            this.quantity = quantity;
            this.unitPrice = unitPrice;
        }
    }
}
