package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import com.typesafe.config.Config;
import models.Order;
import play.db.Database;
import play.libs.Json;
import play.libs.ws.WSClient;
import play.mvc.*;

import javax.inject.Inject;
import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Quản lý đơn hàng và vòng đời các trạng thái chờ xử lý (pending), hoàn thành (completed), đã hủy (cancelled). */
@With(JwtAction.class)
public class OrderController extends Controller {

    @Inject
    Database db;

    @Inject
    WSClient ws;

    @Inject
    Config config;

    /** @return danh sách đơn hàng, sắp xếp theo thời điểm tạo mới nhất trước */
    public Result getAllOrders(Http.Request request) {
        List<Order> orders = new ArrayList<>();
        
        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM orders ORDER BY created_at DESC")) {
            
            while (rs.next()) {
                Order order = new Order(
                    rs.getInt("id"),
                    rs.getString("customer_name"),
                    rs.getString("customer_email"),
                    rs.getBigDecimal("total_amount"),
                    rs.getString("status"),
                    rs.getTimestamp("created_at"),
                    rs.getTimestamp("updated_at")
                );
                orders.add(order);
            }
            
            return ok(Json.toJson(orders));
            
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi lấy danh sách đơn hàng: " + e.getMessage()));
        }
    }

    /**
     * Lấy thông tin một đơn hàng theo ID.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @param id ID đơn hàng
     * @return dữ liệu đơn hàng dạng JSON hoặc HTTP 404 nếu không tìm thấy
     */
    public Result getOrderById(Http.Request request, Integer id) {
        try (Connection conn = db.getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT * FROM orders WHERE id = ?")) {
            
            stmt.setInt(1, id);
            ResultSet rs = stmt.executeQuery();
            
            if (rs.next()) {
                Order order = new Order(
                    rs.getInt("id"),
                    rs.getString("customer_name"),
                    rs.getString("customer_email"),
                    rs.getBigDecimal("total_amount"),
                    rs.getString("status"),
                    rs.getTimestamp("created_at"),
                    rs.getTimestamp("updated_at")
                );
                return ok(Json.toJson(order));
            } else {
                return notFound(Json.newObject().put("error", "Không tìm thấy đơn hàng"));
            }
            
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi lấy thông tin đơn hàng: " + e.getMessage()));
        }
    }

    /**
     * Tạo đơn hàng ở trạng thái pending từ thông tin liên hệ của khách hàng.
     *
     * @param request yêu cầu JSON chứa {@code customer_name} và {@code customer_email}
     * @return kết quả tạo đơn kèm ID đơn hàng mới
     */
    public Result createOrder(Http.Request request) {
        JsonNode json = request.body().asJson();
        
        if (json == null || !json.hasNonNull("customer_name") || !json.hasNonNull("customer_email")) {
            return badRequest(Json.newObject()
                .put("error", "customer_name và customer_email là bắt buộc"));
        }
        
        String customerName = json.get("customer_name").asText();
        String customerEmail = json.get("customer_email").asText();
        if (customerName.isBlank() || customerEmail.isBlank() || !customerEmail.contains("@")) {
            return badRequest(Json.newObject().put("error", "Thông tin khách hàng không hợp lệ"));
        }
        
        try (Connection conn = db.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                 "INSERT INTO orders (customer_name, customer_email, total_amount, status) VALUES (?, ?, ?, ?)",
                 Statement.RETURN_GENERATED_KEYS)) {
            
            stmt.setString(1, customerName);
            stmt.setString(2, customerEmail);
            stmt.setBigDecimal(3, BigDecimal.ZERO);
            stmt.setString(4, "pending");
            
            int affectedRows = stmt.executeUpdate();
            
            if (affectedRows > 0) {
                ResultSet generatedKeys = stmt.getGeneratedKeys();
                if (generatedKeys.next()) {
                    int newId = generatedKeys.getInt(1);
                    return created(Json.newObject()
                        .put("message", "Tạo đơn hàng thành công")
                        .put("id", newId));
                }
            }
            
            return internalServerError(Json.newObject().put("error", "Không thể tạo đơn hàng"));
            
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi tạo đơn hàng: " + e.getMessage()));
        }
    }

    /**
     * Cập nhật trạng thái đơn pending và hoàn lại tồn kho nếu đơn bị hủy.
     *
     * @param request yêu cầu JSON chứa trạng thái cần chuyển
     * @param id ID đơn hàng
     * @return kết quả cập nhật trạng thái dưới dạng bất đồng bộ
     */
    public CompletionStage<Result> updateOrder(Http.Request request, Integer id) {
        JsonNode json = request.body().asJson();
        
        if (json == null || !json.hasNonNull("status")) {
            return completed(badRequest(Json.newObject().put("error", "status là bắt buộc")));
        }
        String status = json.get("status").asText();
        if (!"pending".equalsIgnoreCase(status)
            && !"completed".equalsIgnoreCase(status)
            && !"cancelled".equalsIgnoreCase(status)) {
            return completed(badRequest(Json.newObject()
                .put("error", "status chỉ được là pending, completed hoặc cancelled")));
        }

        OrderState order;
        try {
            order = loadOrder(id);
            if (order == null) {
                return completed(notFound(Json.newObject().put("error", "Không tìm thấy đơn hàng")));
            }
            if ("completed".equalsIgnoreCase(status) && order.items.isEmpty()) {
                return completed(conflict(Json.newObject()
                    .put("error", "Không thể hoàn tất đơn hàng chưa có sản phẩm")));
            }
            if (order.status.equalsIgnoreCase(status)) {
                return completed(ok(Json.newObject().put("message", "Trạng thái đơn hàng không thay đổi")));
            }
            if (!"pending".equalsIgnoreCase(order.status)) {
                return completed(status(409, Json.newObject()
                    .put("error", "Chỉ được chuyển đơn pending sang trạng thái khác")));
            }
        } catch (SQLException e) {
            return completed(internalServerError(Json.newObject()
                .put("error", "Lỗi khi đọc đơn hàng: " + e.getMessage())));
        }

        String authHeader = request.header("Authorization").orElse("");
        CompletionStage<InventoryRelease> release = "cancelled".equalsIgnoreCase(status)
            ? releaseInventory(order.items, authHeader)
            : CompletableFuture.completedFuture(new InventoryRelease());

        return release.thenCompose(result -> {
            if (result.error != null) {
                return completed(result.error);
            }
            try (Connection conn = db.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(
                     "UPDATE orders SET status = ?, updated_at = GETDATE() WHERE id = ? AND status = 'pending'")) {
                stmt.setString(1, status.toLowerCase());
                stmt.setInt(2, id);
                if (stmt.executeUpdate() == 1) {
                    return completed(ok(Json.newObject().put("message", "Cập nhật đơn hàng thành công")));
                }
                return compensateAndRespond(result.changes, authHeader,
                    conflict(Json.newObject().put("error", "Đơn hàng đã được cập nhật đồng thời")));
            } catch (SQLException e) {
                return compensateAndRespond(result.changes, authHeader,
                    internalServerError(Json.newObject().put("error", "Lỗi khi cập nhật đơn hàng: " + e.getMessage())));
            }
        });
    }

    /**
     * Xóa đơn hàng; hoàn lại tồn kho trước nếu đơn vẫn ở trạng thái pending.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @param id ID đơn hàng
     * @return kết quả xóa dưới dạng bất đồng bộ
     */
    public CompletionStage<Result> deleteOrder(Http.Request request, Integer id) {
        OrderState order;
        try {
            order = loadOrder(id);
            if (order == null) {
                return completed(notFound(Json.newObject().put("error", "Không tìm thấy đơn hàng")));
            }
        } catch (SQLException e) {
            return completed(internalServerError(Json.newObject()
                .put("error", "Lỗi khi đọc đơn hàng: " + e.getMessage())));
        }

        String authHeader = request.header("Authorization").orElse("");
        CompletionStage<InventoryRelease> release = "pending".equalsIgnoreCase(order.status)
            ? releaseInventory(order.items, authHeader)
            : CompletableFuture.completedFuture(new InventoryRelease());

        return release.thenCompose(result -> {
            if (result.error != null) {
                return completed(result.error);
            }
            try (Connection conn = db.getConnection();
                 PreparedStatement stmt = conn.prepareStatement("DELETE FROM orders WHERE id = ?")) {
                stmt.setInt(1, id);
                if (stmt.executeUpdate() == 1) {
                    return completed(ok(Json.newObject().put("message", "Xóa đơn hàng thành công")));
                }
                return compensateAndRespond(result.changes, authHeader,
                    notFound(Json.newObject().put("error", "Không tìm thấy đơn hàng")));
            } catch (SQLException e) {
                return compensateAndRespond(result.changes, authHeader,
                    internalServerError(Json.newObject().put("error", "Lỗi khi xóa đơn hàng: " + e.getMessage())));
            }
        });
    }

    private OrderState loadOrder(int orderId) throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement orderStmt = conn.prepareStatement("SELECT status FROM orders WHERE id = ?")) {
            orderStmt.setInt(1, orderId);
            try (ResultSet orderResult = orderStmt.executeQuery()) {
                if (!orderResult.next()) {
                    return null;
                }
                List<StockLine> items = new ArrayList<>();
                try (PreparedStatement itemStmt = conn.prepareStatement(
                    "SELECT product_id, quantity FROM order_items WHERE order_id = ?")) {
                    itemStmt.setInt(1, orderId);
                    try (ResultSet itemResult = itemStmt.executeQuery()) {
                        while (itemResult.next()) {
                            items.add(new StockLine(itemResult.getInt("product_id"), itemResult.getInt("quantity")));
                        }
                    }
                }
                return new OrderState(orderResult.getString("status"), items);
            }
        }
    }

    private CompletionStage<InventoryRelease> releaseInventory(List<StockLine> items, String authHeader) {
        CompletionStage<InventoryRelease> stage =
            CompletableFuture.completedFuture(new InventoryRelease());
        String productServiceUrl = config.getString("productservice.url");
        for (StockLine item : items) {
            stage = stage.thenCompose(result -> {
                if (result.error != null) {
                    return completed(result);
                }
                CompletionStage<InventoryRelease> adjustment = ws.url(productServiceUrl + "/products/" + item.productId)
                    .addHeader("Authorization", authHeader)
                    .get()
                    .thenCompose(productResponse -> {
                        if (productResponse.getStatus() != 200
                            || !productResponse.asJson().path("quantity").canConvertToInt()) {
                            return rollbackRelease(result, authHeader,
                                "Không thể lấy tồn kho để hoàn lại đơn hàng");
                        }
                        int previousQuantity = productResponse.asJson().get("quantity").asInt();
                        return updateProductQuantity(
                            productServiceUrl, authHeader, item.productId, previousQuantity + item.quantity
                        ).thenCompose(updateResponse -> {
                            if (updateResponse.getStatus() != 200) {
                                return rollbackRelease(result, authHeader,
                                    "Không thể hoàn lại tồn kho của đơn hàng");
                            }
                            result.changes.add(new StockChange(item.productId, previousQuantity));
                            return completed(result);
                        });
                    });
                return adjustment.handle((updated, failure) -> {
                    if (failure != null) {
                        return rollbackRelease(result, authHeader,
                            "Không thể giao tiếp với ProductService: " + failure.getMessage());
                    }
                    return completed(updated);
                }).thenCompose(next -> next);
            });
        }
        return stage;
    }

    private CompletionStage<InventoryRelease> rollbackRelease(InventoryRelease result, String authHeader, String error) {
        result.error = badGateway(Json.newObject().put("error", error));
        return restoreInventory(result.changes, authHeader, result.changes.size() - 1)
            .thenApply(restored -> {
                if (!restored) {
                    result.error = internalServerError(Json.newObject()
                        .put("error", "Không thể hoàn lại toàn bộ tồn kho sau khi thao tác thất bại"));
                }
                result.changes.clear();
                return result;
            });
    }

    private CompletionStage<Result> compensateAndRespond(
        List<StockChange> changes, String authHeader, Result originalError
    ) {
        return restoreInventory(changes, authHeader, changes.size() - 1)
            .thenApply(restored -> restored
                ? originalError
                : internalServerError(Json.newObject()
                    .put("error", "Thao tác đơn hàng thất bại và không thể khôi phục tồn kho")));
    }

    private CompletionStage<Boolean> restoreInventory(
        List<StockChange> changes, String authHeader, int index
    ) {
        if (index < 0) {
            return CompletableFuture.completedFuture(true);
        }
        StockChange change = changes.get(index);
        String productServiceUrl = config.getString("productservice.url");
        return updateProductQuantity(productServiceUrl, authHeader, change.productId, change.previousQuantity)
            .handle((response, failure) -> failure == null && response.getStatus() == 200)
            .thenCompose(restored -> restored
                ? restoreInventory(changes, authHeader, index - 1)
                : CompletableFuture.completedFuture(false));
    }

    private CompletionStage<play.libs.ws.WSResponse> updateProductQuantity(
        String productServiceUrl, String authHeader, int productId, int quantity
    ) {
        return ws.url(productServiceUrl + "/products/" + productId)
            .addHeader("Authorization", authHeader)
            .put(Json.newObject().put("quantity", quantity));
    }

    private static <T> CompletionStage<T> completed(T value) {
        return CompletableFuture.completedFuture(value);
    }

    private Result conflict(JsonNode body) {
        return status(409, body);
    }

    private Result badGateway(JsonNode body) {
        return status(502, body);
    }

    private static class OrderState {
        private final String status;
        private final List<StockLine> items;

        private OrderState(String status, List<StockLine> items) {
            this.status = status;
            this.items = items;
        }
    }

    private static class StockLine {
        private final int productId;
        private final int quantity;

        private StockLine(int productId, int quantity) {
            this.productId = productId;
            this.quantity = quantity;
        }
    }

    private static class StockChange {
        private final int productId;
        private final int previousQuantity;

        private StockChange(int productId, int previousQuantity) {
            this.productId = productId;
            this.previousQuantity = previousQuantity;
        }
    }

    private static class InventoryRelease {
        private final List<StockChange> changes = new ArrayList<>();
        private Result error;
    }
}
