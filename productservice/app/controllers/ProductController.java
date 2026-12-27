package controllers;

import models.Product;
import play.db.Database;
import play.libs.Json;
import play.mvc.Controller;
import play.mvc.Http;
import play.mvc.Result;
import play.mvc.With;

import javax.inject.Inject;
import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/** Cung cấp API đã xác thực để quản lý danh mục sản phẩm và tồn kho. */
@With(JwtAction.class) // Đảm bảo xác thực qua JWT Token của Bài 2
public class ProductController extends Controller {

    private final Database db;

    /**
     * Khởi tạo controller với kết nối đến cơ sở dữ liệu.
     *
     * @param db cơ sở dữ liệu của ứng dụng
     */
    @Inject
    public ProductController(Database db) {
        this.db = db;
    }

    /** @return danh sách tất cả sản phẩm dưới dạng mảng JSON */
    public Result getAll() {
        List<Product> products = new ArrayList<>();
        db.withConnection(conn -> {
            String sql = "SELECT * FROM products";
            try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                while (rs.next()) {
                    products.add(mapResultSetToProduct(rs));
                }
            }
        });
        return ok(Json.toJson(products));
    }

    /**
     * Lấy thông tin một sản phẩm theo ID.
     *
     * @param id ID sản phẩm
     * @return dữ liệu sản phẩm dạng JSON hoặc HTTP 404 nếu không tìm thấy
     */
    public Result getById(Integer id) {
        Product product = db.withConnection(conn -> {
            String sql = "SELECT * FROM products WHERE id = ?";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setInt(1, id);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        return mapResultSetToProduct(rs);
                    }
                }
            }
            return null;
        });

        if (product != null) {
            return ok(Json.toJson(product));
        }
        return notFound(Json.newObject().put("message", "Không tìm thấy sản phẩm id: " + id));
    }

    /**
     * Tạo sản phẩm từ thông tin danh mục và số lượng tồn kho được gửi lên.
     *
     * @param request yêu cầu JSON chứa thông tin sản phẩm
     * @return kết quả tạo sản phẩm hoặc lỗi kiểm tra dữ liệu/cơ sở dữ liệu
     */
    public Result create(Http.Request request) {
        var json = request.body().asJson();
        if (json == null) {
            return badRequest(Json.newObject().put("error", "Dữ liệu phải là JSON"));
        }

        if (!json.hasNonNull("name") || !json.hasNonNull("price")
            || !json.hasNonNull("cost") || !json.hasNonNull("quantity")) {
            return badRequest(Json.newObject().put("error", "Thiếu name, price, cost hoặc quantity"));
        }

        String name = json.get("name").asText();
        String description = json.path("description").asText("");
        BigDecimal price;
        BigDecimal cost;
        if (!json.get("quantity").canConvertToInt()) {
            return badRequest(Json.newObject().put("error", "quantity không hợp lệ"));
        }
        try {
            price = new BigDecimal(json.get("price").asText());
            cost = new BigDecimal(json.get("cost").asText());
        } catch (NumberFormatException e) {
            return badRequest(Json.newObject().put("error", "price hoặc cost không hợp lệ"));
        }
        Integer quantity = json.get("quantity").asInt();
        if (name.isBlank() || price.signum() < 0 || cost.signum() < 0 || quantity < 0) {
            return badRequest(Json.newObject().put("error", "Thông tin sản phẩm không hợp lệ"));
        }

        Boolean success = db.withConnection(conn -> {
            String sql = "INSERT INTO products (name, description, price, cost, quantity, created_at, updated_at) " +
                         "VALUES (?, ?, ?, ?, ?, GETDATE(), GETDATE())";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, name);
                stmt.setString(2, description);
                stmt.setBigDecimal(3, price);
                stmt.setBigDecimal(4, cost);
                stmt.setInt(5, quantity);
                return stmt.executeUpdate() > 0;
            }
        });

        if (Boolean.TRUE.equals(success)) {
            return created(Json.newObject().put("message", "Thêm sản phẩm thành công"));
        }
        return internalServerError(Json.newObject().put("error", "Không thể thêm sản phẩm"));
    }

    /**
     * Cập nhật các trường được cung cấp của sản phẩm, bao gồm tồn kho nếu được yêu cầu.
     *
     * @param id ID sản phẩm
     * @param request yêu cầu JSON chứa các trường cần cập nhật
     * @return kết quả cập nhật hoặc HTTP 404 nếu không tìm thấy sản phẩm
     */
    public Result update(Integer id, Http.Request request) {
        var json = request.body().asJson();
        if (json == null) {
            return badRequest(Json.newObject().put("error", "Dữ liệu phải là JSON"));
        }

        String name = json.has("name") ? json.get("name").asText() : null;
        String description = json.has("description") ? json.get("description").asText() : null;
        BigDecimal price;
        BigDecimal cost;
        if (json.has("quantity") && !json.get("quantity").canConvertToInt()) {
            return badRequest(Json.newObject().put("error", "quantity không hợp lệ"));
        }
        try {
            price = json.has("price") ? new BigDecimal(json.get("price").asText()) : null;
            cost = json.has("cost") ? new BigDecimal(json.get("cost").asText()) : null;
        } catch (NumberFormatException e) {
            return badRequest(Json.newObject().put("error", "price hoặc cost không hợp lệ"));
        }
        Integer quantity = json.has("quantity") ? json.get("quantity").asInt() : null;
        if (price != null && price.signum() < 0
            || cost != null && cost.signum() < 0
            || quantity != null && quantity < 0) {
            return badRequest(Json.newObject().put("error", "Thông tin sản phẩm không hợp lệ"));
        }

        Boolean success = db.withConnection(conn -> {
            String sql = "UPDATE products SET name = ISNULL(?, name), description = ISNULL(?, description), " +
                         "price = ISNULL(?, price), cost = ISNULL(?, cost), " +
                         "quantity = ISNULL(?, quantity), updated_at = GETDATE() WHERE id = ?";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, name);
                stmt.setString(2, description);
                stmt.setObject(3, price);
                stmt.setObject(4, cost);
                stmt.setObject(5, quantity);
                stmt.setInt(6, id);
                return stmt.executeUpdate() > 0;
            }
        });

        if (Boolean.TRUE.equals(success)) {
            return ok(Json.newObject().put("message", "Cập nhật sản phẩm thành công id: " + id));
        }
        return notFound(Json.newObject().put("message", "Không tìm thấy sản phẩm id: " + id));
    }

    /**
     * Xóa sản phẩm khỏi danh mục.
     *
     * @param id ID sản phẩm
     * @return kết quả xóa hoặc HTTP 404 nếu không tìm thấy sản phẩm
     */
    public Result delete(Integer id) {
        Boolean success = db.withConnection(conn -> {
            String sql = "DELETE FROM products WHERE id = ?";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setInt(1, id);
                return stmt.executeUpdate() > 0;
            }
        });

        if (Boolean.TRUE.equals(success)) {
            return ok(Json.newObject().put("message", "Xóa sản phẩm thành công id: " + id));
        }
        return notFound(Json.newObject().put("message", "Không tìm thấy sản phẩm id: " + id));
    }

    // Ánh xạ dữ liệu từ SQL Server sang đối tượng Java Product
    private Product mapResultSetToProduct(ResultSet rs) throws SQLException {
        return new Product(
                rs.getInt("id"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getBigDecimal("price"),
                rs.getBigDecimal("cost"),
                rs.getInt("quantity"),
                rs.getTimestamp("created_at"),
                rs.getTimestamp("updated_at")
        );
    }
}