IF DB_ID(N'soa_sales') IS NULL
    CREATE DATABASE soa_sales;
GO

USE soa_sales;
GO

IF OBJECT_ID(N'dbo.users', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.users (
        id INT IDENTITY(1,1) PRIMARY KEY,
        username VARCHAR(255) NOT NULL UNIQUE,
        password VARCHAR(255) NOT NULL,
        token VARCHAR(512) NULL,
        role VARCHAR(20) NOT NULL CONSTRAINT DF_users_role DEFAULT 'staff',
        created_at DATETIME NOT NULL DEFAULT GETDATE()
    );
END
ELSE IF COL_LENGTH(N'dbo.users', N'token') IS NULL
BEGIN
    ALTER TABLE dbo.users ADD token VARCHAR(512) NULL;
END
GO

IF COL_LENGTH(N'dbo.users', N'role') IS NULL
BEGIN
    ALTER TABLE dbo.users
        ADD role VARCHAR(20) NOT NULL CONSTRAINT DF_users_role DEFAULT 'staff';
    EXEC(N'UPDATE dbo.users SET role = ''admin'' WHERE username = ''admin''');
END
GO

UPDATE dbo.users
SET role = 'staff'
WHERE role IS NULL OR role NOT IN ('admin', 'staff');
GO

IF OBJECT_ID(N'dbo.products', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.products (
        id INT IDENTITY(1,1) PRIMARY KEY,
        name NVARCHAR(255) NOT NULL,
        description NVARCHAR(MAX) NULL,
        price DECIMAL(18, 2) NOT NULL,
        cost DECIMAL(18, 2) NOT NULL CONSTRAINT DF_products_cost DEFAULT 0,
        quantity INT NOT NULL,
        created_at DATETIME2 NOT NULL DEFAULT GETDATE(),
        updated_at DATETIME2 NOT NULL DEFAULT GETDATE()
    );
END
ELSE IF COL_LENGTH(N'dbo.products', N'cost') IS NULL
BEGIN
    ALTER TABLE dbo.products
        ADD cost DECIMAL(18, 2) NOT NULL CONSTRAINT DF_products_cost DEFAULT 0;
END
GO

IF OBJECT_ID(N'dbo.orders', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.orders (
        id INT IDENTITY(1,1) PRIMARY KEY,
        customer_name VARCHAR(255) NOT NULL,
        customer_email VARCHAR(255) NOT NULL,
        total_amount DECIMAL(18, 2) NOT NULL DEFAULT 0,
        status VARCHAR(50) NOT NULL DEFAULT 'pending',
        created_at DATETIME NOT NULL DEFAULT GETDATE(),
        updated_at DATETIME NOT NULL DEFAULT GETDATE()
    );
END
GO

IF OBJECT_ID(N'dbo.order_items', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.order_items (
        id INT IDENTITY(1,1) PRIMARY KEY,
        order_id INT NOT NULL,
        product_id INT NOT NULL,
        product_name VARCHAR(255) NOT NULL,
        quantity INT NOT NULL,
        unit_price DECIMAL(18, 2) NOT NULL,
        unit_cost DECIMAL(18, 2) NOT NULL CONSTRAINT DF_order_items_unit_cost DEFAULT 0,
        total_price DECIMAL(18, 2) NOT NULL,
        CONSTRAINT FK_order_items_orders FOREIGN KEY (order_id)
            REFERENCES dbo.orders(id) ON DELETE CASCADE
    );
END
ELSE IF COL_LENGTH(N'dbo.order_items', N'unit_cost') IS NULL
BEGIN
    ALTER TABLE dbo.order_items
        ADD unit_cost DECIMAL(18, 2) NOT NULL CONSTRAINT DF_order_items_unit_cost DEFAULT 0;
END
GO

IF OBJECT_ID(N'dbo.orders_reports', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.orders_reports (
        id INT IDENTITY(1,1) PRIMARY KEY,
        order_id INT NOT NULL,
        total_revenue DECIMAL(18, 2) NOT NULL DEFAULT 0,
        total_cost DECIMAL(18, 2) NOT NULL DEFAULT 0,
        total_profit DECIMAL(18, 2) NOT NULL DEFAULT 0,
        created_at DATETIME NOT NULL DEFAULT GETDATE()
    );
END
GO

IF OBJECT_ID(N'dbo.product_reports', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.product_reports (
        id INT IDENTITY(1,1) PRIMARY KEY,
        order_report_id INT NOT NULL,
        product_id INT NOT NULL,
        total_sold INT NOT NULL,
        current_stock INT NOT NULL DEFAULT 0,
        revenue DECIMAL(18, 2) NOT NULL,
        cost DECIMAL(18, 2) NOT NULL,
        profit DECIMAL(18, 2) NOT NULL,
        CONSTRAINT FK_product_reports_orders_reports FOREIGN KEY (order_report_id)
            REFERENCES dbo.orders_reports(id) ON DELETE CASCADE
    );
END
ELSE IF COL_LENGTH(N'dbo.product_reports', N'current_stock') IS NULL
BEGIN
    ALTER TABLE dbo.product_reports
        ADD current_stock INT NOT NULL CONSTRAINT DF_product_reports_current_stock DEFAULT 0;
END
GO

-- Widen monetary columns in databases created with the earlier precision.
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.products') AND name = N'price' AND precision < 18)
    ALTER TABLE dbo.products ALTER COLUMN price DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.products') AND name = N'cost' AND precision < 18)
    ALTER TABLE dbo.products ALTER COLUMN cost DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.orders') AND name = N'total_amount' AND precision < 18)
    ALTER TABLE dbo.orders ALTER COLUMN total_amount DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.order_items') AND name = N'unit_price' AND precision < 18)
    ALTER TABLE dbo.order_items ALTER COLUMN unit_price DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.order_items') AND name = N'unit_cost' AND precision < 18)
    ALTER TABLE dbo.order_items ALTER COLUMN unit_cost DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.order_items') AND name = N'total_price' AND precision < 18)
    ALTER TABLE dbo.order_items ALTER COLUMN total_price DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.orders_reports') AND name = N'total_revenue' AND precision < 18)
    ALTER TABLE dbo.orders_reports ALTER COLUMN total_revenue DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.orders_reports') AND name = N'total_cost' AND precision < 18)
    ALTER TABLE dbo.orders_reports ALTER COLUMN total_cost DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.orders_reports') AND name = N'total_profit' AND precision < 18)
    ALTER TABLE dbo.orders_reports ALTER COLUMN total_profit DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.product_reports') AND name = N'revenue' AND precision < 18)
    ALTER TABLE dbo.product_reports ALTER COLUMN revenue DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.product_reports') AND name = N'cost' AND precision < 18)
    ALTER TABLE dbo.product_reports ALTER COLUMN cost DECIMAL(18, 2) NOT NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.product_reports') AND name = N'profit' AND precision < 18)
    ALTER TABLE dbo.product_reports ALTER COLUMN profit DECIMAL(18, 2) NOT NULL;
GO

IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE username = 'admin')
    INSERT INTO dbo.users (username, password, role) VALUES ('admin', '123456', 'admin');
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE username = 'manager')
    INSERT INTO dbo.users (username, password, role) VALUES ('manager', '123456', 'staff');
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE username = 'nhanvien_kho')
    INSERT INTO dbo.users (username, password, role) VALUES ('nhanvien_kho', '123456', 'staff');
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE username = 'nhanvien_banhang')
    INSERT INTO dbo.users (username, password, role) VALUES ('nhanvien_banhang', '123456', 'staff');
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE username = 'user01')
    INSERT INTO dbo.users (username, password, role) VALUES ('user01', '123456', 'staff');
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE username = 'user02')
    INSERT INTO dbo.users (username, password, role) VALUES ('user02', '123456', 'staff');
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE username = 'user03')
    INSERT INTO dbo.users (username, password, role) VALUES ('user03', '123456', 'staff');
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE username = 'user04')
    INSERT INTO dbo.users (username, password, role) VALUES ('user04', '123456', 'staff');
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE username = 'user05')
    INSERT INTO dbo.users (username, password, role) VALUES ('user05', '123456', 'staff');
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE username = 'user06')
    INSERT INTO dbo.users (username, password, role) VALUES ('user06', '123456', 'staff');
