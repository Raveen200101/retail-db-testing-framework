package tests;

import base.BaseTest;
import database.DatabaseException;
import model.Address;
import model.Customer;
import model.Order;
import model.OrderItem;
import model.Product;
import org.testng.annotations.Test;
import utils.TestDataBuilder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * Verifies the repository layer itself: each repository maps its table correctly (read checks on
 * your seed data) and supports a full save / find / update / delete round trip (on tagged test data
 * that is cleaned up after each test).
 *
 * <p>These are tests of the framework plumbing. The real customer, product and order test suites
 * come next and will build on these repositories.
 */
public class RepositoryTest extends BaseTest {

    // ------------------------------------------------------------------
    // Read checks against seed data (sql/retail_qa_schema.sql)
    // ------------------------------------------------------------------

    @Test(description = "REPO-01: CustomerRepository maps a seed customer correctly")
    public void customerRepositoryShouldReadSeedCustomer() {
        Customer john = customerRepository.findByEmail("john@example.com")
                .orElseThrow(() -> new AssertionError("Seed customer john@example.com not found"));
        assertEquals(john.firstName(), "John");
        assertEquals(john.lastName(), "Smith");
        assertEquals(john.phone(), "0771234567");
        assertNotNull(john.createdAt(), "created_at should be filled by MySQL's DEFAULT CURRENT_TIMESTAMP");
        assertEquals(customerRepository.findById(john.customerId()).orElseThrow(), john,
                "findById and findByEmail should return the same row");
    }

    @Test(description = "REPO-02: AddressRepository finds both seed addresses of John")
    public void addressRepositoryShouldReadSeedAddresses() {
        long johnId = customerRepository.findByEmail("john@example.com").orElseThrow().customerId();
        List<Address> addresses = addressRepository.findByCustomerId(johnId);
        assertEquals(addresses.size(), 2, "John has 2 addresses in the seed data");
        assertEquals(addresses.get(0).city(), "Colombo");
        assertEquals(addresses.get(1).city(), "Kandy");
    }

    @Test(description = "REPO-03: ProductRepository maps price exactly and filters by category")
    public void productRepositoryShouldReadSeedProducts() {
        Product laptop = productRepository.findByName("Laptop").orElseThrow();
        assertEquals(laptop.price().compareTo(new BigDecimal("250000.00")), 0, "Laptop price should be 250000.00");
        assertEquals(laptop.stockQuantity(), Integer.valueOf(10));
        assertEquals(laptop.category(), "Electronics");
        assertEquals(productRepository.findByCategory("Accessories").size(), 2,
                "Seed data has 2 Accessories (keyboard and mouse)");
    }

    @Test(description = "REPO-04: OrderRepository and OrderItemRepository read John's order and its items")
    public void orderRepositoriesShouldReadSeedOrder() {
        long johnId = customerRepository.findByEmail("john@example.com").orElseThrow().customerId();
        List<Order> orders = orderRepository.findByCustomerId(johnId);
        assertEquals(orders.size(), 1, "John has 1 order in the seed data");

        Order order = orders.get(0);
        assertEquals(order.status(), Order.DELIVERED);
        assertNotNull(order.orderDate(), "order_date should be filled by MySQL");
        assertEquals(orderItemRepository.findByOrderId(order.orderId()).size(), 2, "John's order has 2 items");
        assertEquals(orderRepository.calculateItemsTotal(order.orderId()).compareTo(order.totalAmount()), 0,
                "Seed order total should equal the sum of its items");
    }

    // ------------------------------------------------------------------
    // Round trips on tagged test data
    // ------------------------------------------------------------------

