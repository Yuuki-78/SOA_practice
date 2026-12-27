package controllers;

import play.mvc.*;

/** Cung cấp phản hồi kiểm tra trạng thái tại đường dẫn gốc của AuthService. */
public class HomeController extends Controller {

    /** @return thông báo văn bản cho biết AuthService đang hoạt động */
    public Result index() {
        return ok("Auth Service đang chạy!");
    }
}