GO

IF NOT EXISTS (SELECT 1 FROM dbo.products WHERE name = N'SP-Test')
BEGIN
    INSERT INTO dbo.products (name, description, price, cost, quantity)
    VALUES (N'SP-Test', N'Sản phẩm mẫu để kiểm thử API', 1500000, 1200000, 20);
END
GO

IF NOT EXISTS (SELECT 1 FROM dbo.orders)
    AND NOT EXISTS (SELECT 1 FROM dbo.order_items)
    AND NOT EXISTS (SELECT 1 FROM dbo.orders_reports)
    AND NOT EXISTS (SELECT 1 FROM dbo.product_reports)
BEGIN
    DECLARE @sampleProductId INT;
    DECLARE @pendingOrderId INT;
    DECLARE @completedOrderId INT;
    DECLARE @orderReportId INT;

    SELECT TOP (1) @sampleProductId = id
    FROM dbo.products
    WHERE name = N'SP-Test'
    ORDER BY id;

    IF @sampleProductId IS NOT NULL
    BEGIN
        UPDATE dbo.products SET quantity = 15 WHERE id = @sampleProductId;

        INSERT INTO dbo.orders (customer_name, customer_email, total_amount, status)
        VALUES ('Nguyen Van A', 'nguyenvana@example.com', 3000000, 'pending');
        SET @pendingOrderId = CONVERT(INT, SCOPE_IDENTITY());

        INSERT INTO dbo.orders (customer_name, customer_email, total_amount, status)
        VALUES ('Tran Thi B', 'tranthib@example.com', 4500000, 'completed');
        SET @completedOrderId = CONVERT(INT, SCOPE_IDENTITY());

        INSERT INTO dbo.order_items
            (order_id, product_id, product_name, quantity, unit_price, unit_cost, total_price)
        VALUES
            (@pendingOrderId, @sampleProductId, 'SP-Test', 2, 1500000, 1200000, 3000000),
            (@completedOrderId, @sampleProductId, 'SP-Test', 3, 1500000, 1200000, 4500000);

        INSERT INTO dbo.orders_reports (order_id, total_revenue, total_cost, total_profit)
        VALUES (@completedOrderId, 4500000, 3600000, 900000);
        SET @orderReportId = CONVERT(INT, SCOPE_IDENTITY());

        INSERT INTO dbo.product_reports
            (order_report_id, product_id, total_sold, current_stock, revenue, cost, profit)
        VALUES (@orderReportId, @sampleProductId, 3, 15, 4500000, 3600000, 900000);
    END
