package utils;

import database.DatabaseUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Creates unique, clearly tagged test data and remembers every row it inserted, so that
 * {@link #cleanup()} can delete exactly those rows and nothing else.
 *
 * <p><b>Tagging rules</b> (how automated rows are recognised):
 * <ul>
 *   <li>customers: email {@code qa_auto_<runId>_<n>@retailqa.test}, first name {@code QA_AUTO}</li>
 *   <li>products: product name starting with {@code QA_AUTO_}</li>
 *   <li>addresses and orders: always belong to a tagged customer</li>
 *   <li>order items: always belong to an order of a tagged customer, or point to a tagged product</li>
 * </ul>
 * The {@code runId} is a timestamp taken once per test run, so two runs can never create the same
 * email, and data left by a crashed run cannot cause duplicate-key failures later.
 *
 * <p>Your seed data (John, David, Sarah, Michael, the 5 products, 4 orders) is never touched.
 */
public class TestDataBuilder {

    public static final String TAG = "QA_AUTO";
    public static final String EMAIL_DOMAIN = "@retailqa.test";

    /** SQL LIKE patterns matching tagged rows. "\\_" escapes "_", which LIKE would treat as a wildcard. */
    public static final String TAGGED_EMAIL_LIKE = "qa\\_auto\\_%" + EMAIL_DOMAIN;
    public static final String TAGGED_PRODUCT_LIKE = "QA\\_AUTO\\_%";

    /** One id per JVM run, e.g. 20261221143005. */
    public static final String RUN_ID = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private final DatabaseUtils db;

    // Rows created by the current test, in creation order
    private final List<Long> customerIds = new ArrayList<>();
    private final List<Long> addressIds = new ArrayList<>();
    private final List<Long> productIds = new ArrayList<>();
    private final List<Long> orderIds = new ArrayList<>();
    private final List<Long> orderItemIds = new ArrayList<>();

    public TestDataBuilder(DatabaseUtils db) {
        this.db = db;
    }

    // ------------------------------------------------------------------
    // Unique values
    // ------------------------------------------------------------------

    /** Next number in this run: 1, 2, 3, ... */
    public static int nextSequence() {
        return SEQUENCE.incrementAndGet();
    }

    /** A unique, tagged email such as qa_auto_20261221143005_7@retailqa.test */
    public static String uniqueEmail() {
        return "qa_auto_" + RUN_ID + "_" + nextSequence() + EMAIL_DOMAIN;
    }

    /** A unique, tagged product name such as QA_AUTO_Keyboard_20261221143005_8 */
    public static String uniqueProductName(String baseName) {
        return TAG + "_" + baseName + "_" + RUN_ID + "_" + nextSequence();
    }

    // ------------------------------------------------------------------
    // Creators: insert a row, remember its id, return the id
    // ------------------------------------------------------------------

    /** Inserts a tagged customer with default values. */
    public long createCustomer() {
        return createCustomer(TAG, "Customer", uniqueEmail(), "0770000000");
    }

    /**
     * Inserts a customer with the given values. Use a tagged email (see {@link #uniqueEmail()}) so the
     * safety sweep can find the row even if a test crashes before cleanup.
     */
    public long createCustomer(String firstName, String lastName, String email, String phone) {
        long id = db.executeInsertAndReturnId(
                "INSERT INTO customers (first_name, last_name, email, phone) VALUES (?, ?, ?, ?)",
                firstName, lastName, email, phone);
        customerIds.add(id);
        return id;
    }

    /** Inserts an address for the given (tagged) customer. */
    public long createAddress(long customerId) {
        return createAddress(customerId, "1 QA Street", "Colombo", "00100", "Sri Lanka");
    }

    public long createAddress(long customerId, String street, String city, String postalCode, String country) {
        long id = db.executeInsertAndReturnId(
                "INSERT INTO addresses (customer_id, street, city, postal_code, country) VALUES (?, ?, ?, ?, ?)",
                customerId, street, city, postalCode, country);
        addressIds.add(id);
        return id;
    }

    /** Inserts a tagged product. */
    public long createProduct(BigDecimal price, int stockQuantity) {
        return createProduct(uniqueProductName("Product"), "QA Category", price, stockQuantity);
    }

    public long createProduct(String productName, String category, BigDecimal price, int stockQuantity) {
        long id = db.executeInsertAndReturnId(
                "INSERT INTO products (product_name, category, price, stock_quantity) VALUES (?, ?, ?, ?)",
                productName, category, price, stockQuantity);
        productIds.add(id);
        return id;
    }

    /** Inserts an order. Use a customer created by this builder, so the order is tagged through it. */
    public long createOrder(long customerId, String status, BigDecimal totalAmount) {
        long id = db.executeInsertAndReturnId(
                "INSERT INTO orders (customer_id, status, total_amount) VALUES (?, ?, ?)",
                customerId, status, totalAmount);
        orderIds.add(id);
        return id;
    }

    public long createOrderItem(long orderId, long productId, int quantity, BigDecimal unitPrice) {
        long id = db.executeInsertAndReturnId(
                "INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (?, ?, ?, ?)",
                orderId, productId, quantity, unitPrice);
        orderItemIds.add(id);
        return id;
    }

    // ------------------------------------------------------------------
    // Tracking for rows a test inserts itself (e.g. through DatabaseUtils directly)
    // ------------------------------------------------------------------

    public void trackCustomer(long id) {
        customerIds.add(id);
    }

    public void trackAddress(long id) {
        addressIds.add(id);
    }

    public void trackProduct(long id) {
        productIds.add(id);
    }

    public void trackOrder(long id) {
        orderIds.add(id);
    }

    public void trackOrderItem(long id) {
        orderItemIds.add(id);
    }

    /** Ids created so far by the current test (read-only view), mostly for debugging. */
    public List<Long> getTrackedCustomerIds() {
        return Collections.unmodifiableList(customerIds);
    }

    public int trackedRowCount() {
        return customerIds.size() + addressIds.size() + productIds.size() + orderIds.size() + orderItemIds.size();
    }

    // ------------------------------------------------------------------
    // Cleanup
    // ------------------------------------------------------------------

    /**
     * Deletes every row this builder created, children before parents, because the foreign keys
     * are ON DELETE RESTRICT (a parent row cannot be deleted while child rows point to it):
     * order_items, then orders and addresses, then customers and products.
     *
     * <p>Rows that a test inserted directly into a tracked order, customer or product (without
     * tracking them) are removed too, because they are children of tracked rows.
     *
     * @return number of rows deleted
     */
    public int cleanup() {
        int deleted = 0;

        // 1. order items: tracked items, items in tracked orders, items of tracked customers' orders,
        //    items pointing at tracked products
        for (Long id : orderItemIds) {
            deleted += db.executeUpdate("DELETE FROM order_items WHERE order_item_id = ?", id);
        }
        for (Long id : orderIds) {
            deleted += db.executeUpdate("DELETE FROM order_items WHERE order_id = ?", id);
        }
        for (Long id : customerIds) {
            deleted += db.executeUpdate("DELETE oi FROM order_items oi JOIN orders o ON o.order_id = oi.order_id "
                    + "WHERE o.customer_id = ?", id);
        }
        for (Long id : productIds) {
            deleted += db.executeUpdate("DELETE FROM order_items WHERE product_id = ?", id);
        }

        // 2. orders and addresses
        for (Long id : orderIds) {
            deleted += db.executeUpdate("DELETE FROM orders WHERE order_id = ?", id);
        }
        for (Long id : addressIds) {
            deleted += db.executeUpdate("DELETE FROM addresses WHERE address_id = ?", id);
        }
        for (Long id : customerIds) {
            deleted += db.executeUpdate("DELETE FROM orders WHERE customer_id = ?", id);
            deleted += db.executeUpdate("DELETE FROM addresses WHERE customer_id = ?", id);
        }

        // 3. parents
        for (Long id : customerIds) {
            deleted += db.executeUpdate("DELETE FROM customers WHERE customer_id = ?", id);
        }
        for (Long id : productIds) {
            deleted += db.executeUpdate("DELETE FROM products WHERE product_id = ?", id);
        }

        clearTracking();
        return deleted;
    }

    /** Forgets tracked ids without deleting (used after a rollback already removed the rows). */
    public void clearTracking() {
        customerIds.clear();
        addressIds.clear();
        productIds.clear();
        orderIds.clear();
        orderItemIds.clear();
    }

    /**
     * Safety sweep: deletes ALL tagged rows from any run, children first. Catches leftovers from a run
     * that crashed before its cleanup. Matches only the tag patterns, so seed data is never deleted.
     *
     * @return number of rows deleted
     */
    public static int sweepTaggedData(DatabaseUtils db) {
        int deleted = 0;
        deleted += db.executeUpdate("DELETE oi FROM order_items oi "
                + "JOIN orders o ON o.order_id = oi.order_id "
                + "JOIN customers c ON c.customer_id = o.customer_id "
                + "WHERE c.email LIKE ?", TAGGED_EMAIL_LIKE);
        deleted += db.executeUpdate("DELETE oi FROM order_items oi "
                + "JOIN products p ON p.product_id = oi.product_id "
                + "WHERE p.product_name LIKE ?", TAGGED_PRODUCT_LIKE);
        deleted += db.executeUpdate("DELETE o FROM orders o "
                + "JOIN customers c ON c.customer_id = o.customer_id "
                + "WHERE c.email LIKE ?", TAGGED_EMAIL_LIKE);
        deleted += db.executeUpdate("DELETE a FROM addresses a "
                + "JOIN customers c ON c.customer_id = a.customer_id "
                + "WHERE c.email LIKE ?", TAGGED_EMAIL_LIKE);
        deleted += db.executeUpdate("DELETE FROM customers WHERE email LIKE ?", TAGGED_EMAIL_LIKE);
        deleted += db.executeUpdate("DELETE FROM products WHERE product_name LIKE ?", TAGGED_PRODUCT_LIKE);
        return deleted;
    }

    /** Counts tagged rows still in the database (should be 0 after a run). */
    public static long countTaggedRows(DatabaseUtils db) {
        long customers = db.countRows("customers", "email LIKE ?", TAGGED_EMAIL_LIKE);
        long products = db.countRows("products", "product_name LIKE ?", TAGGED_PRODUCT_LIKE);
        return customers + products;
    }
}
