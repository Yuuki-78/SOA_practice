# Intertwined Fate — hệ thống quản lý bán hàng SOA

Ứng dụng phục vụ nhân viên và quản trị viên quản lý sản phẩm, tồn kho, đơn hàng và báo cáo bán hàng. Giao diện quản lý chạy tại ProductService; khách hàng không đặt hàng trực tiếp qua một trang checkout công khai. Thanh toán và vận chuyển bên thứ ba chưa được tích hợp: trong phạm vi bài thực hành, nhân viên cập nhật trạng thái đơn sau khi giả định các bước đó đã hoàn tất.

## Các dịch vụ

| Dịch vụ | Cổng | Trách nhiệm |
|---|---:|---|
| AuthService | 9000 | Đăng nhập, phát hành/kiểm tra JWT và quản lý vai trò |
| ProductService | 9001 | Giao diện Intertwined Fate và API sản phẩm, tồn kho |
| OrderService | 9002 | Đơn hàng, chi tiết đơn và phối hợp cập nhật tồn kho |
| ReportingService | 9003 | Báo cáo doanh thu, chi phí, lợi nhuận theo đơn và sản phẩm |

OrderService gọi ProductService qua REST để đọc sản phẩm và điều chỉnh tồn kho. ReportingService gọi OrderService lấy đơn hàng/chi tiết đơn và gọi ProductService lấy tồn kho hiện tại khi lập báo cáo sản phẩm.

Các dịch vụ hiện cùng kết nối SQL Server database `soa_sales`. Đây là lựa chọn triển khai của project để tiện chạy bài thực hành; các dịch vụ vẫn trao đổi nghiệp vụ qua API nhưng chưa tách database riêng như mô hình SOA độc lập hoàn toàn.

## Quy trình nghiệp vụ hiện tại

1. **Đăng nhập:** gọi `POST http://localhost:9000/auth/login` với `username` (hoặc `userName`) và `password`; nhận JWT.
2. **Chọn sản phẩm:** gọi `GET http://localhost:9001/products` để xem giá và tồn kho.
3. **Tạo đơn:** gọi `POST http://localhost:9002/orders` với `customer_name` và `customer_email`. Đơn mới luôn có trạng thái `pending`.
4. **Thêm sản phẩm:** gọi `POST http://localhost:9002/order_items` một lần cho mỗi sản phẩm, với `order_id`, `product_id` và `quantity`. OrderService lấy sản phẩm từ ProductService, kiểm tra tồn kho, cập nhật số lượng tồn, lưu giá bán/giá vốn tại thời điểm đặt hàng và tính lại tổng tiền.
   - Client **không gọi thêm** `PUT /products/:id` để trừ kho sau thao tác này; làm vậy sẽ trừ kho hai lần.
   - Chỉ có thể sửa hoặc xóa chi tiết khi đơn còn `pending`. Thay đổi số lượng sẽ cập nhật tồn kho và tổng tiền tương ứng.
5. **Xử lý đơn:** sau khi giả định thanh toán và vận chuyển đã hoàn tất, gọi `PUT /orders/:id` với `{"status":"completed"}`. Có thể hủy đơn `pending` bằng `{"status":"cancelled"}`; thao tác hủy hoàn lại tồn kho. Chỉ đơn `pending` được chuyển trạng thái và đơn phải có ít nhất một sản phẩm trước khi hoàn tất.
6. **Lập báo cáo:** chỉ lập báo cáo cho đơn `completed` có chi tiết:
   - `POST /reports/orders` với `{"order_id": <id đơn>}`. ReportingService tính doanh thu, chi phí và lợi nhuận từ giá/số lượng đã lưu trong chi tiết đơn, rồi trả về ID báo cáo.
   - Dùng ID đó làm `order_report_id` trong `POST /reports/products`, cùng danh sách sản phẩm đã bán. Client gửi `product_id`, `total_sold`, `revenue` và `cost`; `profit` được tính tự động, còn `current_stock` được đọc từ ProductService tại thời điểm lập báo cáo.
7. **Tra cứu thống kê:** dùng các API `GET /reports/orders`, `GET /reports/orders/:id`, `GET /reports/products` và `GET /reports/products/:id`.

Mọi API nghiệp vụ yêu cầu header `Authorization: Bearer <JWT>`, ngoại trừ API đăng nhập. Các trạng thái đơn được hỗ trợ: `pending`, `completed`, `cancelled`; `completed` và `cancelled` là trạng thái kết thúc.

## Vai trò

| Vai trò | Quyền |
|---|---|
| `admin` | Quản lý sản phẩm, đơn hàng, chi tiết đơn và báo cáo; xóa dữ liệu; xem tài khoản và đổi vai trò. Có thể sửa `unit_price` của chi tiết đơn đang chờ. |
| `staff` | Xem và quản lý sản phẩm; tạo đơn, cập nhật trạng thái và số lượng chi tiết; xem/lập báo cáo. Không được xóa dữ liệu, quản lý vai trò hoặc tự thay đổi giá bán đã chụp trên chi tiết đơn. |

