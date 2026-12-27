package controllers;

import com.auth0.jwt.interfaces.DecodedJWT;
import com.fasterxml.jackson.databind.JsonNode;
import play.db.Database;
import play.libs.Json;
import play.mvc.Controller;
import play.mvc.Http;
import play.mvc.Result;
import play.mvc.With;
import utils.JwtUtil;

import javax.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Cung cấp các thao tác quản trị tài khoản người dùng và vai trò. */
@With(JwtAction.class)
public class UserController extends Controller {

    private final Database db;

    /**
     * Khởi tạo controller với kết nối đến cơ sở dữ liệu.
     *
     * @param db cơ sở dữ liệu của ứng dụng
     */
    @Inject
    public UserController(Database db) {
        this.db = db;
    }

    /**
     * Liệt kê ID, tên đăng nhập, vai trò và thời điểm tạo của các tài khoản.
     *
     * @return mảng JSON chứa thông tin tài khoản
     */
    public Result getAll() {
        try (Connection connection = db.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                 "SELECT id, username, role, created_at FROM users ORDER BY id");
             ResultSet result = statement.executeQuery()) {
            var users = Json.newArray();
            while (result.next()) {
                users.add(Json.newObject()
                    .put("id", result.getInt("id"))
                    .put("username", result.getString("username"))
                    .put("role", result.getString("role"))
                    .put("created_at", result.getTimestamp("created_at").toString()));
            }
            return ok(users);
        } catch (SQLException e) {
            return internalServerError(Json.newObject().put("error", "Không thể tải danh sách tài khoản"));
        }
    }

    /**
     * Thay đổi vai trò người dùng và thu hồi token đang lưu của tài khoản đó.
     *
     * @param request yêu cầu chứa vai trò mới {@code admin} hoặc {@code staff}
     * @param id ID tài khoản cần cập nhật
     * @return kết quả cập nhật hoặc phản hồi lỗi
     */
    public Result updateRole(Http.Request request, Integer id) {
        JsonNode json = request.body().asJson();
        String role = json == null ? "" : json.path("role").asText("");
        if (!"admin".equals(role) && !"staff".equals(role)) {
            return badRequest(Json.newObject().put("error", "Vai trò chỉ được là admin hoặc staff"));
        }

        String authHeader = request.header("Authorization").orElse("");
        DecodedJWT jwt = JwtUtil.verifyToken(authHeader.substring(7));
        if (jwt == null) {
            return unauthorized(Json.newObject().put("error", "Token không hợp lệ hoặc đã hết hạn"));
        }
        String currentUsername = jwt.getSubject();

        try (Connection connection = db.getConnection();
             PreparedStatement select = connection.prepareStatement(
                 "SELECT username, role FROM users WHERE id = ?")) {
            select.setInt(1, id);
            try (ResultSet result = select.executeQuery()) {
                if (!result.next()) {
                    return notFound(Json.newObject().put("error", "Không tìm thấy tài khoản"));
                }

                String username = result.getString("username");
                String currentRole = result.getString("role");
                if (currentRole.equals(role)) {
                    return ok(Json.newObject().put("message", "Vai trò không thay đổi").put("role", role));
                }
                if (currentUsername.equalsIgnoreCase(username)) {
                    return forbidden(Json.newObject().put("error", "Không thể thay đổi vai trò của tài khoản đang đăng nhập"));
                }

                try (PreparedStatement update = connection.prepareStatement(
                    "UPDATE users SET role = ?, token = NULL WHERE id = ?")) {
                    update.setString(1, role);
                    update.setInt(2, id);
                    if (update.executeUpdate() != 1) {
                        return notFound(Json.newObject().put("error", "Không tìm thấy tài khoản"));
                    }
                }
                return ok(Json.newObject()
                    .put("message", "Đã cập nhật vai trò; tài khoản cần đăng nhập lại")
                    .put("role", role));
            }
        } catch (SQLException e) {
            return internalServerError(Json.newObject().put("error", "Không thể cập nhật vai trò tài khoản"));
        }
    }
}
