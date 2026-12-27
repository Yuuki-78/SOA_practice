package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.typesafe.config.Config;
import models.ProductReport;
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

/** Tạo và truy vấn số liệu bán hàng theo sản phẩm gắn với báo cáo đơn hàng. */
@With(JwtAction.class)
public class ProductReportController extends Controller {

    @Inject
    Database db;

    @Inject
    WSClient ws;

    @Inject
    Config config;

    /**
     * Liệt kê các dòng báo cáo sản phẩm, bản ghi mới nhất trước.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @return mảng JSON chứa các báo cáo sản phẩm
     */
    public Result getAllProductReports(Http.Request request) {
        List<ProductReport> reports = new ArrayList<>();
        
        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM product_reports ORDER BY id DESC")) {
            
            while (rs.next()) {
                ProductReport report = new ProductReport(
                    rs.getInt("id"),
                    rs.getInt("order_report_id"),
                    rs.getInt("product_id"),
                    rs.getInt("total_sold"),
                    rs.getInt("current_stock"),
                    rs.getBigDecimal("revenue"),
                    rs.getBigDecimal("cost"),
                    rs.getBigDecimal("profit")
                );
                reports.add(report);
            }
            
            return ok(Json.toJson(reports));
            
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi lấy danh sách báo cáo sản phẩm: " + e.getMessage()));
        }
    }

    /**
     * Lấy một dòng báo cáo sản phẩm theo ID.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @param id ID báo cáo sản phẩm
     * @return dữ liệu báo cáo dạng JSON hoặc HTTP 404 nếu không tìm thấy
     */
    public Result getProductReportById(Http.Request request, Integer id) {
        try (Connection conn = db.getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT * FROM product_reports WHERE id = ?")) {
            
            stmt.setInt(1, id);
            ResultSet rs = stmt.executeQuery();
            
            if (rs.next()) {
                ProductReport report = new ProductReport(
                    rs.getInt("id"),
                    rs.getInt("order_report_id"),
                    rs.getInt("product_id"),
                    rs.getInt("total_sold"),
                    rs.getInt("current_stock"),
                    rs.getBigDecimal("revenue"),
                    rs.getBigDecimal("cost"),
                    rs.getBigDecimal("profit")
                );
                return ok(Json.toJson(report));
            } else {
                return notFound(Json.newObject().put("error", "Không tìm thấy báo cáo sản phẩm"));
            }
            
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi lấy báo cáo sản phẩm: " + e.getMessage()));
        }
    }

    /**
     * Lưu số liệu bán hàng theo sản phẩm và lấy tồn kho hiện tại từ ProductService.
     *
     * @param request yêu cầu JSON chứa ID báo cáo đơn và số liệu sản phẩm
     * @return kết quả tạo báo cáo dưới dạng bất đồng bộ
     */
    public CompletionStage<Result> createProductReport(Http.Request request) {
        JsonNode json = request.body().asJson();
        if (json == null || !json.path("order_report_id").canConvertToInt()) {
            return completed(badRequest(Json.newObject()
                .put("error", "Thiếu order_report_id hoặc dữ liệu JSON không hợp lệ")));
        }
        int orderReportId = json.get("order_report_id").asInt();
        if (orderReportId <= 0) {
            return completed(badRequest(Json.newObject().put("error", "order_report_id phải lớn hơn 0")));
        }

        JsonNode products = json.has("products") ? json.get("products") : Json.newArray().add(json);
        if (!products.isArray() || products.isEmpty()) {
            return completed(badRequest(Json.newObject().put("error", "products phải là danh sách không rỗng")));
        }

        List<ProductReportInput> inputs = new ArrayList<>();
        for (JsonNode product : products) {
            if (!product.path("product_id").canConvertToInt()
                || !product.path("total_sold").canConvertToInt()
                || !product.hasNonNull("revenue")
                || !product.hasNonNull("cost")) {
                return completed(badRequest(Json.newObject()
                    .put("error", "Mỗi sản phẩm cần product_id, total_sold, revenue và cost")));
            }
            int productId = product.get("product_id").asInt();
            int totalSold = product.get("total_sold").asInt();
            BigDecimal revenue;
            BigDecimal cost;
            try {
                revenue = new BigDecimal(product.get("revenue").asText());
                cost = new BigDecimal(product.get("cost").asText());
            } catch (NumberFormatException e) {
                return completed(badRequest(Json.newObject().put("error", "revenue hoặc cost không hợp lệ")));
            }
            if (productId <= 0 || totalSold <= 0 || revenue.signum() < 0 || cost.signum() < 0) {
                return completed(badRequest(Json.newObject()
                    .put("error", "Thông tin báo cáo sản phẩm không hợp lệ")));
            }
            inputs.add(new ProductReportInput(productId, totalSold, revenue, cost));
        }

        try (Connection conn = db.getConnection();
             PreparedStatement check = conn.prepareStatement(
                 "SELECT id FROM orders_reports WHERE id = ?")) {
            check.setInt(1, orderReportId);
            try (ResultSet result = check.executeQuery()) {
                if (!result.next()) {
                    return completed(notFound(Json.newObject()
                        .put("error", "Không tìm thấy báo cáo đơn hàng")));
                }
            }
        } catch (SQLException e) {
            return completed(internalServerError(Json.newObject()
                .put("error", "Lỗi khi kiểm tra báo cáo đơn hàng: " + e.getMessage())));
        }

        String productServiceUrl = config.getString("productservice.url");
        String authHeader = request.header("Authorization").orElse("");
        List<CompletionStage<ProductStock>> lookups = new ArrayList<>();
        for (ProductReportInput input : inputs) {
            lookups.add(getCurrentStock(productServiceUrl, authHeader, input.productId));
        }

        return CompletableFuture.allOf(
            lookups.stream()
                .map(CompletionStage::toCompletableFuture)
                .toArray(CompletableFuture[]::new)
        ).thenApply(ignored -> {
            List<ProductStock> stocks = new ArrayList<>();
            for (CompletionStage<ProductStock> lookup : lookups) {
                ProductStock stock = lookup.toCompletableFuture().join();
                if (stock.error != null) {
                    return badGateway(Json.newObject().put("error", stock.error));
                }
                stocks.add(stock);
            }

            return persistProductReports(orderReportId, inputs, stocks);
        });
    }

    private CompletionStage<ProductStock> getCurrentStock(
        String productServiceUrl, String authHeader, int productId
    ) {
        return ws.url(productServiceUrl + "/products/" + productId)
            .addHeader("Authorization", authHeader)
            .get()
            .handle((response, failure) -> {
                if (failure != null) {
                    return new ProductStock(-1, "Không thể giao tiếp với ProductService");
                }
                JsonNode product = response.asJson();
                if (response.getStatus() != 200 || !product.path("quantity").canConvertToInt()) {
                    return new ProductStock(-1, "Không lấy được tồn kho sản phẩm id " + productId);
                }
                return new ProductStock(product.get("quantity").asInt(), null);
            });
    }

    private Result persistProductReports(
        int orderReportId, List<ProductReportInput> inputs, List<ProductStock> stocks
    ) {
        try (Connection conn = db.getConnection()) {
            conn.setAutoCommit(false);
            try {
                List<Integer> ids = new ArrayList<>();
                try (PreparedStatement insert = conn.prepareStatement(
                    "INSERT INTO product_reports " +
                    "(order_report_id, product_id, total_sold, current_stock, revenue, cost, profit) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                    for (int index = 0; index < inputs.size(); index++) {
                        ProductReportInput input = inputs.get(index);
                        insert.setInt(1, orderReportId);
                        insert.setInt(2, input.productId);
                        insert.setInt(3, input.totalSold);
                        insert.setInt(4, stocks.get(index).quantity);
                        insert.setBigDecimal(5, input.revenue);
                        insert.setBigDecimal(6, input.cost);
                        insert.setBigDecimal(7, input.revenue.subtract(input.cost));
                        insert.executeUpdate();
                        try (ResultSet keys = insert.getGeneratedKeys()) {
                            if (!keys.next()) {
                                throw new SQLException("Không nhận được ID báo cáo sản phẩm");
                            }
                            ids.add(keys.getInt(1));
                        }
                    }
                }
                conn.commit();

                if (ids.size() == 1) {
                    return created(Json.newObject()
                        .put("message", "Tạo báo cáo sản phẩm thành công")
                        .put("id", ids.get(0))
                        .put("order_report_id", orderReportId));
                }
                ObjectNode response = Json.newObject()
                    .put("message", "Tạo các báo cáo sản phẩm thành công")
                    .put("order_report_id", orderReportId);
                response.set("ids", Json.toJson(ids));
                return created(response);
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi tạo báo cáo sản phẩm: " + e.getMessage()));
        }
    }

    private static CompletionStage<Result> completed(Result result) {
        return CompletableFuture.completedFuture(result);
    }

    private Result badGateway(JsonNode body) {
        return status(502, body);
    }

    private static class ProductReportInput {
        private final int productId;
        private final int totalSold;
        private final BigDecimal revenue;
        private final BigDecimal cost;

        private ProductReportInput(int productId, int totalSold, BigDecimal revenue, BigDecimal cost) {
            this.productId = productId;
            this.totalSold = totalSold;
            this.revenue = revenue;
            this.cost = cost;
        }
    }

    private static class ProductStock {
        private final int quantity;
        private final String error;

        private ProductStock(int quantity, String error) {
            this.quantity = quantity;
            this.error = error;
        }
    }

    /**
     * Xóa một dòng báo cáo sản phẩm.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @param id ID báo cáo sản phẩm
     * @return kết quả xóa hoặc HTTP 404 nếu không tìm thấy báo cáo
     */
    public Result deleteProductReport(Http.Request request, Integer id) {
        try (Connection conn = db.getConnection();
             PreparedStatement stmt = conn.prepareStatement("DELETE FROM product_reports WHERE id = ?")) {
            
            stmt.setInt(1, id);
            int affectedRows = stmt.executeUpdate();
            
            if (affectedRows > 0) {
                return ok(Json.newObject().put("message", "Xóa báo cáo sản phẩm thành công"));
            } else {
                return notFound(Json.newObject().put("error", "Không tìm thấy báo cáo sản phẩm"));
            }
            
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi xóa báo cáo sản phẩm: " + e.getMessage()));
        }
    }
}
