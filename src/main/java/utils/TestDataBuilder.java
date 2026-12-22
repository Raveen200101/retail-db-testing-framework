package utils;

import database.DatabaseUtils;
import model.Address;
import model.Customer;
import model.Order;
import model.OrderItem;
import model.Product;
import repository.Repositories;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Creates unique, clearly tagged test data through the repositories and remembers every row it
 * inserted, so that {@link #cleanup()} can delete exactly those rows and nothing else.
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

    private final Repositories repos;

    // Ids created by the current test, in creation order
    private final List<Long> customerIds = new ArrayList<>();
    private final List<Long> addressIds = new ArrayList<>();
    private final List<Long> productIds = new ArrayList<>();
    private final List<Long> orderIds = new ArrayList<>();
    private final List<Long> orderItemIds = new ArrayList<>();

    public TestDataBuilder(Repositories repos) {
        this.repos = repos;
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
    // Ready-made unsaved records (for tests that save them themselves)
    // ------------------------------------------------------------------

    /** A valid, tagged customer that is NOT saved yet. Call {@link #save(Customer)} to insert it. */
    public static Customer newCustomer() {
        return Customer.of(TAG, "Customer", uniqueEmail(), "0770000000");
    }

    /** A valid, tagged product that is NOT saved yet. */
    public static Product newProduct(BigDecimal price, Integer stockQuantity) {
        return Product.of(uniqueProductName("Product"), "QA Category", price, stockQuantity);
    }

    // ------------------------------------------------------------------
    // Save + track: insert through the repository, remember the id, return what MySQL stored
    // ------------------------------------------------------------------

    public Customer save(Customer customer) {
        Customer saved = repos.customers().save(customer);
        customerIds.add(saved.customerId());
        return saved;
    }

    public Address save(Address address) {
        Address saved = repos.addresses().save(address);
        addressIds.add(saved.addressId());
        return saved;
    }

    public Product save(Product product) {
        Product saved = repos.products().save(product);
        productIds.add(saved.productId());
        return saved;
    }

    public Order save(Order order) {
        Order saved = repos.orders().save(order);
        orderIds.add(saved.orderId());
        return saved;
    }

    public OrderItem save(OrderItem item) {
        OrderItem saved = repos.orderItems().save(item);
        orderItemIds.add(saved.orderItemId());
        return saved;
    }

    // ------------------------------------------------------------------
    // Convenience creators with sensible defaults
    // ------------------------------------------------------------------

    /** Saves a valid, tagged customer. */
    public Customer createCustomer() {
        return save(newCustomer());
    }

    /** Saves an address in Colombo for the given (tagged) customer. */
    public Address createAddress(long customerId) {
        return save(Address.of(customerId, "1 QA Street", "Colombo", "00100", "Sri Lanka"));
    }

    /** Saves a valid, tagged product. */
    public Product createProduct(BigDecimal price, int stockQuantity) {
        return save(newProduct(price, stockQuantity));
    }

    /** Saves an order. Use a customer created by this builder, so the order is tagged through it. */
    public Order createOrder(long customerId, String status, BigDecimal totalAmount) {
        return save(Order.of(customerId, status, totalAmount));
    }

    public OrderItem createOrderItem(long orderId, long productId, int quantity, BigDecimal unitPrice) {
        return save(OrderItem.of(orderId, productId, quantity, unitPrice));
    }

    // ------------------------------------------------------------------
    // Tracking for rows a test inserts some other way
    // ------------------------------------------------------------------

    public void trackCustomer(long id) {
        customerIds.add(id);
    }

    public void trackProduct(long id) {
        productIds.add(id);
    }

    public void trackOrder(long id) {
        orderIds.add(id);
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
     * <p>Child rows a test inserted into a tracked order, customer or product without tracking them
     * are removed too.
     *
     * @return number of rows deleted
     */
    public int cleanup() {
        int deleted = 0;

        // 1. order items
        for (Long id : orderItemIds) {
            deleted += repos.orderItems().deleteById(id);
        }
        for (Long id : orderIds) {
            deleted += repos.orderItems().deleteByOrderId(id);
        }
        for (Long id : customerIds) {
            deleted += repos.orderItems().deleteByCustomerId(id);
        }
        for (Long id : productIds) {
            deleted += repos.orderItems().deleteByProductId(id);
        }

        // 2. orders and addresses
        for (Long id : orderIds) {
            deleted += repos.orders().deleteById(id);
        }
        for (Long id : addressIds) {
            deleted += repos.addresses().deleteById(id);
        }
        for (Long id : customerIds) {
            deleted += repos.orders().deleteByCustomerId(id);
            deleted += repos.addresses().deleteByCustomerId(id);
        }

        // 3. parents
        for (Long id : customerIds) {
            deleted += repos.customers().deleteById(id);
        }
        for (Long id : productIds) {
            deleted += repos.products().deleteById(id);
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

    // ------------------------------------------------------------------
    // Suite-level safety sweep (matches tag patterns across tables, so it stays as SQL here)
    // ------------------------------------------------------------------

    /**
     * Deletes ALL tagged rows from any run, children first. Catches leftovers from a run that crashed
     * before its cleanup. Matches only the tag patterns, so seed data is never deleted.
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
