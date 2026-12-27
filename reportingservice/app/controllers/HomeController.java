package controllers;

import play.mvc.*;

/** Cung cấp nội dung cho đường dẫn gốc của ReportingService. */
public class HomeController extends Controller {

    /** @return trang mặc định của Play */
    public Result index(Http.Request request) {
        return ok(views.html.index.render());
    }
}
