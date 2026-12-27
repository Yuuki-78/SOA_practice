# 🚀 Quick Start Guide - SOA Services

## Bước 1: Chuẩn bị Database

Tất cả service dùng chung database `soa_sales`. Mở PowerShell tại thư mục project và chạy script nếu cần tạo lại database:

```powershell
sqlcmd -S 127.0.0.1,1433 -U sa -P '<SQL_PASSWORD>' -i database\soa_sales.sql -b
```

Script tạo các bảng `users`, `products`, `orders`, `order_items`, `orders_reports` và `product_reports`, kèm dữ liệu mẫu có liên kết cho từng nghiệp vụ: 10 users, 10 products, 10 orders, 16 order items và các báo cáo cho đơn đã hoàn thành. Có tài khoản `admin` / `123456`. Chạy lại script không xóa database cũ hoặc chèn lặp bộ dữ liệu mẫu.

---

## Bước 2: Khởi động tất cả Services

### Cách 1: Dùng Batch Script (Khuyến nghị - Tự động)

```powershell
# Chạy trong cùng PowerShell để dùng JDK 22
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-22'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
Set-Location D:\SOA_pratice
.\start-all-services.bat
```

Chạy file `.bat`; file này gọi `start-all-services.ps1` để hỏi tên đăng nhập SQL Server (mặc định `sa`) và mật khẩu (nhập ẩn), rồi tự tạo khóa JWT dùng chung trong lần chạy này. Không cần mở file `.ps1` trực tiếp. Thông tin chỉ được truyền cho các cửa sổ service ở máy local, không lưu vào mã nguồn.

**Đợi 30-60 giây** cho các service khởi động hoàn toàn.

### Cách 2: Start thủ công (Manual)

Mở 4 cửa sổ PowerShell riêng. Trong mỗi cửa sổ, đặt `SOA_DB_USERNAME`, `SOA_DB_PASSWORD` và cùng một `SOA_JWT_SECRET`; đặt `JAVA_HOME` nếu cần dùng JDK 22, sau đó chạy `sbt run` trong thư mục service tương ứng:

```bash
# Terminal 1
Set-Location D:\SOA_pratice\authservice
sbt run

# Terminal 2
Set-Location D:\SOA_pratice\productservice
sbt run

# Terminal 3
Set-Location D:\SOA_pratice\orderservice
sbt run

# Terminal 4
Set-Location D:\SOA_pratice\reportingservice
sbt run
```

---

## Bước 3: Kiểm tra Services đang chạy

Mở browser và truy cập:
- http://localhost:9000 - AuthService ✓
- http://localhost:9001 - Giao diện quản lý bán hàng (đăng nhập `admin` / `123456`) và ProductService API ✓
- http://localhost:9002 - OrderService ✓
- http://localhost:9003 - ReportingService ✓

Đăng nhập tại giao diện để quản lý sản phẩm, tạo/cập nhật đơn hàng và xem báo cáo. Các cổng còn lại là API, không phải trang giao diện.

### Tài khoản mẫu và phân quyền

- Quản trị viên: `admin` / `123456` — toàn quyền, có mục **Tài khoản** để đổi vai trò.
- Nhân viên: `manager` / `123456` — quản lý sản phẩm, xử lý đơn, xem/lập báo cáo; không có quyền xóa dữ liệu hoặc đổi vai trò.
- Đổi vai trò sẽ thu hồi token hiện tại của tài khoản đó; hãy đăng nhập lại để nhận quyền mới.

---

## Bước 4: Test APIs

### Cách 1: Dùng Batch Script (Tự động test cơ bản)

```bash
# Double-click file này
test-apis.bat
```

Script sẽ tự động:
1. ✅ Kiểm tra services đang chạy
2. ✅ Login và lấy JWT token
3. ✅ Test GET products
4. ✅ Test GET orders
5. ✅ Test CREATE order
6. ✅ Test ADD product to order (với stock check)

### Cách 2: Dùng Postman (Test chi tiết)

1. **Import Collection:**
   - Mở Postman
   - Import file: `SOA_Services.postman_collection.json`

2. **Tạo Environment:**
   - Tạo environment mới tên "SOA Local"
   - Thêm variable: `jwt_token` (để lưu token)

3. **Chạy Tests:**
   - Chạy folder "1. Authentication" → Login để lấy token
   - Token sẽ tự động lưu vào environment variable
   - Chạy các folder còn lại theo thứ tự để tạo đơn, thêm sản phẩm, hoàn tất đơn và lập báo cáo
   - Request "Create Product" là tùy chọn; bỏ chọn nếu không muốn thêm sản phẩm kiểm thử

> Collection tạo dữ liệu đơn hàng/báo cáo và làm giảm tồn kho ròng 1 sản phẩm trong quy trình mẫu. Chỉ chạy trên database kiểm thử; không chạy lặp nếu không muốn phát sinh thêm dữ liệu.

### Cách 3: Dùng curl (Manual)

```bash
# 1. Login
curl -X POST http://localhost:9000/auth/login ^
  -H "Content-Type: application/json" ^
  -d "{\"username\":\"admin\",\"password\":\"123456\"}"

# Response: {"token":"eyJ..."}
# Copy token này!

# 2. Get Products
curl -X GET http://localhost:9001/products ^
  -H "Authorization: Bearer YOUR_TOKEN_HERE"

# 3. Get Orders
curl -X GET http://localhost:9002/orders ^
  -H "Authorization: Bearer YOUR_TOKEN_HERE"

# 4. Create Order
curl -X POST http://localhost:9002/orders ^
  -H "Authorization: Bearer YOUR_TOKEN_HERE" ^
  -H "Content-Type: application/json" ^
  -d "{\"customer_name\":\"John Doe\",\"customer_email\":\"john@example.com\"}"

# 5. Add Product to Order (Auto check stock)
curl -X POST http://localhost:9002/order_items ^
  -H "Authorization: Bearer YOUR_TOKEN_HERE" ^
  -H "Content-Type: application/json" ^
  -d "{\"order_id\":1,\"product_id\":1,\"quantity\":2}"
```

