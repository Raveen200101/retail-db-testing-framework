# Repository layer: interfaces on plain JDBC

Tests no longer write SQL for normal reads and writes. Each table has a **model record**, a
**repository interface** and one **JDBC implementation** that holds all of that table's SQL.

## Why JDBC repositories and not JPA

This is a database testing framework, so the database is what is under test. JPA/Hibernate would
sit between the tests and MySQL: it can block bad data in Java before MySQL sees it, return cached
objects instead of re-reading rows, and generate SQL you can't see. Plain JDBC repositories give the
same clean structure while every call still sends real SQL to MySQL, and every constraint is still
enforced (and tested) by MySQL itself.

## Structure

```
src/main/java/
├── model/                 one record per table (no validation of its own)
│   ├── Customer.java
│   ├── Address.java
│   ├── Product.java
│   ├── Order.java         also holds the status constants (PENDING, PROCESSING, ...)
│   └── OrderItem.java     lineTotal() = quantity x unit price
├── repository/            interfaces: what tests can do
│   ├── CrudRepository.java        save, findById, findAll, update, deleteById, existsById, count
│   ├── CustomerRepository.java    + findByEmail, countByEmail
│   ├── AddressRepository.java     + findByCustomerId, deleteByCustomerId
│   ├── ProductRepository.java     + findByName, findByCategory, updateStock
│   ├── OrderRepository.java       + findByCustomerId, findByStatus, updateStatus,
│   │                                calculateItemsTotal, deleteByCustomerId
│   ├── OrderItemRepository.java   + findByOrderId, findByProductId, deleteBy...
│   ├── Repositories.java          creates all five on one shared connection
│   └── jdbc/                      implementations: the only place this SQL lives
│       ├── JdbcRepository.java    shared code (findById, findAll, delete, count, type conversion)
│       └── Jdbc...Repository.java one per table
```

## Design rules

* **Models are plain records with wrapper types** (`Long`, `Integer`, `BigDecimal`), so a test can pass
  `null` on purpose and check that MySQL rejects it.
* **Repositories never validate or fix data.** A null email or negative stock goes to MySQL as it is.
  MySQL's error comes back as a `DatabaseException` with its error code (REPO-09 proves this).
* **`save()` returns the row as MySQL stored it**, re-read from the table, including the generated id
  and defaults such as `created_at` and `order_date`.
* **One shared connection.** All repositories in a test class use the class's connection, so they all
  take part in the same transaction (`db.beginTransaction()` / `db.rollback()`).
* **Tests depend on the interfaces**, not the JDBC classes.
* **Raw SQL is still allowed** through `db` for things that aren't a single-table operation, such as
  audit queries and the cleanup sweep.

## Using it in a test

`BaseTest` provides `customerRepository`, `addressRepository`, `productRepository`,
`orderRepository` and `orderItemRepository`, plus `testData`, which now saves through the
repositories and returns records.

```java
public class CustomerTests extends BaseTest {

    @Test
    public void shouldUpdateCustomerEmail() {
        Customer saved = testData.createCustomer();                 // tagged, cleaned up after the test
        String newEmail = TestDataBuilder.uniqueEmail();

        customerRepository.update(saved.withEmail(newEmail));

        assertEquals(customerRepository.findById(saved.customerId()).orElseThrow().email(), newEmail);
    }

    @Test
    public void duplicateEmailShouldBeRejected() {
        Customer first = testData.createCustomer();
        DatabaseException e = expectThrows(DatabaseException.class,
                () -> testData.save(Customer.of("QA_AUTO", "Copy", first.email(), null)));
        assertEquals(e.getErrorCode(), 1062);                       // MySQL duplicate key
    }
}
```

## Tests added: RepositoryTest

| ID | Checks |
|---|---|
| REPO-01 | CustomerRepository maps seed customer John correctly, including `created_at` |
| REPO-02 | AddressRepository finds John's 2 seed addresses (Colombo, Kandy) |
| REPO-03 | ProductRepository maps the Laptop's price exactly and filters by category |
| REPO-04 | Order and item repositories read John's order; its total equals the sum of its items |
| REPO-05 | Customer save, find, update, delete round trip; email lookup is case-insensitive |
| REPO-06 | Address save, update, delete round trip |
| REPO-07 | Product save, update price and stock, delete round trip |
| REPO-08 | Order and order item round trip; the item total follows a quantity change |
| REPO-09 | A duplicate email reaches the test as `DatabaseException` with MySQL error 1062 |

`BaseLayerTest` and `TestDataBuilder` were also switched to the repositories.

## Verified on 22 Dec 2026

`mvn clean test` run twice in a row: **32 tests, 0 failures, 0 skipped**, BUILD SUCCESS both times.
Table counts after both runs: customers 4, addresses 5, products 5, orders 4, order_items 6 (the seed data).