END
GO

DECLARE @SeedProducts TABLE (
    name NVARCHAR(255),
    description NVARCHAR(500),
    price DECIMAL(18, 2),
    cost DECIMAL(18, 2),
    quantity INT
);

INSERT INTO @SeedProducts (name, description, price, cost, quantity)
VALUES
    (N'Demo Laptop', N'Laptop for order workflow tests', 25000000, 20000000, 47),
    (N'Demo Keyboard', N'Keyboard for order workflow tests', 2000000, 1400000, 47),
    (N'Demo Mouse', N'Mouse for order workflow tests', 850000, 550000, 47),
    (N'Demo Monitor', N'Monitor for order workflow tests', 6500000, 5000000, 48),
    (N'Demo Headphones', N'Headphones for order workflow tests', 7900000, 6200000, 49),
    (N'Demo Speaker', N'Speaker for order workflow tests', 2400000, 1800000, 48),
    (N'Demo SSD', N'SSD for order workflow tests', 2100000, 1500000, 49),
    (N'Demo RAM', N'RAM for order workflow tests', 1200000, 800000, 48),
    (N'Demo Webcam', N'Webcam for order workflow tests', 1600000, 1100000, 49);

INSERT INTO dbo.products (name, description, price, cost, quantity)
SELECT s.name, s.description, s.price, s.cost, s.quantity
FROM @SeedProducts s
WHERE NOT EXISTS (SELECT 1 FROM dbo.products p WHERE p.name = s.name);

DECLARE @SeedOrders TABLE (
    customer_name VARCHAR(255),
    customer_email VARCHAR(255),
    status VARCHAR(50)
);

INSERT INTO @SeedOrders (customer_name, customer_email, status)
VALUES
    ('Customer 03', 'customer03@example.com', 'completed'),
    ('Customer 04', 'customer04@example.com', 'completed'),
    ('Customer 05', 'customer05@example.com', 'pending'),
    ('Customer 06', 'customer06@example.com', 'completed'),
    ('Customer 07', 'customer07@example.com', 'cancelled'),
    ('Customer 08', 'customer08@example.com', 'pending'),
    ('Customer 09', 'customer09@example.com', 'completed'),
    ('Customer 10', 'customer10@example.com', 'completed');

INSERT INTO dbo.orders (customer_name, customer_email, total_amount, status)
SELECT s.customer_name, s.customer_email, 0, s.status
FROM @SeedOrders s
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.orders o WHERE o.customer_email = s.customer_email
);

DECLARE @SeedItems TABLE (
    customer_email VARCHAR(255),
    product_name NVARCHAR(255),
    quantity INT
);

