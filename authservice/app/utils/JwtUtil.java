package utils;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.auth0.jwt.interfaces.JWTVerifier;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.typesafe.config.ConfigFactory;
import java.util.Date;

/** Tạo và xác thực các token đăng nhập có chữ ký dùng chung cho các dịch vụ. */
public class JwtUtil {
    private static final String SECRET_KEY = ConfigFactory.load().getString("play.http.secret.key");
    private static final long EXPIRATION_TIME = 3600000;

    /**
     * Tạo token có chữ ký, chứa tên người dùng và vai trò.
     *
     * @param username chủ thể của token
     * @param role vai trò phân quyền của người dùng
     * @return JWT có chữ ký và hết hạn theo thời gian cấu hình
     */
    public static String generateToken(String username, String role) {
        return JWT.create()
                .withSubject(username)
                .withClaim("role", role)
                .withIssuedAt(new Date())
                .withExpiresAt(new Date(System.currentTimeMillis() + EXPIRATION_TIME))
                .sign(Algorithm.HMAC256(SECRET_KEY));
    }

    /**
     * Xác thực chữ ký và thời hạn của token.
     *
     * @param token giá trị bearer token
     * @return token đã giải mã hoặc {@code null} nếu xác thực thất bại
     */
    public static DecodedJWT verifyToken(String token) {
        try {
            Algorithm algorithm = Algorithm.HMAC256(SECRET_KEY);
            JWTVerifier verifier = JWT.require(algorithm).build();
            return verifier.verify(token);
        } catch (JWTVerificationException exception) {
            return null;
        }
    }
}