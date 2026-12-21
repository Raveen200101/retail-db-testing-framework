package tests;

import base.BaseTest;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import utils.TestDataBuilder;

import java.math.BigDecimal;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/**
 * Proves the base layer works before real test classes depend on it:
 * tagged data is created correctly, transactions roll back, cleanup removes exactly the rows a
 * test created, and the seed data is left untouched.
 *
 * <p>BASE-04 and BASE-05 check the result of the cleanup that ran AFTER earlier tests, so this
 * class uses priorities to run in order. Real test classes will not depend on each other like this.
 */
public class BaseLayerTest extends BaseTest {

    private static final String[] TABLES = {"customers", "addresses", "products", "orders", "order_items"};

    /** Row counts before this class ran: they must be identical at the end. */
    private final long[] countsBefore = new long[TABLES.length];

    /** Ids created by BASE-02, checked by BASE-04 after cleanup has run. */
    private long chainCustomerId;
    private long chainAddressId;
    private long chainProductId;
    private long chainOrderId;
    private long chainItemId;

    @BeforeClass(alwaysRun = true) // runs after BaseTest.openClassConnection (parent first)
    public void recordCountsBefore() {
        for (int i = 0; i < TABLES.length; i++) {
            countsBefore[i] = db.countRows(TABLES[i]);
        }
    }

    @Test(priority = 1, description = "BASE-01: TestDataBuilder creates a unique, tagged customer")
    public void builderShouldCreateTaggedCustomer() {
        long id = testData.createCustomer();

        Map<String, Object> row = db.querySingleRow(
                "SELECT first_name, email FROM customers WHERE customer_id = ?", id);
        assertNotNull(row, "Customer " + id + " should exist after insert");
        assertEquals(row.get("first_name"), TestDataBuilder.TAG, "First name should carry the QA_AUTO tag");
        String email = (String) row.get("email");
        assertTrue(email.startsWith("qa_auto_" + TestDataBuilder.RUN_ID + "_"),
                "Email should contain this run's id: " + email);
        assertTrue(email.endsWith(TestDataBuilder.EMAIL_DOMAIN), "Email should use the test domain: " + email);

        assertNotEquals(TestDataBuilder.uniqueEmail(), TestDataBuilder.uniqueEmail(),
                "Two generated emails must never be equal");
    }

    @Test(priority = 2, description = "BASE-02: A full customer > address > product > order > item chain can be created")
    public void builderShouldCreateFullOrderChain() {
        BigDecimal price = new BigDecimal("1500.00");
        chainCustomerId = testData.createCustomer();
        chainAddressId = testData.createAddress(chainCustomerId);
        chainProductId = testData.createProduct(price, 20);
        chainOrderId = testData.createOrder(chainCustomerId, "PENDING", new BigDecimal("3000.00"));
        chainItemId = testData.createOrderItem(chainOrderId, chainProductId, 2, price);

        Map<String, Object> joined = db.querySingleRow(
                "SELECT c.email, a.city, p.product_name, o.total_amount, oi.quantity "
                        + "FROM order_items oi "
                        + "JOIN orders o ON o.order_id = oi.order_id "
                        + "JOIN customers c ON c.customer_id = o.customer_id "
                        + "JOIN addresses a ON a.customer_id = c.customer_id "
                        + "JOIN products p ON p.product_id = oi.product_id "
                        + "WHERE oi.order_item_id = ?", chainItemId);
        assertNotNull(joined, "The JOIN across all five tables should find the new order item");
        assertEquals(((Number) joined.get("quantity")).intValue(), 2, "Quantity should be stored");
        assertEquals(((BigDecimal) joined.get("total_amount")).compareTo(new BigDecimal("3000.00")), 0,
                "Order total should be stored exactly");
        assertEquals(testData.trackedRowCount(), 5, "Builder should be tracking the 5 rows it created");
    }

    @Test(priority = 3, description = "BASE-03: ROLLBACK discards rows inserted inside a transaction")
    public void rollbackShouldDiscardInsertedRows() {
        db.beginTransaction();
        long id = testData.createCustomer();
        assertNotNull(db.querySingleRow("SELECT customer_id FROM customers WHERE customer_id = ?", id),
                "Inside the transaction the new row should be visible");

        db.rollback();
        testData.clearTracking();

        assertNull(db.querySingleRow("SELECT customer_id FROM customers WHERE customer_id = ?", id),
                "After ROLLBACK the row must be gone");
    }

    @Test(priority = 4, description = "BASE-04: Cleanup after BASE-02 removed every row it created")
    public void cleanupShouldHaveRemovedChainRows() {
        assertTrue(chainItemId > 0, "BASE-02 must run first and create the chain");
        assertEquals(db.countRows("order_items", "order_item_id = ?", chainItemId), 0L, "order item left behind");
        assertEquals(db.countRows("orders", "order_id = ?", chainOrderId), 0L, "order left behind");
        assertEquals(db.countRows("products", "product_id = ?", chainProductId), 0L, "product left behind");
        assertEquals(db.countRows("addresses", "address_id = ?", chainAddressId), 0L, "address left behind");
        assertEquals(db.countRows("customers", "customer_id = ?", chainCustomerId), 0L, "customer left behind");
    }

    @Test(priority = 5, description = "BASE-05: No tagged rows remain and seed data counts are unchanged")
    public void seedDataShouldBeUntouched() {
        assertEquals(TestDataBuilder.countTaggedRows(db), 0L, "Tagged QA_AUTO rows are still in the database");
        for (int i = 0; i < TABLES.length; i++) {
            assertEquals(db.countRows(TABLES[i]), countsBefore[i],
                    "Row count of " + TABLES[i] + " changed during the test run");
        }
    }
}