---

## Bước 5: Dừng tất cả Services

### Cách 1: Dùng Batch Script

```bash
# Double-click file này
stop-all-services.bat
```

### Cách 2: Manual

Đóng 3 terminal windows hoặc nhấn `Ctrl+C` trong mỗi terminal.

---

## 📋 Checklist Hoàn thành Bài thực hành

### ✅ Yêu cầu bắt buộc:

- [ ] Database `soa_sales` đã được tạo
- [ ] Bảng `orders` và `order_items` có dữ liệu mẫu
- [ ] OrderService chạy trên port 9002
- [ ] API GET /orders hoạt động
- [ ] API GET /orders/:id hoạt động
- [ ] API POST /orders hoạt động
- [ ] API PUT /orders/:id hoạt động
- [ ] API DELETE /orders/:id hoạt động
- [ ] API GET /order_items hoạt động
- [ ] API GET /order_items/:id hoạt động
- [ ] API POST /order_items hoạt động
- [ ] API PUT /order_items/:id hoạt động
- [ ] API DELETE /order_items/:id hoạt động
- [ ] JWT Authentication hoạt động (tất cả API yêu cầu token)
- [ ] Kiểm tra tồn kho từ ProductService khi tạo order_item

### ✅ Tính năng nâng cao:

- [x] Tự động tính tổng tiền đơn hàng (total_amount)
- [x] Kiểm tra tồn kho tự động khi thêm sản phẩm
- [x] Trả về lỗi nếu sản phẩm không đủ hàng
- [x] Cập nhật total_amount khi thêm/sửa/xóa order_item
- [x] Database trigger cho updated_at
- [x] Foreign key constraint giữa orders và order_items

---

## 🐛 Troubleshooting

### Lỗi: "SBT not found"

**Giải pháp:** Install SBT từ https://www.scala-sbt.org/download.html

### Lỗi: "Cannot connect to database"

**Kiểm tra:**
```bash
# Test SQL Server connection
sqlcmd -S 127.0.0.1,1433 -U sa -P '<SQL_PASSWORD>' -Q "SELECT @@VERSION"
```

**Giải pháp:**
- Đảm bảo SQL Server đang chạy
- Kiểm tra username/password trong `conf/application.conf`
- Đảm bảo database `soa_sales` đã được tạo bằng `database\soa_sales.sql`

### Lỗi: "Port already in use"

**Giải pháp:**
```bash
# Tìm process đang dùng port
netstat -ano | findstr :9002

# Kill process
taskkill /PID <PID_NUMBER> /F
```

### Lỗi: "Token không hợp lệ"

**Giải pháp:**
- Lấy token mới từ AuthService
- Đảm bảo biến môi trường `SOA_JWT_SECRET` có cùng giá trị ở tất cả service

### Lỗi: "Không thể lấy thông tin sản phẩm từ ProductService"

**Kiểm tra:**
```bash
# Test ProductService
curl http://localhost:9001/products/1 ^
  -H "Authorization: Bearer YOUR_TOKEN"
```

**Giải pháp:**
- Đảm bảo ProductService đang chạy
- Kiểm tra `productservice.url` trong `orderservice/conf/application.conf`

---

## 📚 Tài liệu thêm

- **README.md** - Chi tiết về OrderService
- **TESTING.md** - Hướng dẫn test chi tiết
- **database/soa_sales.sql** - Schema dùng chung cho toàn hệ thống

---

## 🎯 Demo Flow hoàn chỉnh

```
1. Start all services (start-all-services.bat)
   └─> AuthService (9000), ProductService (9001), OrderService (9002)

2. Login
   └─> POST /auth/login → Get JWT token

3. Xem sản phẩm có sẵn
   └─> GET /products → Lấy danh sách sản phẩm và tồn kho

4. Tạo đơn hàng
   └─> POST /orders → Tạo đơn hàng với thông tin khách hàng

5. Thêm sản phẩm vào đơn
   └─> POST /order_items → OrderService tự động:
       ├─> Gọi ProductService kiểm tra sản phẩm
       ├─> Kiểm tra và cập nhật tồn kho
       ├─> Lưu giá bán và giá vốn tại thời điểm đặt hàng
       └─> Cập nhật tổng tiền đơn hàng

   Không gọi PUT /products/:id để trừ kho lần nữa từ client; OrderService đã cập nhật ProductService trong bước này.

6. Xem đơn hàng
   └─> GET /orders/1 → Xem chi tiết đơn đã tạo

7. Cập nhật trạng thái
   └─> PUT /orders/1 {"status":"completed"}

8. Tạo báo cáo
   ├─> POST /reports/orders {"order_id":1} → nhận order_report_id
   └─> POST /reports/products với order_report_id và danh sách sản phẩm đã bán
9. Test case không đủ hàng
   └─> POST /order_items {quantity: 9999}
       └─> ❌ Error: "Sản phẩm không đủ tồn kho"
```

---

## ✅ Kết luận

Bạn đã có:
- ✅ 3 services hoạt động độc lập (SOA)
- ✅ JWT authentication
- ✅ Inter-service communication (OrderService → ProductService)
- ✅ Kiểm tra tồn kho tự động
- ✅ RESTful APIs đầy đủ
- ✅ Scripts tự động hóa test

**Chúc bạn hoàn thành tốt bài thực hành! 🎉**
