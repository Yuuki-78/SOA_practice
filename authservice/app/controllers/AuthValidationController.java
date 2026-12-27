package controllers;

import play.libs.Json;
import play.mvc.Controller;
import play.mvc.Http;
import play.mvc.Result;
import play.mvc.With;
import com.auth0.jwt.interfaces.DecodedJWT;
import utils.JwtUtil;

/** Trả về thông tin người dùng tương ứng với bearer token hợp lệ. */
@With(JwtAction.class)
public class AuthValidationController extends Controller {

    /**
     * Kiểm tra token hiện tại và trả về tên người dùng cùng vai trò.
     *
     * @param request yêu cầu HTTP đã được xác thực
     * @return kết quả xác thực token
     */
    public Result validate(Http.Request request) {
        String token = request.header("Authorization").orElse("").substring(7);
        DecodedJWT jwt = JwtUtil.verifyToken(token);
        return ok(Json.newObject()
            .put("message", "Token hợp lệ")
            .put("username", jwt.getSubject())
            .put("role", jwt.getClaim("role").asString()));
    }
}
