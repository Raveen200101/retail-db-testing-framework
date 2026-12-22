package repository;

import database.DatabaseUtils;
import repository.jdbc.JdbcAddressRepository;
import repository.jdbc.JdbcCustomerRepository;
import repository.jdbc.JdbcOrderItemRepository;
import repository.jdbc.JdbcOrderRepository;
import repository.jdbc.JdbcProductRepository;

/**
 * Creates the five repositories on one shared connection (one {@link DatabaseUtils}), so they all
 * take part in the same transaction. Tests receive the interfaces, not the JDBC classes, so the
 * implementation could change without touching any test.
 */
public final class Repositories {

    private final CustomerRepository customers;
    private final AddressRepository addresses;
    private final ProductRepository products;
    private final OrderRepository orders;
    private final OrderItemRepository orderItems;

    public Repositories(DatabaseUtils db) {
        this.customers = new JdbcCustomerRepository(db);
        this.addresses = new JdbcAddressRepository(db);
        this.products = new JdbcProductRepository(db);
        this.orders = new JdbcOrderRepository(db);
        this.orderItems = new JdbcOrderItemRepository(db);
    }

    public CustomerRepository customers() {
        return customers;
    }

    public AddressRepository addresses() {
        return addresses;
    }

    public ProductRepository products() {
        return products;
    }

    public OrderRepository orders() {
        return orders;
    }

    public OrderItemRepository orderItems() {
        return orderItems;
    }
}
