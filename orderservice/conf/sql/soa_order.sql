IF DB_ID(N'soa_order') IS NULL
    CREATE DATABASE soa_order;
GO

USE soa_order;
GO

IF OBJECT_ID(N'dbo.orders', N'U') IS NULL
BEGIN
    CREATE TABLE orders (
        id INT PRIMARY KEY IDENTITY(1,1),
        customer_name VARCHAR(255) NOT NULL,
        customer_email VARCHAR(255) NOT NULL,
        total_amount DECIMAL(10, 2) NOT NULL DEFAULT 0,
        status VARCHAR(50) NOT NULL DEFAULT 'pending',
        created_at DATETIME DEFAULT GETDATE(),
        updated_at DATETIME DEFAULT GETDATE()
    );
END
GO

IF OBJECT_ID(N'dbo.order_items', N'U') IS NULL
BEGIN
    CREATE TABLE order_items (
        id INT PRIMARY KEY IDENTITY(1,1),
        order_id INT NOT NULL,
        product_id INT NOT NULL,
        product_name VARCHAR(255) NOT NULL,
        quantity INT NOT NULL,
        unit_price DECIMAL(10, 2) NOT NULL,
        unit_cost DECIMAL(10, 2) NOT NULL CONSTRAINT DF_order_items_unit_cost DEFAULT 0,
        total_price DECIMAL(10, 2) NOT NULL,
        FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE
    );
END
ELSE IF COL_LENGTH(N'dbo.order_items', N'unit_cost') IS NULL
BEGIN
    -- Historical purchase costs cannot be inferred; update existing rows if they are used in reports.
    ALTER TABLE dbo.order_items
        ADD unit_cost DECIMAL(10, 2) NOT NULL CONSTRAINT DF_order_items_unit_cost DEFAULT 0;
END
GO

IF NOT EXISTS (SELECT 1 FROM orders)
BEGIN
    INSERT INTO orders (customer_name, customer_email, total_amount, status) VALUES
    ('Nguyen Van A', 'a@gmail.com', 1500000, 'pending'),
    ('Tran Thi B', 'b@gmail.com', 3000000, 'completed'),
    ('Le Van C', 'c@gmail.com', 750000, 'cancelled');
END
GO

IF NOT EXISTS (SELECT 1 FROM order_items)
BEGIN
    INSERT INTO order_items (order_id, product_id, product_name, quantity, unit_price, unit_cost, total_price) VALUES
    (1, 1, 'iPhone 15 Pro', 1, 1500000, 1200000, 1500000),
    (2, 2, 'Samsung Galaxy S24', 2, 1500000, 1200000, 3000000),
    (3, 3, 'Xiaomi 14', 1, 750000, 600000, 750000);
END
GO

CREATE OR ALTER TRIGGER trg_UpdateOrderTimestamp
ON orders
AFTER UPDATE
AS
BEGIN
    UPDATE o
    SET updated_at = GETDATE()
    FROM orders o
    INNER JOIN inserted i ON o.id = i.id;
END
GO