    @Test(description = "REPO-05: Customer save > find > update > delete round trip")
    public void customerRoundTrip() {
        Customer saved = testData.createCustomer();
        assertNotNull(saved.customerId(), "save() should return the generated id");
        assertNotNull(saved.createdAt(), "save() should return the row as stored, including created_at");

        String newEmail = TestDataBuilder.uniqueEmail();
        assertEquals(customerRepository.update(saved.withEmail(newEmail).withPhone("0719999999")), 1);
        Customer reloaded = customerRepository.findById(saved.customerId()).orElseThrow();
        assertEquals(reloaded.email(), newEmail);
        assertEquals(reloaded.phone(), "0719999999");
        assertEquals(customerRepository.countByEmail(newEmail.toUpperCase()), 1L,
                "Email lookup is case-insensitive (utf8mb4_unicode_ci)");

        assertEquals(customerRepository.deleteById(saved.customerId()), 1);
        assertFalse(customerRepository.existsById(saved.customerId()));
    }

    @Test(description = "REPO-06: Address save > update > delete round trip")
    public void addressRoundTrip() {
        Customer customer = testData.createCustomer();
        Address saved = testData.createAddress(customer.customerId());

        assertEquals(addressRepository.update(saved.withCity("Galle")), 1);
        assertEquals(addressRepository.findById(saved.addressId()).orElseThrow().city(), "Galle");

        assertEquals(addressRepository.deleteById(saved.addressId()), 1);
        assertTrue(addressRepository.findByCustomerId(customer.customerId()).isEmpty());
    }

    @Test(description = "REPO-07: Product save > update price and stock > delete round trip")
    public void productRoundTrip() {
        Product saved = testData.createProduct(new BigDecimal("19.99"), 5);
        assertEquals(saved.price(), new BigDecimal("19.99"), "DECIMAL(10,2) should store 19.99 exactly");

        assertEquals(productRepository.update(saved.withPrice(new BigDecimal("24.50"))), 1);
        assertEquals(productRepository.updateStock(saved.productId(), 12), 1);
        Product reloaded = productRepository.findById(saved.productId()).orElseThrow();
        assertEquals(reloaded.price(), new BigDecimal("24.50"));
        assertEquals(reloaded.stockQuantity(), Integer.valueOf(12));

        assertEquals(productRepository.deleteById(saved.productId()), 1);
    }

    @Test(description = "REPO-08: Order and order item save > update > delete round trip")
    public void orderAndItemRoundTrip() {
        Customer customer = testData.createCustomer();
        Product product = testData.createProduct(new BigDecimal("100.00"), 10);
        Order order = testData.createOrder(customer.customerId(), Order.PENDING, new BigDecimal("300.00"));
        OrderItem item = testData.createOrderItem(order.orderId(), product.productId(), 3, new BigDecimal("100.00"));

        assertEquals(item.lineTotal(), new BigDecimal("300.00"));
        assertEquals(orderRepository.calculateItemsTotal(order.orderId()), new BigDecimal("300.00"));

        assertEquals(orderRepository.updateStatus(order.orderId(), Order.SHIPPED), 1);
        assertEquals(orderItemRepository.update(item.withQuantity(4)), 1);
        assertEquals(orderRepository.findById(order.orderId()).orElseThrow().status(), Order.SHIPPED);
        assertEquals(orderRepository.calculateItemsTotal(order.orderId()), new BigDecimal("400.00"),
                "Item total should follow the new quantity");

        assertEquals(orderItemRepository.deleteByOrderId(order.orderId()), 1);
        assertEquals(orderRepository.deleteById(order.orderId()), 1);
        Optional<Order> gone = orderRepository.findById(order.orderId());
        assertTrue(gone.isEmpty());
    }

    // ------------------------------------------------------------------
    // Repositories must not hide database errors
    // ------------------------------------------------------------------

    @Test(description = "REPO-09: A MySQL constraint violation reaches the test with its error code")
    public void repositoryShouldPassConstraintErrorsThrough() {
        Customer first = testData.createCustomer();

        DatabaseException error = expectThrows(DatabaseException.class,
                () -> testData.save(Customer.of("QA_AUTO", "Duplicate", first.email(), null)));

        assertEquals(error.getErrorCode(), 1062, "Duplicate email should fail with MySQL error 1062");
        assertTrue(error.getMessage().contains("Duplicate entry"), "Message should come from MySQL");
    }
}
