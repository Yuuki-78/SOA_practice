package controllers;

import com.auth0.jwt.interfaces.DecodedJWT;
import com.fasterxml.jackson.databind.JsonNode;
import play.db.Database;
import play.libs.Json;
import play.mvc.Action;
import play.mvc.Http;
import play.mvc.Result;
import utils.JwtUtil;

import javax.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Xác thực token Bearer và giới hạn thao tác xóa hoặc thay đổi giá. */
public class JwtAction extends Action.Simple {

    private final Database db;

    /**
     * Khởi tạo middleware với khả năng truy vấn vai trò hiện tại của người dùng.
     *
     * @param db cơ sở dữ liệu của ứng dụng
     */
    @Inject
    public JwtAction(Database db) {
        this.db = db;
    }

    /**
     * Kiểm tra token và vai trò trước khi chuyển yêu cầu đến xử lý được bảo vệ.
     *
     * @param request yêu cầu HTTP đầu vào
     * @return kết quả xác thực quyền dưới dạng bất đồng bộ
     */
    @Override
    public CompletionStage<Result> call(Http.Request request) {
        String authHeader = request.header("Authorization").orElse("");
        if (!authHeader.startsWith("Bearer ")) {
            return CompletableFuture.completedFuture(
                unauthorized(Json.newObject().put("error", "Thiếu token hoặc định dạng Authorization không hợp lệ"))
            );
        }

        String token = authHeader.substring(7);
        DecodedJWT jwt = JwtUtil.verifyToken(token);
        if (jwt == null) {
            return CompletableFuture.completedFuture(
                unauthorized(Json.newObject().put("error", "Token không hợp lệ hoặc đã hết hạn"))
            );
        }

        String role = jwt.getClaim("role").asString();
        if (!"admin".equals(role) && !"staff".equals(role)) {
            return CompletableFuture.completedFuture(
                unauthorized(Json.newObject().put("error", "Token thiếu vai trò hợp lệ; vui lòng đăng nhập lại"))
            );
        }

        try (Connection connection = db.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                 "SELECT role FROM users WHERE username = ?")) {
            statement.setString(1, jwt.getSubject());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()
                    || !role.equals(result.getString("role"))) {
                    return CompletableFuture.completedFuture(
                        unauthorized(Json.newObject().put("error", "Phiên đăng nhập đã bị thu hồi; vui lòng đăng nhập lại"))
                    );
                }
            }
        } catch (SQLException e) {
            return CompletableFuture.completedFuture(
                internalServerError(Json.newObject().put("error", "Không thể xác thực vai trò người dùng"))
            );
        }

        boolean adminOnly = "DELETE".equals(request.method());
        JsonNode json = request.body().asJson();
        if ("staff".equals(role)
            && "PUT".equals(request.method())
            && request.path().matches("/order_items/\\d+")
            && json != null
            && json.hasNonNull("unit_price")) {
            adminOnly = true;
        }
        if ("staff".equals(role) && adminOnly) {
            return CompletableFuture.completedFuture(
                forbidden(Json.newObject().put("error", "Nhân viên không có quyền thực hiện thao tác này"))
            );
        }

        return delegate.call(request);
    }
}
