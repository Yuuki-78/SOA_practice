# ReportingService — báo cáo bán hàng

ReportingService chạy tại `http://localhost:9003`, lưu báo cáo doanh thu, chi phí và lợi nhuận theo đơn hàng và theo sản phẩm. Service đọc đơn hàng/chi tiết qua OrderService (`http://localhost:9002`) và đọc tồn kho hiện tại từ ProductService (`http://localhost:9001`). Database dùng chung hiện tại là `soa_sales`.

## Xác thực và quyền

Mọi API yêu cầu JWT trong header:

```http
Authorization: Bearer <JWT>
Content-Type: application/json
```

Lấy token tại `POST http://localhost:9000/auth/login`. Cả `admin` và `staff` có thể xem và tạo báo cáo; chỉ `admin` được xóa báo cáo.

## Quy trình lập báo cáo

Chỉ lập báo cáo cho đơn `completed` có ít nhất một sản phẩm. Trong quy trình giao diện, dữ liệu sản phẩm được nhóm theo `product_id` từ các chi tiết đơn; doanh thu và chi phí được tính bằng giá đã chụp lúc bán. Tạo báo cáo theo thứ tự sau:

1. Tạo báo cáo đơn hàng bằng `POST /reports/orders`.
2. Dùng ID báo cáo trả về làm `order_report_id` để tạo các báo cáo sản phẩm bằng `POST /reports/products`.
3. Tra cứu bằng các API GET.

### Báo cáo đơn hàng

```http
POST http://localhost:9003/reports/orders
Authorization: Bearer <JWT>
Content-Type: application/json

{ "order_id": 12 }
```

ReportingService đọc đơn từ OrderService, chỉ chấp nhận trạng thái `completed`, sau đó tính:

```text
total_revenue = SUM(unit_price × quantity)
total_cost    = SUM(unit_cost × quantity)
total_profit  = total_revenue - total_cost
```

Các giá `unit_price` và `unit_cost` là bản chụp được lưu trong `order_items` khi thêm sản phẩm vào đơn, không phải giá hiện tại của catalog. Response thành công trả về `id` báo cáo cùng các tổng tiền. API tạo báo cáo đơn không tự tạo báo cáo sản phẩm. Gọi lại POST cho cùng một đơn có thể tạo báo cáo đơn trùng; hãy kiểm tra báo cáo hiện có trước khi gửi lại.

### Báo cáo sản phẩm

Gửi một danh sách sản phẩm trong cùng request:

```http
POST http://localhost:9003/reports/products
Authorization: Bearer <JWT>
Content-Type: application/json

{
  "order_report_id": 8,
  "products": [
    {
      "product_id": 3,
      "total_sold": 2,
      "revenue": 5000000,
      "cost": 3500000
    }
  ]
}
```

Mỗi phần tử cần `product_id`, `total_sold`, `revenue`, `cost`; ID và số lượng phải lớn hơn 0, số tiền không âm. `order_report_id` phải trỏ tới báo cáo đơn đã tồn tại.

- Client tính `total_sold` bằng tổng số lượng của sản phẩm trong đơn.
- `revenue` là tổng `unit_price × quantity`; `cost` là tổng `unit_cost × quantity` từ các dòng hàng tương ứng.
- Service tự tính `profit = revenue - cost`.
- Service gọi ProductService để chụp `current_stock` tại thời điểm lập báo cáo; không gửi `current_stock` hoặc `profit`.
- Giao diện thực hiện phép nhóm và tính toán này từ các dòng hàng đã lưu. Khi gọi API trực tiếp, client chịu trách nhiệm gửi đúng số liệu doanh thu/chi phí.

API cũng chấp nhận một đối tượng sản phẩm đơn lẻ ở cùng cấp với `order_report_id`, nhưng dùng mảng `products` khi gửi nhiều sản phẩm.

## API

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/reports/orders` | Danh sách báo cáo đơn |
| `GET` | `/reports/orders/:id` | Chi tiết một báo cáo đơn |
| `POST` | `/reports/orders` | Tạo báo cáo cho đơn đã hoàn thành |
| `DELETE` | `/reports/orders/:id` | Xóa báo cáo đơn (admin) |
| `GET` | `/reports/products` | Danh sách các dòng báo cáo sản phẩm |
| `GET` | `/reports/products/:id` | Chi tiết một dòng báo cáo sản phẩm |
| `POST` | `/reports/products` | Tạo một hoặc nhiều dòng báo cáo sản phẩm |
| `DELETE` | `/reports/products/:id` | Xóa dòng báo cáo sản phẩm (admin) |

`GET /reports/products` trả về các dòng báo cáo đã lưu, không phải một tổng doanh số trọn đời theo sản phẩm. Muốn tổng hợp nhiều đơn, cộng các trường `total_sold`, `revenue`, `cost`, `profit` theo `product_id` ở client. Database có view tổng hợp, nhưng hiện chưa có API route công khai cho view đó.

## Dữ liệu báo cáo

Báo cáo đơn gồm: `id`, `order_id`, `total_revenue`, `total_cost`, `total_profit`, `created_at`.

Dòng báo cáo sản phẩm gồm: `id`, `order_report_id`, `product_id`, `total_sold`, `current_stock`, `revenue`, `cost`, `profit`. Các trường tiền dùng `DECIMAL(18,2)` trong schema hiện tại.

## Chạy service

1. Đảm bảo SQL Server và database `soa_sales` đã sẵn sàng; xem [script schema dùng chung](../database/soa_sales.sql).
2. Kiểm tra `orderservice.url`, `productservice.url` và cấu hình database trong `conf\application.conf`.
3. Khởi chạy OrderService và ProductService trước, sau đó chạy từ thư mục service:

```powershell
sbt run
```

Service lắng nghe tại http://localhost:9003. Nếu một dịch vụ phụ thuộc không chạy hoặc trả dữ liệu không hợp lệ, thao tác lập báo cáo có thể thất bại.