INSERT INTO @SeedItems (customer_email, product_name, quantity)
VALUES
    ('customer03@example.com', N'Demo Laptop', 1),
    ('customer03@example.com', N'Demo Keyboard', 2),
    ('customer04@example.com', N'Demo Laptop', 1),
    ('customer04@example.com', N'Demo Mouse', 2),
    ('customer05@example.com', N'Demo Monitor', 1),
    ('customer05@example.com', N'Demo Headphones', 1),
    ('customer06@example.com', N'Demo Speaker', 2),
    ('customer06@example.com', N'Demo SSD', 1),
    ('customer08@example.com', N'Demo Keyboard', 1),
    ('customer08@example.com', N'Demo Mouse', 1),
    ('customer09@example.com', N'Demo Webcam', 1),
    ('customer09@example.com', N'Demo RAM', 2),
    ('customer10@example.com', N'Demo Monitor', 1),
    ('customer10@example.com', N'Demo Laptop', 1);

INSERT INTO dbo.order_items
    (order_id, product_id, product_name, quantity, unit_price, unit_cost, total_price)
SELECT o.id, p.id, p.name, s.quantity, p.price, p.cost, p.price * s.quantity
FROM @SeedItems s
JOIN dbo.orders o ON o.customer_email = s.customer_email
JOIN dbo.products p ON p.name = s.product_name
WHERE NOT EXISTS (
    SELECT 1
    FROM dbo.order_items i
    WHERE i.order_id = o.id AND i.product_id = p.id
);

UPDATE o
SET total_amount = totals.total_amount
FROM dbo.orders o
JOIN @SeedOrders s ON s.customer_email = o.customer_email
CROSS APPLY (
    SELECT COALESCE(SUM(i.total_price), 0) AS total_amount
    FROM dbo.order_items i
    WHERE i.order_id = o.id
) totals;

INSERT INTO dbo.orders_reports (order_id, total_revenue, total_cost, total_profit)
SELECT o.id,
       SUM(i.total_price),
       SUM(i.unit_cost * i.quantity),
       SUM(i.total_price) - SUM(i.unit_cost * i.quantity)
FROM @SeedOrders s
JOIN dbo.orders o ON o.customer_email = s.customer_email AND o.status = 'completed'
JOIN dbo.order_items i ON i.order_id = o.id
WHERE NOT EXISTS (SELECT 1 FROM dbo.orders_reports r WHERE r.order_id = o.id)
GROUP BY o.id;

INSERT INTO dbo.product_reports
    (order_report_id, product_id, total_sold, current_stock, revenue, cost, profit)
SELECT r.id,
       i.product_id,
       SUM(i.quantity),
       p.quantity,
       SUM(i.total_price),
       SUM(i.unit_cost * i.quantity),
       SUM(i.total_price) - SUM(i.unit_cost * i.quantity)
FROM @SeedOrders s
JOIN dbo.orders o ON o.customer_email = s.customer_email AND o.status = 'completed'
JOIN dbo.orders_reports r ON r.order_id = o.id
JOIN dbo.order_items i ON i.order_id = o.id
JOIN dbo.products p ON p.id = i.product_id
WHERE NOT EXISTS (
    SELECT 1
    FROM dbo.product_reports pr
    WHERE pr.order_report_id = r.id AND pr.product_id = i.product_id
)
GROUP BY r.id, i.product_id, p.quantity;
GO

CREATE OR ALTER TRIGGER dbo.trg_UpdateOrderTimestamp
ON dbo.orders
AFTER UPDATE
AS
BEGIN
    SET NOCOUNT ON;
    UPDATE o
    SET updated_at = GETDATE()
    FROM dbo.orders o
    INNER JOIN inserted i ON o.id = i.id;
END
GO

CREATE OR ALTER VIEW dbo.vw_product_summary
AS
SELECT
    product_id,
    SUM(total_sold) AS total_quantity_sold,
    SUM(revenue) AS total_revenue,
    SUM(cost) AS total_cost,
    SUM(profit) AS total_profit
FROM dbo.product_reports
GROUP BY product_id;
GO

CREATE OR ALTER VIEW dbo.vw_order_summary
AS
SELECT
    r.order_id,
    r.total_revenue,
    r.total_cost,
    r.total_profit,
    COUNT(p.id) AS total_products,
    r.created_at
FROM dbo.orders_reports r
LEFT JOIN dbo.product_reports p ON p.order_report_id = r.id
GROUP BY r.order_id, r.total_revenue, r.total_cost, r.total_profit, r.created_at;
GO
