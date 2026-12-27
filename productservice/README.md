# ProductService — quản lý sản phẩm

ProductService cung cấp giao diện quản lý và API cho danh mục sản phẩm, giá bán, giá vốn và tồn kho. Dịch vụ chạy tại `http://localhost:9001` và sử dụng SQL Server database `soa_sales` dùng chung với các dịch vụ còn lại.

## Chức năng

- Tra cứu, tạo, cập nhật và xóa sản phẩm.
- Lưu giá bán, giá vốn và số lượng tồn kho hiện tại.
- Cung cấp giao diện quản lý tại `/`.
- Cho phép OrderService đọc thông tin sản phẩm và cập nhật tồn kho qua REST API.

Khi tạo hoặc cập nhật chi tiết đơn hàng, OrderService chịu trách nhiệm kiểm tra và điều chỉnh tồn kho. Client không gọi thêm API cập nhật tồn kho cho cùng thao tác, tránh giảm số lượng hai lần.

## Xác thực và phân quyền

Các API sản phẩm yêu cầu JWT trong header:

```http
Authorization: Bearer <JWT>
Content-Type: application/json
```

Lấy token bằng `POST http://localhost:9000/auth/login`. Vai trò `admin` và `staff` được xem, tạo và cập nhật sản phẩm. Chỉ `admin` được xóa sản phẩm. API từ chối yêu cầu thiếu token, token không hợp lệ hoặc vai trò không còn khớp với tài khoản trong cơ sở dữ liệu.

## API

| Method | Endpoint | Quyền | Mô tả |
|---|---|---|---|
| `GET` | `/products` | `admin`, `staff` | Liệt kê sản phẩm |
| `GET` | `/products/:id` | `admin`, `staff` | Lấy sản phẩm theo ID |
| `POST` | `/products` | `admin`, `staff` | Tạo sản phẩm |
| `PUT` | `/products/:id` | `admin`, `staff` | Cập nhật thông tin sản phẩm |
| `DELETE` | `/products/:id` | `admin` | Xóa sản phẩm |

### Cấu trúc sản phẩm

Các API đọc trả về đối tượng sản phẩm với các trường:

```json
{
  "id": 1,
  "name": "Sản phẩm mẫu",
  "description": "Mô tả sản phẩm",
  "price": 1500000.00,
  "cost": 1100000.00,
  "quantity": 20,
  "created_at": "2026-12-27T00:00:00.000+00:00",
  "updated_at": "2026-12-27T00:00:00.000+00:00"
}
```

`price` và `cost` là số không âm; `quantity` là số nguyên không âm. Cơ sở dữ liệu lưu các trường tiền với kiểu `DECIMAL(18,2)`.

### Tạo sản phẩm

Gửi `name`, `price`, `cost` và `quantity`. `description` là tùy chọn.

```http
POST http://localhost:9001/products
Authorization: Bearer <JWT>
Content-Type: application/json

{
  "name": "Sản phẩm mẫu",
  "description": "Mô tả sản phẩm",
  "price": 1500000,
  "cost": 1100000,
  "quantity": 20
}
```

Yêu cầu hợp lệ trả về HTTP `201 Created`.

### Cập nhật sản phẩm

Gửi các trường cần thay đổi trong body JSON:

```http
PUT http://localhost:9001/products/1
Authorization: Bearer <JWT>
Content-Type: application/json

{
  "price": 1450000,
  "quantity": 18
}
```

Yêu cầu hợp lệ trả về HTTP `200 OK`. Giá trị `price`, `cost` và `quantity` không được âm.

## Mã phản hồi thường gặp

| HTTP status | Ý nghĩa |
|---|---|
| `200 OK` | Đọc, cập nhật hoặc xóa dữ liệu thành công |
| `201 Created` | Tạo sản phẩm thành công |
| `400 Bad Request` | JSON thiếu trường bắt buộc hoặc dữ liệu không hợp lệ |
| `401 Unauthorized` | Thiếu JWT, token không hợp lệ hoặc phiên đã bị thu hồi |
| `403 Forbidden` | Vai trò `staff` gửi yêu cầu xóa |
| `404 Not Found` | Không tìm thấy sản phẩm theo ID |
| `500 Internal Server Error` | Lỗi truy cập cơ sở dữ liệu |

## Chạy dịch vụ

### Yêu cầu

- SQL Server đang chạy và cho phép kết nối TCP.
- JDK và SBT tương thích với cấu hình Play Framework.
- Database `soa_sales` được khởi tạo bằng [`database/soa_sales.sql`](../database/soa_sales.sql).

### Khởi động cùng hệ thống

Từ thư mục gốc dự án, chạy:

```powershell
.\start-all-services.bat
```

Tập lệnh yêu cầu thông tin đăng nhập SQL Server, tạo khóa JWT dùng chung và khởi chạy cả bốn dịch vụ. Giao diện quản lý có tại `http://localhost:9001`.

### Khởi động riêng ProductService

Đặt các biến môi trường trong PowerShell. Giá trị `SOA_JWT_SECRET` phải trùng với khóa AuthService:

```powershell
$env:SOA_DB_USERNAME = 'sa'
$env:SOA_DB_PASSWORD = '<SQL_PASSWORD>'
$env:SOA_JWT_SECRET = '<khóa bí mật dùng chung với AuthService>'
Set-Location D:\SOA_pratice\productservice
sbt run
```

Không lưu mật khẩu SQL Server hoặc khóa JWT thực tế vào Git.
