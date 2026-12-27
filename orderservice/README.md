# OrderService — quản lý đơn hàng

OrderService chạy tại `http://localhost:9002`, quản lý đơn hàng và chi tiết đơn. Khi thêm hoặc thay đổi số lượng sản phẩm, service gọi ProductService (`http://localhost:9001`) để kiểm tra và cập nhật tồn kho. Dữ liệu của service hiện nằm trong database dùng chung `soa_sales`.

## Xác thực và quyền

Các API bên dưới yêu cầu:

```http
Authorization: Bearer <JWT>
Content-Type: application/json
```

Lấy JWT từ `POST http://localhost:9000/auth/login`. `admin` có toàn quyền. `staff` được quản lý đơn, chi tiết đơn và xem dữ liệu nhưng không được gọi API xóa; chỉ `admin` được xóa đơn/chi tiết. Chỉ `admin` được gửi `unit_price` khi cập nhật một chi tiết đơn.

## Vòng đời đơn hàng

- `POST /orders` nhận `customer_name`, `customer_email` và luôn tạo đơn ở trạng thái `pending`.
- Chỉ được thêm, sửa hoặc xóa chi tiết khi đơn còn `pending`.
- Chuyển `pending` sang `completed` chỉ khi đơn có ít nhất một chi tiết. Việc thanh toán/vận chuyển bên thứ ba được giả định đã hoàn tất trước khi client gửi trạng thái này.
- Có thể chuyển `pending` sang `cancelled`; tồn kho các mặt hàng của đơn được hoàn lại.
- Không chuyển trạng thái từ `completed` hoặc `cancelled` sang trạng thái khác.
- Xóa đơn `pending` sẽ hoàn lại tồn kho. Xóa đơn ở trạng thái khác không hoàn tồn kho.

## API

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/orders` | Liệt kê đơn hàng mới nhất trước |
| `GET` | `/orders/:id` | Lấy một đơn hàng |
| `POST` | `/orders` | Tạo đơn `pending` |
| `PUT` | `/orders/:id` | Cập nhật trạng thái |
| `DELETE` | `/orders/:id` | Xóa đơn (admin) |
| `GET` | `/order_items` | Liệt kê chi tiết đơn |
| `GET` | `/order_items/:id` | Lấy một chi tiết đơn |
| `POST` | `/order_items` | Thêm sản phẩm vào đơn `pending` |
| `PUT` | `/order_items/:id` | Cập nhật số lượng; admin có thể cập nhật thêm giá bán |
| `DELETE` | `/order_items/:id` | Xóa chi tiết và hoàn tồn kho (admin; đơn phải `pending`) |

Các endpoint `GET /order_items` trả về danh sách chung; lọc theo `order_id` ở client khi cần xem các sản phẩm của một đơn.

## Quy trình đặt hàng qua API

### 1. Tạo đơn

```http
POST http://localhost:9002/orders
Authorization: Bearer <JWT>
Content-Type: application/json

{
  "customer_name": "Nguyen Van A",
  "customer_email": "a@example.com"
}
```

Response thành công có `id` của đơn mới; trạng thái ban đầu là `pending`, tổng tiền bằng 0.

### 2. Thêm từng sản phẩm

```http
POST http://localhost:9002/order_items
Authorization: Bearer <JWT>
Content-Type: application/json

{
  "order_id": 12,
  "product_id": 3,
  "quantity": 2
}
```

Request chỉ cần ID và số lượng. OrderService sẽ:

1. Lấy sản phẩm từ ProductService bằng `GET /products/:id`.
2. Từ chối nếu số lượng tồn không đủ.
3. Cập nhật tồn kho qua `PUT /products/:id`.
4. Lưu `product_name`, `unit_price`, `unit_cost` tại thời điểm đặt hàng, cùng `total_price = unit_price × quantity`.
5. Tính lại `orders.total_amount` từ các chi tiết đơn.

Không gửi giá từ client khi tạo chi tiết và **không gọi thêm `PUT /products/:id` để trừ kho**. OrderService đã điều chỉnh kho; gọi thêm sẽ trừ hai lần.

### 3. Hoàn tất hoặc hủy đơn

Sau khi quy trình thanh toán/vận chuyển giả định đã hoàn tất:

```http
PUT http://localhost:9002/orders/12
Authorization: Bearer <JWT>
Content-Type: application/json

{ "status": "completed" }
```

Để hủy đơn đang chờ, dùng `{"status":"cancelled"}`. Tồn kho được hoàn lại khi hủy. Trạng thái chỉ nhận `pending`, `completed` hoặc `cancelled`; hoàn tất đơn rỗng trả về HTTP `409`.

### 4. Sửa chi tiết đang chờ

Nhân viên có thể điều chỉnh số lượng:

```http
PUT http://localhost:9002/order_items/25
Authorization: Bearer <JWT>
Content-Type: application/json

{ "quantity": 4 }
```

Tồn kho được điều chỉnh theo phần chênh lệch và tổng tiền đơn được tính lại. Quản trị viên có thể gửi thêm `unit_price`; giá vốn không được sửa qua API này.

## Mô hình dữ liệu trả về

Đơn hàng gồm các trường chính: `id`, `customer_name`, `customer_email`, `total_amount`, `status`, `created_at`, `updated_at`.

Chi tiết đơn gồm: `id`, `order_id`, `product_id`, `product_name`, `quantity`, `unit_price`, `unit_cost`, `total_price`. Các trường tiền sử dụng `DECIMAL(18,2)` trong schema hiện tại.

## Chạy service

1. Đảm bảo SQL Server và database `soa_sales` đã sẵn sàng; xem [script schema dùng chung](../database/soa_sales.sql).
2. Kiểm tra kết nối database và `productservice.url` trong `conf\application.conf`.
3. Từ thư mục service chạy:

```powershell
sbt run
```

Service lắng nghe tại http://localhost:9002. ProductService phải chạy để thêm/sửa/xóa chi tiết có thay đổi tồn kho.