Đổi vai trò sẽ thu hồi token đang lưu của tài khoản đó; tài khoản cần đăng nhập lại. API kiểm tra vai trò ở phía server, không chỉ ẩn chức năng trên giao diện.

## API chính

| Dịch vụ | API |
|---|---|
| AuthService | `POST /auth/login`, `POST /login`; `GET /auth`; admin: `GET /users`, `PUT /users/:id/role` |
| ProductService | `GET /products`, `GET /products/:id`, `POST /products`, `PUT /products/:id`, `DELETE /products/:id` |
| OrderService | `GET|POST /orders`, `GET|PUT|DELETE /orders/:id`; `GET|POST /order_items`, `GET|PUT|DELETE /order_items/:id` |
| ReportingService | `GET|POST /reports/orders`, `GET|DELETE /reports/orders/:id`; `GET|POST /reports/products`, `GET|DELETE /reports/products/:id` |

Chi tiết API sản phẩm, quy tắc đơn hàng và cấu trúc báo cáo: [ProductService](productservice/README.md), [OrderService](orderservice/README.md), [ReportingService](reportingservice/README.md).

## Cài đặt và chạy trên Windows

### Yêu cầu

- SQL Server đang chạy và cho phép kết nối TCP.
- JDK và SBT tương thích với cấu hình Play Framework của project.
- `sqlcmd` nếu cần tạo database bằng script.

### 1. Tạo database

Từ thư mục gốc project, chạy script tạo schema/migration và dữ liệu mẫu:

```powershell
sqlcmd -S 127.0.0.1,1433 -U sa -P "<SQL_PASSWORD>" -i database\soa_sales.sql -b
```

Thay placeholder bằng mật khẩu SQL Server của môi trường local. Không đưa giá trị thật vào Git. Script không xóa database hiện có; dữ liệu mẫu được thêm có điều kiện.

### 2. Khởi động dịch vụ

Từ thư mục gốc, chạy:

```powershell
.\start-all-services.bat
```

Chạy file `.bat`; nó gọi `start-all-services.ps1` để hỏi tên đăng nhập SQL Server và mật khẩu (nhập ẩn), rồi tự tạo khóa JWT dùng chung cho các service. Không cần mở file `.ps1` trực tiếp. Nếu có JDK 22 tại `C:\Program Files\Java\jdk-22`, script tự chọn phiên bản đó; xem [QUICK_START.md](QUICK_START.md) để biết thêm.

Hoặc mở bốn terminal riêng và chạy `sbt run` trong từng thư mục `authservice`, `productservice`, `orderservice`, `reportingservice`. Đợi các dịch vụ khởi động xong rồi mở giao diện:

- http://localhost:9001 — giao diện quản lý Intertwined Fate
- API: http://localhost:9000, http://localhost:9001, http://localhost:9002, http://localhost:9003

Các cấu hình dịch vụ hiện trỏ tới SQL Server cục bộ và cơ sở dữ liệu `soa_sales`. Nếu thông số môi trường triển khai khác, cập nhật cổng, thông tin kết nối và URL liên dịch vụ trong `application.conf`.

### Tài khoản mẫu local

Script database tạo tài khoản demo nếu chưa tồn tại:

- Quản trị viên: `admin` / `123456`
- Nhân viên: `manager` / `123456`

Đây là thông tin phục vụ thực hành local; hãy thay đổi trước khi dùng trong môi trường không đáng tin cậy.

## Kiểm thử

- Giao diện web: đăng nhập tại http://localhost:9001.
- Postman: import [`SOA_Services.postman_collection.json`](SOA_Services.postman_collection.json), chọn environment có biến `jwt_token`, rồi chạy request theo thứ tự. Collection tạo đơn, thay đổi tồn kho và ghi báo cáo; request tạo sản phẩm là tùy chọn. Chỉ chạy trên database kiểm thử.
- Smoke test: chạy `test-apis.bat` sau khi khởi động đủ dịch vụ. Script tạo đơn kiểm thử, thêm sản phẩm ID `1`, hoàn tất đơn và tạo báo cáo; script **không dọn dữ liệu hoặc khôi phục tồn kho**, vì vậy chỉ chạy với database thực hành.

Để dừng các dịch vụ được mở bởi script, chạy `stop-all-services.bat` hoặc dừng từng tiến trình `sbt run`.

## Cấu trúc liên quan

```text
database\soa_sales.sql                         Schema, migration và dữ liệu mẫu
authservice\                                   Đăng nhập JWT và phân quyền
productservice\                                API sản phẩm và giao diện web
orderservice\                                  API đơn hàng/chi tiết đơn
reportingservice\                              API báo cáo
SOA_Services.postman_collection.json            Bộ request Postman
start-all-services.bat / stop-all-services.bat  Script chạy/dừng dịch vụ
test-apis.bat                                  Smoke test API
```
