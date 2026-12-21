-- =====================================================================
-- retail_qa_schema.sql
-- schema and seed data for retail_qa, as created and validated
-- manually in MySQL Workbench (received 21 Dec 2026). Kept here as the
-- reference the automated metadata tests compare against, and for the
-- GitHub Actions phase later.
--
-- The automated tests NEVER run this file and never change the database
-- structure. Run it yourself only on an empty server: it does not drop
-- anything, so on an existing retail_qa the CREATE TABLE lines will fail.
-- =====================================================================

CREATE DATABASE IF NOT EXISTS retail_qa
CHARACTER SET utf8mb4
COLLATE utf8mb4_unicode_ci;

USE retail_qa;

CREATE TABLE customers (
    customer_id INT AUTO_INCREMENT PRIMARY KEY,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    email VARCHAR(150) NOT NULL UNIQUE,
    phone VARCHAR(20),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE addresses (
    address_id INT AUTO_INCREMENT PRIMARY KEY,
    customer_id INT NOT NULL,
    street VARCHAR(200) NOT NULL,
    city VARCHAR(100) NOT NULL,
    postal_code VARCHAR(20),
    country VARCHAR(100) NOT NULL,
    FOREIGN KEY (customer_id)
        REFERENCES customers(customer_id)
        ON DELETE RESTRICT
        ON UPDATE CASCADE
);

CREATE TABLE products (
    product_id INT AUTO_INCREMENT PRIMARY KEY,
    product_name VARCHAR(150) NOT NULL,
    category VARCHAR(100) NOT NULL,
    price DECIMAL(10,2) NOT NULL,
    stock_quantity INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_product_price
        CHECK (price >= 0),
    CONSTRAINT chk_stock_quantity
        CHECK (stock_quantity >= 0)
);

CREATE TABLE orders (
    order_id INT AUTO_INCREMENT PRIMARY KEY,
    customer_id INT NOT NULL,
    order_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    total_amount DECIMAL(10,2) NOT NULL,
    CONSTRAINT chk_order_status
        CHECK (
            status IN (
                'PENDING',
                'PROCESSING',
                'SHIPPED',
                'DELIVERED',
                'CANCELLED'
            )
        ),
    CONSTRAINT chk_order_total
        CHECK (total_amount >= 0),
    FOREIGN KEY (customer_id)
        REFERENCES customers(customer_id)
        ON DELETE RESTRICT
        ON UPDATE CASCADE
);

CREATE TABLE order_items (
    order_item_id INT AUTO_INCREMENT PRIMARY KEY,
    order_id INT NOT NULL,
    product_id INT NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(10,2) NOT NULL,
    CONSTRAINT chk_item_quantity
        CHECK (quantity > 0),
    CONSTRAINT chk_item_price
        CHECK (unit_price >= 0),
    FOREIGN KEY (order_id)
        REFERENCES orders(order_id)
        ON DELETE RESTRICT
        ON UPDATE CASCADE,
    FOREIGN KEY (product_id)
        REFERENCES products(product_id)
        ON DELETE RESTRICT
        ON UPDATE CASCADE
);

INSERT INTO customers
(first_name, last_name, email, phone)
VALUES
('John', 'Smith', 'john@example.com', '0771234567'),
('David', 'Perera', 'david@example.com', '0712345678'),
('Sarah', 'Fernando', 'sarah@example.com', '0759876543'),
('Michael', 'Silva', 'michael@example.com', '0761234567');

INSERT INTO addresses
(customer_id, street, city, postal_code, country)
VALUES
(1, '25 Main Street', 'Colombo', '00100', 'Sri Lanka'),
(1, '18 Lake Road', 'Kandy', '20000', 'Sri Lanka'),
(2, '45 Temple Road', 'Galle', '80000', 'Sri Lanka'),
(3, '12 Park Avenue', 'Negombo', '11500', 'Sri Lanka'),
(4, '77 Station Road', 'Jaffna', '40000', 'Sri Lanka');

INSERT INTO products
(product_name, category, price, stock_quantity)
VALUES
('Laptop', 'Electronics', 250000.00, 10),
('Mechanical Keyboard', 'Accessories', 12500.00, 25),
('Wireless Mouse', 'Accessories', 4500.00, 40),
('Monitor', 'Electronics', 75000.00, 15),
('Headphones', 'Audio', 18000.00, 30);

INSERT INTO orders
(customer_id, status, total_amount)
VALUES
(1, 'DELIVERED', 262500.00),
(2, 'PENDING', 4500.00),
(3, 'PROCESSING', 93000.00),
(4, 'SHIPPED', 18000.00);

INSERT INTO order_items
(order_id, product_id, quantity, unit_price)
VALUES
(1, 1, 1, 250000.00),
(1, 2, 1, 12500.00),
(2, 3, 1, 4500.00),
(3, 4, 1, 75000.00),
(3, 5, 1, 18000.00),
(4, 5, 1, 18000.00);
