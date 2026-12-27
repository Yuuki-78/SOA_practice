# Hướng dẫn cài đặt và kiểm thử hệ thống SOA

## 1. Chuẩn bị cơ sở dữ liệu

Các dịch vụ sử dụng chung cơ sở dữ liệu `soa_sales`. Mở PowerShell tại thư mục dự án và chạy lệnh sau để tạo cơ sở dữ liệu hoặc cập nhật schema:

```powershell
sqlcmd -S 127.0.0.1,1433 -U sa -P '<SQL_PASSWORD>' -i database\soa_sales.sql -b
```

Script tạo các bảng `users`, `products`, `orders`, `order_items`, `orders_reports` và `product_reports`, kèm dữ liệu mẫu có liên kết cho từng nghiệp vụ: 10 users, 10 products, 10 orders, 16 order items và các báo cáo cho đơn đã hoàn thành. Có tài khoản `admin` / `123456`. Chạy lại script không xóa database cũ hoặc chèn lặp bộ dữ liệu mẫu.

---

## 2. Khởi động các dịch vụ

### Khởi động bằng tập lệnh

```powershell
# Thiết lập JDK 22 nếu cần
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-22'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
Set-Location D:\SOA_pratice
.\start-all-services.bat
```

Tập lệnh `.bat` gọi `start-all-services.ps1`, yêu cầu tên đăng nhập SQL Server (mặc định `sa`) và mật khẩu (nhập ẩn), sau đó tạo khóa JWT dùng chung cho các dịch vụ trong lần chạy hiện tại. Không chạy trực tiếp tệp `.ps1`. Thông tin kết nối chỉ được truyền tới các tiến trình cục bộ và không được ghi vào mã nguồn.

Chờ các dịch vụ khởi động hoàn tất. Quá trình này thường mất khoảng 30–60 giây.

### Khởi động thủ công

Mở bốn cửa sổ PowerShell riêng. Trong mỗi cửa sổ, khai báo thông tin SQL Server và cùng một giá trị khóa JWT:

```powershell
$env:SOA_DB_USERNAME = 'sa'
$env:SOA_DB_PASSWORD = '<SQL_PASSWORD>'
$env:SOA_JWT_SECRET = '<cùng một khóa bí mật dài cho cả bốn dịch vụ>'
```

Thay các giá trị mẫu bằng thông tin của môi trường cục bộ. Không đưa mật khẩu hoặc khóa JWT thực tế vào Git. Đặt `JAVA_HOME` nếu cần sử dụng JDK 22, sau đó chạy `sbt run` trong thư mục tương ứng:

| Dịch vụ | Thư mục |
|---|---|
| AuthService | `D:\SOA_pratice\authservice` |
| ProductService | `D:\SOA_pratice\productservice` |
| OrderService | `D:\SOA_pratice\orderservice` |
| ReportingService | `D:\SOA_pratice\reportingservice` |

---

## 3. Kiểm tra dịch vụ

Truy cập các địa chỉ sau để kiểm tra:
- http://localhost:9000 — AuthService
- http://localhost:9001 — Giao diện quản lý bán hàng và ProductService API
- http://localhost:9002 — OrderService
- http://localhost:9003 — ReportingService

Đăng nhập tại giao diện ở cổng `9001` để quản lý sản phẩm, đơn hàng và báo cáo. Các cổng còn lại cung cấp API.

### Tài khoản mẫu và phân quyền

- Quản trị viên: `admin` / `123456` — toàn quyền, có mục **Tài khoản** để đổi vai trò.
- Nhân viên: `manager` / `123456` — quản lý sản phẩm, xử lý đơn, xem/lập báo cáo; không có quyền xóa dữ liệu hoặc đổi vai trò.
- Khi vai trò tài khoản thay đổi, token hiện tại bị thu hồi. Người dùng cần đăng nhập lại để nhận quyền mới.

---

## 4. Kiểm thử API

### Kiểm thử cơ bản bằng tập lệnh

