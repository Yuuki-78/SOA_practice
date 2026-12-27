# Hướng dẫn kiểm thử OrderService

## 1. Chuẩn bị môi trường

### 1.1. Tạo cơ sở dữ liệu dùng chung

Chạy từ thư mục gốc project bằng PowerShell:

```powershell
sqlcmd -S 127.0.0.1,1433 -U sa -P '<SQL_PASSWORD>' -i database\soa_sales.sql -b
```

### 1.2. Khởi động các dịch vụ cần thiết

Trong từng cửa sổ PowerShell, khai báo thông tin SQL Server và cùng một giá trị khóa JWT:

```powershell
$env:SOA_DB_USERNAME = 'sa'
$env:SOA_DB_PASSWORD = '<SQL_PASSWORD>'
$env:SOA_JWT_SECRET = '<cùng một khóa bí mật dài cho các dịch vụ>'
```

Thay các giá trị mẫu bằng thông tin của môi trường cục bộ. Không đưa mật khẩu hoặc khóa JWT thực tế vào Git. Sau đó khởi động AuthService, ProductService và OrderService:

```powershell
# Cửa sổ 1: AuthService (cổng 9000)
Set-Location D:\SOA_pratice\authservice
sbt run

# Cửa sổ 2: ProductService (cổng 9001)
Set-Location D:\SOA_pratice\productservice
sbt run

# Cửa sổ 3: OrderService (cổng 9002)
Set-Location D:\SOA_pratice\orderservice
sbt run
```

## 2. Lấy JWT

```bash
# Gửi yêu cầu đăng nhập đến AuthService
curl -X POST http://localhost:9000/auth/login \
  -H "Content-Type: application/json" \
  -d "{\"username\":\"admin\",\"password\":\"123456\"}"
```

Response:
```json
{
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9..."
}
```

Sử dụng token nhận được trong header `Authorization` của các yêu cầu tiếp theo.

## 3. Kiểm thử API đơn hàng

### 3.1. Lấy danh sách đơn hàng

```bash
curl -X GET http://localhost:9002/orders \
  -H "Authorization: Bearer YOUR_TOKEN_HERE"
```

### 3.2. Lấy thông tin đơn hàng

```bash
curl -X GET http://localhost:9002/orders/1 \
  -H "Authorization: Bearer YOUR_TOKEN_HERE"
```

### 3.3. Tạo đơn hàng

```bash
curl -X POST http://localhost:9002/orders \
  -H "Authorization: Bearer YOUR_TOKEN_HERE" \
  -H "Content-Type: application/json" \
  -d "{
    \"customer_name\": \"Test Customer\",
    \"customer_email\": \"test@example.com\",
    \"status\": \"pending\"
  }"
```

### 3.4. Cập nhật trạng thái đơn hàng

```bash
curl -X PUT http://localhost:9002/orders/1 \
  -H "Authorization: Bearer YOUR_TOKEN_HERE" \
  -H "Content-Type: application/json" \
  -d "{\"status\": \"completed\"}"
```

### 3.5. Xóa đơn hàng

```bash
curl -X DELETE http://localhost:9002/orders/3 \
  -H "Authorization: Bearer YOUR_TOKEN_HERE"
```

## 4. Kiểm thử API chi tiết đơn hàng

### 4.1. Lấy danh sách chi tiết đơn hàng

```bash
curl -X GET http://localhost:9002/order_items \
  -H "Authorization: Bearer YOUR_TOKEN_HERE"
```

### 4.2. Thêm sản phẩm vào đơn hàng

```bash
# Thêm sản phẩm ID 1 với số lượng 2
curl -X POST http://localhost:9002/order_items \
  -H "Authorization: Bearer YOUR_TOKEN_HERE" \
  -H "Content-Type: application/json" \
  -d "{
    \"order_id\": 1,
    \"product_id\": 1,
    \"quantity\": 2
  }"
```

Quy trình xử lý:
1. OrderService gọi ProductService: `GET /products/1`
2. Lấy thông tin: tên, giá bán, giá vốn, số lượng tồn kho (`quantity`)
3. Kiểm tra tồn kho có đủ số lượng đặt không
4. Nếu đủ hàng: giảm tồn kho, lưu `unit_price`/`unit_cost` vào order_item và cập nhật total_amount
5. Nếu không đủ: trả về lỗi và không tạo mặt hàng

