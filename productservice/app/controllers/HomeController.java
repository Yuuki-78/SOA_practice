package controllers;

import play.mvc.*;

/**
 * Controller xử lý các yêu cầu HTTP đến trang chủ của ứng dụng.
 */
public class HomeController extends Controller {

    /**
     * Hiển thị trang HTML chào mừng.
     * Cấu hình trong tệp <code>routes</code> gọi phương thức này khi ứng dụng
     * nhận yêu cầu <code>GET</code> tại đường dẫn <code>/</code>.
     */
    public Result index() {
        return ok(views.html.index.render());
    }

}