```bash
# Chạy từ thư mục gốc dự án
test-apis.bat
```

Tập lệnh thực hiện các thao tác:
1. Kiểm tra trạng thái các dịch vụ.
2. Đăng nhập và nhận JWT.
3. Gửi yêu cầu lấy danh sách sản phẩm và đơn hàng.
4. Tạo đơn hàng và thêm sản phẩm, có kiểm tra tồn kho.

### Kiểm thử bằng Postman

1. Mở Postman và import `SOA_Services.postman_collection.json`.

2. Tạo environment tên `SOA Local` và thêm biến `jwt_token`.

3. Chạy request đăng nhập trong nhóm `1. Authentication` để lưu token. Sau đó chạy các nhóm request còn lại theo thứ tự.
4. Request `Create Product` là tùy chọn; bỏ qua nếu không cần tạo sản phẩm kiểm thử.

> Bộ request tạo dữ liệu đơn hàng và báo cáo, đồng thời làm giảm tồn kho ròng một sản phẩm trong quy trình mẫu. Chỉ chạy trên cơ sở dữ liệu kiểm thử; mỗi lần chạy sẽ phát sinh dữ liệu mới.

### Kiểm thử thủ công bằng curl

```bash
# 1. Đăng nhập
curl -X POST http://localhost:9000/auth/login ^
  -H "Content-Type: application/json" ^
  -d "{\"username\":\"admin\",\"password\":\"123456\"}"

# Phản hồi mẫu: {"token":"eyJ..."}
# Dùng token nhận được trong các yêu cầu tiếp theo.

# 2. Lấy danh sách sản phẩm
curl -X GET http://localhost:9001/products ^
  -H "Authorization: Bearer YOUR_TOKEN_HERE"

# 3. Lấy danh sách đơn hàng
curl -X GET http://localhost:9002/orders ^
  -H "Authorization: Bearer YOUR_TOKEN_HERE"

# 4. Tạo đơn hàng
curl -X POST http://localhost:9002/orders ^
  -H "Authorization: Bearer YOUR_TOKEN_HERE" ^
  -H "Content-Type: application/json" ^
  -d "{\"customer_name\":\"John Doe\",\"customer_email\":\"john@example.com\"}"

# 5. Thêm sản phẩm vào đơn hàng
curl -X POST http://localhost:9002/order_items ^
  -H "Authorization: Bearer YOUR_TOKEN_HERE" ^
  -H "Content-Type: application/json" ^
  -d "{\"order_id\":1,\"product_id\":1,\"quantity\":2}"
```

---

## 5. Dừng các dịch vụ

### Dừng bằng tập lệnh

```bash
# Chạy từ thư mục gốc dự án
stop-all-services.bat
```

### Dừng thủ công

Đóng các cửa sổ terminal của dịch vụ hoặc nhấn `Ctrl+C` trong từng cửa sổ.

---

## 6. Nội dung kiểm thử

Các nội dung kiểm thử cơ bản:

- Database `soa_sales` được tạo và có dữ liệu mẫu.
- OrderService hoạt động trên cổng `9002`.
- Các API đọc, tạo, cập nhật và xóa đơn hàng hoạt động theo quyền được cấp.
- Các API đọc, tạo, cập nhật và xóa chi tiết đơn hoạt động theo quyền được cấp.
- JWT được yêu cầu đối với các API nghiệp vụ.
- OrderService kiểm tra tồn kho qua ProductService khi thêm sản phẩm vào đơn.

Các chức năng bổ sung:

- Tự động tính tổng tiền đơn hàng (`total_amount`).
- Kiểm tra tồn kho và từ chối yêu cầu khi số lượng không đủ.
- Cập nhật tổng tiền khi thêm, sửa hoặc xóa chi tiết đơn.
- Tự động cập nhật `updated_at` bằng trigger cơ sở dữ liệu.
- Ràng buộc khóa ngoại giữa `orders` và `order_items`.

