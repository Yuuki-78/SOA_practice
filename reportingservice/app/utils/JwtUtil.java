package utils;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.auth0.jwt.interfaces.JWTVerifier;
import com.typesafe.config.ConfigFactory;

/** Xác thực JWT có chữ ký do AuthService phát hành. */
public class JwtUtil {
    private static final String SECRET_KEY = ConfigFactory.load().getString("play.http.secret.key");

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
        } catch (Exception e) {
            return null;
        }
    }
}
