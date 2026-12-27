IF DB_ID(N'soa_product') IS NULL
    CREATE DATABASE soa_product;
GO

USE soa_product;
GO

IF OBJECT_ID(N'dbo.products', N'U') IS NULL
BEGIN
    CREATE TABLE products (
        id INT IDENTITY(1,1) PRIMARY KEY,
        name NVARCHAR(255) NOT NULL,
        description NVARCHAR(MAX),
        price DECIMAL(10, 2) NOT NULL,
        cost DECIMAL(10, 2) NOT NULL CONSTRAINT DF_products_cost DEFAULT 0,
        quantity INT NOT NULL,
        created_at DATETIME2 DEFAULT GETDATE(),
        updated_at DATETIME2 DEFAULT GETDATE()
    );
END
ELSE IF COL_LENGTH(N'dbo.products', N'cost') IS NULL
BEGIN
    -- Existing products receive 0 and should be updated with their actual purchase cost.
    ALTER TABLE dbo.products
        ADD cost DECIMAL(10, 2) NOT NULL CONSTRAINT DF_products_cost DEFAULT 0;
END
GO

-- Giá vốn dưới đây là dữ liệu mẫu; cập nhật theo giá nhập thực tế của cửa hàng.
IF NOT EXISTS (SELECT 1 FROM products)
BEGIN
    INSERT INTO products (name, description, price, cost, quantity) VALUES
    (N'Laptop Dell XPS', N'Laptop van phong cao cap', 25000000.00, 20000000.00, 9),
    (N'Ban phim Co Keychron', N'Ban phim co Bluetooth', 2000000.00, 1400000.00, 23),
    (N'Chuot Khong Day Logitech', N'Chuot wireless ergonomic', 850000.00, 550000.00, 50),
    (N'Man Hinh LG UltraWide 29 inch', N'Man hinh cho do hoa va giai tri', 6500000.00, 5000000.00, 15),
    (N'Tai Nghe Sony WH-1000XM5', N'Tai nghe chong on chu dong ANC', 7900000.00, 6200000.00, 20),
    (N'Loa Bluetooth JBL Flip 6', N'Loa chong nuoc di dong', 2400000.00, 1800000.00, 30),
    (N'O Cung SSD Samsung 1TB', N'Nvme M.2 PCIe Gen 4', 2100000.00, 1500000.00, 40),
    (N'Ram Corsair Vengeance 16GB', N'DDR4 3200MHz', 1200000.00, 800000.00, 35),
    (N'Sac Du Phong Anker 20000mAh', N'Ho tro sac nhanh PD 20W', 950000.00, 650000.00, 60),
    (N'Webcam Logitech C920', N'Do phan giai Full HD 1080p', 1600000.00, 1100000.00, 18),
    (N'Ghe Van Phong Ergonomic', N'Ghe luoi nga lung thoai mai', 3200000.00, 2500000.00, 12),
    (N'Hub chuyen doi Type-C 7 trong 1', N'Cong HDMI, USB 3.0, SD Card', 650000.00, 450000.00, 45);
END
GO