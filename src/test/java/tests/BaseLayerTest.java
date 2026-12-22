package tests;

import base.BaseTest;
import model.Address;
import model.Customer;
import model.Order;
import model.OrderItem;
import model.Product;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import utils.TestDataBuilder;

import java.math.BigDecimal;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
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

    /** Row counts before this class ran: they must be identical at the end. */
    private long customersBefore;
    private long addressesBefore;
    private long productsBefore;
    private long ordersBefore;
    private long orderItemsBefore;

    /** Rows created by BASE-02, checked by BASE-04 after cleanup has run. */
    private Customer chainCustomer;
    private Address chainAddress;
    private Product chainProduct;
    private Order chainOrder;
    private OrderItem chainItem;

    @BeforeClass(alwaysRun = true) // runs after BaseTest.openClassConnection (parent first)
    public void recordCountsBefore() {
        customersBefore = customerRepository.count();
        addressesBefore = addressRepository.count();
        productsBefore = productRepository.count();
        ordersBefore = orderRepository.count();
        orderItemsBefore = orderItemRepository.count();
    }

    @Test(priority = 1, description = "BASE-01: TestDataBuilder creates a unique, tagged customer")
    public void builderShouldCreateTaggedCustomer() {
        Customer saved = testData.createCustomer();

        assertTrue(customerRepository.existsById(saved.customerId()), "Customer should exist after insert");
        assertEquals(saved.firstName(), TestDataBuilder.TAG, "First name should carry the QA_AUTO tag");
        assertTrue(saved.email().startsWith("qa_auto_" + TestDataBuilder.RUN_ID + "_"),
                "Email should contain this run's id: " + saved.email());
        assertTrue(saved.email().endsWith(TestDataBuilder.EMAIL_DOMAIN),
                "Email should use the test domain: " + saved.email());

        assertNotEquals(TestDataBuilder.uniqueEmail(), TestDataBuilder.uniqueEmail(),
                "Two generated emails must never be equal");
    }

    @Test(priority = 2, description = "BASE-02: A full customer > address > product > order > item chain can be created")
    public void builderShouldCreateFullOrderChain() {
        BigDecimal price = new BigDecimal("1500.00");
        chainCustomer = testData.createCustomer();
        chainAddress = testData.createAddress(chainCustomer.customerId());
        chainProduct = testData.createProduct(price, 20);
        chainOrder = testData.createOrder(chainCustomer.customerId(), Order.PENDING, new BigDecimal("3000.00"));
        chainItem = testData.createOrderItem(chainOrder.orderId(), chainProduct.productId(), 2, price);

        assertEquals(orderItemRepository.findByOrderId(chainOrder.orderId()).size(), 1,
                "The new order should have exactly one item");
        assertEquals(addressRepository.findByCustomerId(chainCustomer.customerId()).size(), 1,
                "The new customer should have exactly one address");
        assertEquals(orderRepository.calculateItemsTotal(chainOrder.orderId()).compareTo(new BigDecimal("3000.00")), 0,
                "Item total (2 x 1500.00) should equal 3000.00");
        assertEquals(testData.trackedRowCount(), 5, "Builder should be tracking the 5 rows it created");
    }

    @Test(priority = 3, description = "BASE-03: ROLLBACK discards rows inserted inside a transaction")
    public void rollbackShouldDiscardInsertedRows() {
        db.beginTransaction();
        Customer saved = testData.createCustomer();
        assertTrue(customerRepository.existsById(saved.customerId()),
                "Inside the transaction the new row should be visible");

        db.rollback();
        testData.clearTracking();

        assertFalse(customerRepository.existsById(saved.customerId()), "After ROLLBACK the row must be gone");
    }

    @Test(priority = 4, description = "BASE-04: Cleanup after BASE-02 removed every row it created")
    public void cleanupShouldHaveRemovedChainRows() {
        assertTrue(chainItem != null, "BASE-02 must run first and create the chain");
        assertFalse(orderItemRepository.existsById(chainItem.orderItemId()), "order item left behind");
        assertFalse(orderRepository.existsById(chainOrder.orderId()), "order left behind");
        assertFalse(productRepository.existsById(chainProduct.productId()), "product left behind");
        assertFalse(addressRepository.existsById(chainAddress.addressId()), "address left behind");
        assertFalse(customerRepository.existsById(chainCustomer.customerId()), "customer left behind");
    }

    @Test(priority = 5, description = "BASE-05: No tagged rows remain and seed data counts are unchanged")
    public void seedDataShouldBeUntouched() {
        assertEquals(TestDataBuilder.countTaggedRows(db), 0L, "Tagged QA_AUTO rows are still in the database");
        assertEquals(customerRepository.count(), customersBefore, "customers row count changed");
        assertEquals(addressRepository.count(), addressesBefore, "addresses row count changed");
        assertEquals(productRepository.count(), productsBefore, "products row count changed");
        assertEquals(orderRepository.count(), ordersBefore, "orders row count changed");
        assertEquals(orderItemRepository.count(), orderItemsBefore, "order_items row count changed");
    }
}
