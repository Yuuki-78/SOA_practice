package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import com.typesafe.config.Config;
import models.OrderReport;
import play.db.Database;
import play.libs.Json;
import play.libs.ws.WSClient;
import play.mvc.Controller;
import play.mvc.Http;
import play.mvc.Result;
import play.mvc.With;

import javax.inject.Inject;
import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionStage;

/** Tạo và truy vấn báo cáo tài chính được tính từ các đơn đã hoàn thành. */
@With(JwtAction.class)
public class OrderReportController extends Controller {

    @Inject
    Database db;

    @Inject
    WSClient ws;

    @Inject
    Config config;

    /**
     * Liệt kê báo cáo đơn hàng, bản ghi mới nhất trước.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @return mảng JSON chứa các báo cáo đơn hàng
     */
    public Result getAllOrderReports(Http.Request request) {
        List<OrderReport> reports = new ArrayList<>();
        
        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM orders_reports ORDER BY created_at DESC")) {
            
            while (rs.next()) {
                OrderReport report = new OrderReport(
                    rs.getInt("id"),
                    rs.getInt("order_id"),
                    rs.getBigDecimal("total_revenue"),
                    rs.getBigDecimal("total_cost"),
                    rs.getBigDecimal("total_profit"),
                    rs.getTimestamp("created_at")
                );
                reports.add(report);
            }
            
            return ok(Json.toJson(reports));
            
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi lấy danh sách báo cáo: " + e.getMessage()));
        }
    }

    /**
     * Lấy báo cáo đơn hàng theo ID báo cáo.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @param id ID báo cáo
     * @return dữ liệu báo cáo dạng JSON hoặc HTTP 404 nếu không tìm thấy
     */
    public Result getOrderReportById(Http.Request request, Integer id) {
        try (Connection conn = db.getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT * FROM orders_reports WHERE id = ?")) {
            
            stmt.setInt(1, id);
            ResultSet rs = stmt.executeQuery();
            
            if (rs.next()) {
                OrderReport report = new OrderReport(
                    rs.getInt("id"),
                    rs.getInt("order_id"),
                    rs.getBigDecimal("total_revenue"),
                    rs.getBigDecimal("total_cost"),
                    rs.getBigDecimal("total_profit"),
                    rs.getTimestamp("created_at")
                );
                return ok(Json.toJson(report));
            } else {
                return notFound(Json.newObject().put("error", "Không tìm thấy báo cáo"));
            }
            
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi lấy báo cáo: " + e.getMessage()));
        }
    }

    /**
     * Lấy đơn đã hoàn thành và tính doanh thu, chi phí, lợi nhuận từ các chi tiết đã lưu.
     *
     * @param request yêu cầu JSON chứa ID đơn hàng
     * @return kết quả tạo báo cáo dưới dạng bất đồng bộ
     */
    public CompletionStage<Result> createOrderReport(Http.Request request) {
        JsonNode json = request.body().asJson();
        
        if (json == null || !json.has("order_id")) {
            return java.util.concurrent.CompletableFuture.completedFuture(
                badRequest(Json.newObject().put("error", "Thiếu order_id trong request"))
            );
        }
        
        Integer orderId = json.get("order_id").asInt();
        String authHeader = request.header("Authorization").orElse("");
        String orderServiceUrl = config.getString("orderservice.url");
        
        // Gọi OrderService để lấy thông tin đơn hàng và order_items
        return ws.url(orderServiceUrl + "/orders/" + orderId)
            .addHeader("Authorization", authHeader)
            .get()
            .thenCompose(orderResponse -> {
                if (orderResponse.getStatus() != 200) {
                    return java.util.concurrent.CompletableFuture.completedFuture(
                        badRequest(Json.newObject().put("error", "Không tìm thấy đơn hàng"))
                    );
                }
                if (!"completed".equalsIgnoreCase(orderResponse.asJson().path("status").asText())) {
                    return java.util.concurrent.CompletableFuture.completedFuture(
                        conflict(Json.newObject().put("error", "Chỉ lập báo cáo cho đơn hàng đã hoàn thành"))
                    );
                }
                
                // Lấy order_items
                return ws.url(orderServiceUrl + "/order_items")
                    .addHeader("Authorization", authHeader)
                    .get()
                    .thenCompose(itemsResponse -> {
                        if (itemsResponse.getStatus() != 200) {
                            return java.util.concurrent.CompletableFuture.completedFuture(
                                badRequest(Json.newObject().put("error", "Không lấy được danh sách order_items"))
                            );
                        }
                        
                        JsonNode orderItemsArray = itemsResponse.asJson();
                        return calculateOrderReport(orderId, orderItemsArray);
                    });
            })
            .exceptionally(failure -> badGateway(Json.newObject()
                .put("error", "Không thể giao tiếp với OrderService: " + failure.getMessage())));
    }

    private CompletionStage<Result> calculateOrderReport(Integer orderId, JsonNode orderItems) {
        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;
        int matchingItems = 0;
        for (JsonNode item : orderItems) {
            if (item.path("order_id").asInt() == orderId) {
                int quantity = item.path("quantity").asInt();
                if (quantity <= 0 || !item.hasNonNull("unit_price") || !item.hasNonNull("unit_cost")) {
                    return java.util.concurrent.CompletableFuture.completedFuture(
                        badRequest(Json.newObject().put("error", "Chi tiết đơn hàng thiếu dữ liệu giá hoặc số lượng"))
                    );
                }
                BigDecimal count = BigDecimal.valueOf(quantity);
                BigDecimal revenue = new BigDecimal(item.get("unit_price").asText()).multiply(count);
                BigDecimal cost = new BigDecimal(item.get("unit_cost").asText()).multiply(count);
                totalRevenue = totalRevenue.add(revenue);
                totalCost = totalCost.add(cost);
                matchingItems++;
            }
        }
        if (matchingItems == 0) {
            return java.util.concurrent.CompletableFuture.completedFuture(
                badRequest(Json.newObject().put("error", "Đơn hàng chưa có mặt hàng"))
            );
        }

        BigDecimal totalProfit = totalRevenue.subtract(totalCost);
        try (Connection conn = db.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                 "INSERT INTO orders_reports (order_id, total_revenue, total_cost, total_profit) " +
                 "VALUES (?, ?, ?, ?)",
                 Statement.RETURN_GENERATED_KEYS)) {
            stmt.setInt(1, orderId);
            stmt.setBigDecimal(2, totalRevenue);
            stmt.setBigDecimal(3, totalCost);
            stmt.setBigDecimal(4, totalProfit);
            stmt.executeUpdate();

            try (ResultSet keys = stmt.getGeneratedKeys()) {
                if (!keys.next()) {
                    return java.util.concurrent.CompletableFuture.completedFuture(
                        internalServerError(Json.newObject().put("error", "Không thể tạo báo cáo đơn hàng"))
                    );
                }
                int reportId = keys.getInt(1);
                return java.util.concurrent.CompletableFuture.completedFuture(
                    created(Json.newObject()
                        .put("message", "Tạo báo cáo đơn hàng thành công")
                        .put("id", reportId)
                        .put("order_id", orderId)
                        .put("total_revenue", totalRevenue)
                        .put("total_cost", totalCost)
                        .put("total_profit", totalProfit))
                );
            }
        } catch (SQLException e) {
            return java.util.concurrent.CompletableFuture.completedFuture(
                internalServerError(Json.newObject().put("error", "Lỗi khi lưu báo cáo: " + e.getMessage()))
            );
        }
    }

    /**
     * Xóa báo cáo đơn hàng; các dòng báo cáo sản phẩm liên quan được xóa dây chuyền (cascade).
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @param id ID báo cáo
     * @return kết quả xóa hoặc HTTP 404 nếu không tìm thấy báo cáo
     */
    public Result deleteOrderReport(Http.Request request, Integer id) {
        try (Connection conn = db.getConnection();
             PreparedStatement stmt = conn.prepareStatement("DELETE FROM orders_reports WHERE id = ?")) {
            
            stmt.setInt(1, id);
            int affectedRows = stmt.executeUpdate();
            
            if (affectedRows > 0) {
                return ok(Json.newObject().put("message", "Xóa báo cáo thành công"));
            } else {
                return notFound(Json.newObject().put("error", "Không tìm thấy báo cáo"));
            }
            
        } catch (SQLException e) {
            return internalServerError(Json.newObject()
                .put("error", "Lỗi khi xóa báo cáo: " + e.getMessage()));
        }
    }

    private Result badGateway(JsonNode body) {
        return status(502, body);
    }

    private Result conflict(JsonNode body) {
        return status(409, body);
    }
}