## 7. Khắc phục sự cố

### Không tìm thấy SBT

Cài đặt SBT từ https://www.scala-sbt.org/download.html.

### Không kết nối được cơ sở dữ liệu

**Kiểm tra:**
```bash
# Kiểm tra kết nối SQL Server
sqlcmd -S 127.0.0.1,1433 -U sa -P '<SQL_PASSWORD>' -Q "SELECT @@VERSION"
```

**Giải pháp:**
- Xác nhận SQL Server đang chạy và cho phép kết nối TCP.
- Xác nhận tên đăng nhập và mật khẩu SQL Server.
- Tạo database `soa_sales` bằng `database\soa_sales.sql` nếu chưa có.

### Cổng đã được sử dụng

**Giải pháp:**
```bash
# Tìm tiến trình đang sử dụng cổng 9002
netstat -ano | findstr :9002

# Dừng tiến trình theo PID
taskkill /PID <PID_NUMBER> /F
```

### Token không hợp lệ

**Giải pháp:**
- Đăng nhập lại để lấy token mới.
- Xác nhận `SOA_JWT_SECRET` có cùng giá trị trong tất cả dịch vụ.

### Không lấy được thông tin sản phẩm từ ProductService

**Kiểm tra:**
```bash
# Kiểm tra ProductService
curl http://localhost:9001/products/1 ^
  -H "Authorization: Bearer YOUR_TOKEN"
```

**Giải pháp:**
- Xác nhận ProductService đang chạy.
- Xác nhận `productservice.url` trong `orderservice/conf/application.conf`.

---

## 8. Tài liệu liên quan

- [productservice/README.md](productservice/README.md) - API và giao diện quản lý sản phẩm
- [orderservice/README.md](orderservice/README.md) - API và quy tắc nghiệp vụ của OrderService
- [orderservice/TESTING.md](orderservice/TESTING.md) - Hướng dẫn kiểm thử OrderService
- [reportingservice/README.md](reportingservice/README.md) - API và quy tắc lập báo cáo
- [database/soa_sales.sql](database/soa_sales.sql) - Schema dùng chung cho toàn hệ thống

---

## 9. Quy trình kiểm thử minh họa

```
1. Khởi động các dịch vụ (start-all-services.bat)
   └─> AuthService (9000), ProductService (9001), OrderService (9002), ReportingService (9003)

2. Đăng nhập
   └─> POST /auth/login → nhận JWT

3. Xem sản phẩm hiện có
   └─> GET /products → lấy danh sách sản phẩm và tồn kho

4. Tạo đơn hàng
   └─> POST /orders → tạo đơn với thông tin khách hàng

5. Thêm sản phẩm vào đơn
   └─> POST /order_items → OrderService tự động:
       ├─> gọi ProductService để kiểm tra sản phẩm
       ├─> kiểm tra và cập nhật tồn kho
       ├─> lưu giá bán và giá vốn tại thời điểm đặt hàng
       └─> cập nhật tổng tiền đơn hàng

   Không gọi PUT /products/:id để trừ kho lần nữa; OrderService đã cập nhật tồn kho trong bước này.

6. Xem đơn hàng
   └─> GET /orders/1 → xem thông tin đơn hàng

7. Cập nhật trạng thái
   └─> PUT /orders/1 {"status":"completed"}

8. Tạo báo cáo
   ├─> POST /reports/orders {"order_id":1} → nhận order_report_id
   └─> POST /reports/products với order_report_id và danh sách sản phẩm

9. Kiểm tra trường hợp tồn kho không đủ
   └─> POST /order_items {quantity: 9999}
       └─> API trả về lỗi "Sản phẩm không đủ tồn kho"
```

## 10. Kết luận

Hệ thống gồm bốn dịch vụ SOA, xác thực JWT, giao tiếp liên dịch vụ giữa OrderService và ProductService, kiểm tra tồn kho tự động, các REST API nghiệp vụ và tập lệnh hỗ trợ kiểm thử.