### 4.3. Kiểm tra trường hợp tồn kho không đủ

```bash
# Giả sử sản phẩm ID 1 còn 5 đơn vị; gửi yêu cầu đặt 100 đơn vị.
curl -X POST http://localhost:9002/order_items \
  -H "Authorization: Bearer YOUR_TOKEN_HERE" \
  -H "Content-Type: application/json" \
  -d "{
    \"order_id\": 1,
    \"product_id\": 1,
    \"quantity\": 100
  }"
```

Phản hồi dự kiến:
```json
{
  "error": "Sản phẩm không đủ tồn kho",
  "available_quantity": 5
}
```

### 4.4. Cập nhật số lượng sản phẩm trong đơn

```bash
curl -X PUT http://localhost:9002/order_items/1 \
  -H "Authorization: Bearer YOUR_TOKEN_HERE" \
  -H "Content-Type: application/json" \
  -d "{\"quantity\": 5}"
```

### 4.5. Xóa chi tiết đơn hàng

```bash
curl -X DELETE http://localhost:9002/order_items/1 \
  -H "Authorization: Bearer YOUR_TOKEN_HERE"
```

## 5. Kiểm thử bằng Postman

### Ví dụ cấu hình collection

```json
{
  "info": {
    "name": "OrderService Tests"
  },
  "item": [
    {
      "name": "1. Đăng nhập",
      "request": {
        "method": "POST",
        "url": "http://localhost:9000/auth/login",
        "body": {
          "mode": "raw",
          "raw": "{\"username\":\"admin\",\"password\":\"123456\"}"
        }
      }
    },
    {
      "name": "2. Lấy danh sách đơn hàng",
      "request": {
        "method": "GET",
        "url": "http://localhost:9002/orders",
        "header": [
          {
            "key": "Authorization",
            "value": "Bearer {{token}}"
          }
        ]
      }
    },
    {
      "name": "3. Tạo đơn hàng",
      "request": {
        "method": "POST",
        "url": "http://localhost:9002/orders",
        "header": [
          {
            "key": "Authorization",
            "value": "Bearer {{token}}"
          }
        ],
        "body": {
          "mode": "raw",
          "raw": "{\"customer_name\":\"Test\",\"customer_email\":\"test@example.com\"}"
        }
      }
    },
    {
      "name": "4. Thêm sản phẩm vào đơn hàng",
      "request": {
        "method": "POST",
        "url": "http://localhost:9002/order_items",
        "header": [
          {
            "key": "Authorization",
            "value": "Bearer {{token}}"
          }
        ],
        "body": {
          "mode": "raw",
          "raw": "{\"order_id\":1,\"product_id\":1,\"quantity\":2}"
        }
      }
    }
  ]
}
```

## Kết quả kiểm thử dự kiến

**Các thao tác thành công:**
- Tạo đơn hàng mới.
- Thêm sản phẩm khi tồn kho đáp ứng số lượng yêu cầu.
- Tính tổng tiền đơn hàng.
- Cập nhật trạng thái đơn hàng.
- Xóa đơn hàng hoặc chi tiết đơn theo quyền được cấp.

**Các trường hợp bị từ chối:**
- Thiếu token hoặc token không hợp lệ: `401 Unauthorized`.
- Tồn kho không đủ: `400 Bad Request`.
- ProductService không hoạt động: `400 Bad Request`.
- ID không tồn tại: `404 Not Found`.

## 6. Khắc phục sự cố

### Không lấy được thông tin sản phẩm từ ProductService

**Nguyên nhân:**
- ProductService chưa chạy
- Token không được forward đúng cách
- URL sai trong `application.conf`

**Giải pháp:**
```bash
# Kiểm tra ProductService
curl http://localhost:9001

# Kiểm tra config
cat conf/application.conf | grep productservice.url
```

### Token không hợp lệ

**Nguyên nhân:**
- Token hết hạn
- Secret key khác nhau giữa các service

**Giải pháp:**
- Lấy token mới từ AuthService
- Đảm bảo biến môi trường `SOA_JWT_SECRET` có cùng giá trị ở tất cả service

### Không kết nối được cơ sở dữ liệu

**Giải pháp:**
```bash
# Kiểm tra database dùng chung
sqlcmd -S 127.0.0.1,1433 -U sa -P '<SQL_PASSWORD>' -Q "SELECT name FROM sys.databases WHERE name = 'soa_sales'"
```
