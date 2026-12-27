IF DB_ID(N'soa_auth') IS NULL
    CREATE DATABASE soa_auth;
GO

USE soa_auth;
GO

IF OBJECT_ID(N'dbo.users', N'U') IS NULL
BEGIN
    CREATE TABLE users (
        id INT IDENTITY(1,1) PRIMARY KEY,
        username VARCHAR(255) NOT NULL UNIQUE,
        password VARCHAR(255) NOT NULL,
        token VARCHAR(512) NULL,
        created_at DATETIME DEFAULT GETDATE()
    );
END
ELSE
BEGIN
    IF COL_LENGTH(N'dbo.users', N'username') < 255
    BEGIN
        DECLARE @usernameConstraint SYSNAME;
        SELECT @usernameConstraint = name
        FROM sys.key_constraints
        WHERE parent_object_id = OBJECT_ID(N'dbo.users') AND type = N'UQ';
        IF @usernameConstraint IS NOT NULL
            EXEC(N'ALTER TABLE dbo.users DROP CONSTRAINT ' + QUOTENAME(@usernameConstraint));
        ALTER TABLE dbo.users ALTER COLUMN username VARCHAR(255) NOT NULL;
        ALTER TABLE dbo.users ADD CONSTRAINT UQ_users_username UNIQUE (username);
    END
    IF COL_LENGTH(N'dbo.users', N'token') IS NULL
        ALTER TABLE dbo.users ADD token VARCHAR(512) NULL;
END
GO

IF NOT EXISTS (SELECT 1 FROM users WHERE username = 'admin')
    INSERT INTO users (username, password) VALUES ('admin', '123456');
IF NOT EXISTS (SELECT 1 FROM users WHERE username = 'manager')
    INSERT INTO users (username, password) VALUES ('manager', '123456');
IF NOT EXISTS (SELECT 1 FROM users WHERE username = 'nhanvien_kho')
    INSERT INTO users (username, password) VALUES ('nhanvien_kho', '123456');
IF NOT EXISTS (SELECT 1 FROM users WHERE username = 'nhanvien_banhang')
    INSERT INTO users (username, password) VALUES ('nhanvien_banhang', '123456');
GO