IF DB_ID(N'soa_reporting') IS NULL
    CREATE DATABASE soa_reporting;
GO

USE soa_reporting;
GO

IF OBJECT_ID(N'dbo.orders_reports', N'U') IS NULL
BEGIN
    CREATE TABLE orders_reports (
        id INT PRIMARY KEY IDENTITY(1,1),
        order_id INT NOT NULL,
        total_revenue DECIMAL(10, 2) NOT NULL DEFAULT 0,
        total_cost DECIMAL(10, 2) NOT NULL DEFAULT 0,
        total_profit DECIMAL(10, 2) NOT NULL DEFAULT 0,
        created_at DATETIME DEFAULT GETDATE()
    );
END
GO

IF OBJECT_ID(N'dbo.product_reports', N'U') IS NULL
BEGIN
    CREATE TABLE product_reports (
        id INT PRIMARY KEY IDENTITY(1,1),
        order_report_id INT NOT NULL,
        product_id INT NOT NULL,
        total_sold INT NOT NULL,
        current_stock INT NOT NULL DEFAULT 0,
        revenue DECIMAL(10, 2) NOT NULL,
        cost DECIMAL(10, 2) NOT NULL,
        profit DECIMAL(10, 2) NOT NULL,
        FOREIGN KEY (order_report_id) REFERENCES orders_reports(id) ON DELETE CASCADE
    );
END
ELSE IF COL_LENGTH(N'dbo.product_reports', N'current_stock') IS NULL
BEGIN
    ALTER TABLE dbo.product_reports
        ADD current_stock INT NOT NULL CONSTRAINT DF_product_reports_current_stock DEFAULT 0;
END
GO

IF NOT EXISTS (SELECT 1 FROM orders_reports)
BEGIN
    INSERT INTO orders_reports (order_id, total_revenue, total_cost, total_profit) VALUES
    (1, 1500000, 1200000, 300000),
    (2, 3000000, 2400000, 600000);
END
GO

IF NOT EXISTS (SELECT 1 FROM product_reports)
BEGIN
    INSERT INTO product_reports (order_report_id, product_id, total_sold, current_stock, revenue, cost, profit)
    SELECT id, 1, 1, 9, 1500000, 1200000, 300000
    FROM orders_reports WHERE order_id = 1;

    INSERT INTO product_reports (order_report_id, product_id, total_sold, current_stock, revenue, cost, profit)
    SELECT id, 2, 2, 23, 3000000, 2400000, 600000
    FROM orders_reports WHERE order_id = 2;
END
GO

-- View tổng hợp báo cáo sản phẩm
CREATE OR ALTER VIEW vw_product_summary AS
SELECT 
    pr.product_id,
    SUM(pr.total_sold) AS total_quantity_sold,
    SUM(pr.revenue) AS total_revenue,
    SUM(pr.cost) AS total_cost,
    SUM(pr.profit) AS total_profit
FROM product_reports pr
GROUP BY pr.product_id;
GO

-- View tổng hợp báo cáo đơn hàng
CREATE OR ALTER VIEW vw_order_summary AS
SELECT 
    or2.order_id,
    or2.total_revenue,
    or2.total_cost,
    or2.total_profit,
    COUNT(pr.id) AS total_products,
    or2.created_at
FROM orders_reports or2
LEFT JOIN product_reports pr ON or2.id = pr.order_report_id
GROUP BY or2.order_id, or2.total_revenue, or2.total_cost, or2.total_profit, or2.created_at;
GO
