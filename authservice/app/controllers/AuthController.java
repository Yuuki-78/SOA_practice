package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import play.db.Database;
import play.libs.Json;
import play.mvc.*;
import utils.JwtUtil;

import javax.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;

/** Xử lý việc xác thực thông tin đăng nhập và cấp JWT. */
public class AuthController extends Controller {

    private final Database db;

    /**
     * Khởi tạo controller với kết nối đến cơ sở dữ liệu.
     *
     * @param db cơ sở dữ liệu của ứng dụng
     */
    @Inject
    public AuthController(Database db) {
        this.db = db;
    }

    /**
     * Xác thực thông tin đăng nhập, lưu token được cấp và trả về token cùng vai trò người dùng.
     *
     * @param request yêu cầu đăng nhập gồm tên người dùng và mật khẩu
     * @return phản hồi HTTP chứa token hoặc thông tin lỗi
     */
    public Result login(Http.Request request) {
        JsonNode json = request.body().asJson();
        if (json == null) {
            return badRequest(Json.newObject().put("error", "Dữ liệu gửi lên phải là định dạng JSON"));
        }

        String userName = json.has("userName")
            ? json.get("userName").asText()
            : json.path("username").asText("");
        String password = json.has("password") ? json.get("password").asText() : "";
        if (userName.isBlank() || password.isBlank()) {
            return badRequest(Json.newObject().put("error", "Thiếu userName hoặc password"));
        }

        String role;
        try (Connection conn = db.getConnection();
             PreparedStatement select = conn.prepareStatement(
                 "SELECT password, role FROM users WHERE username = ?")) {
            select.setString(1, userName);
            try (ResultSet result = select.executeQuery()) {
                if (!result.next() || !passwordMatches(password, result.getString("password"))) {
                    return unauthorized(Json.newObject().put("error", "Tài khoản hoặc mật khẩu không chính xác"));
                }
                role = result.getString("role");
            }

            if (!"admin".equals(role) && !"staff".equals(role)) {
                return internalServerError(Json.newObject().put("error", "Tài khoản chưa được gán vai trò hợp lệ"));
            }

            String token = JwtUtil.generateToken(userName, role);
            try (PreparedStatement update = conn.prepareStatement(
                "UPDATE users SET token = ? WHERE username = ?")) {
                update.setString(1, token);
                update.setString(2, userName);
                if (update.executeUpdate() != 1) {
                    return internalServerError(Json.newObject().put("error", "Không thể lưu token"));
                }
            }

            return ok(Json.newObject()
                .put("status", "success")
                .put("username", userName)
                .put("role", role)
                .put("token", token));
        } catch (SQLException e) {
            return internalServerError(Json.newObject().put("error", "Lỗi khi xác thực người dùng"));
        }
    }

    private static boolean passwordMatches(String provided, String stored) {
        if (stored == null) {
            return false;
        }
        if (constantTimeEquals(provided, stored)
            || isMd5(stored) && md5(provided).equalsIgnoreCase(stored)) {
            return true;
        }

        try {
            String decoded = new String(Base64.getDecoder().decode(provided), StandardCharsets.UTF_8);
            return constantTimeEquals(decoded, stored)
                || isMd5(stored) && md5(decoded).equalsIgnoreCase(stored)
                || isMd5(provided) && md5(stored).equalsIgnoreCase(provided);
        } catch (IllegalArgumentException e) {
            return isMd5(provided) && md5(stored).equalsIgnoreCase(provided);
        }
    }

    private static boolean constantTimeEquals(String left, String right) {
        return MessageDigest.isEqual(
            left.getBytes(StandardCharsets.UTF_8),
            right.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static boolean isMd5(String value) {
        return value != null && value.matches("(?i)[0-9a-f]{32}");
    }

    private static String md5(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5")
                .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 is unavailable", e);
        }
    }
}