package repository;

import model.Customer;

import java.util.Optional;

/** Data access for the {@code customers} table. */
public interface CustomerRepository extends CrudRepository<Customer> {

    /**
     * Finds a customer by email. MySQL compares with the table's collation (utf8mb4_unicode_ci),
     * which is case-insensitive, so "John@Example.com" finds "john@example.com".
     */
    Optional<Customer> findByEmail(String email);

    /** Number of customers whose email matches, ignoring case. Useful for duplicate checks. */
    long countByEmail(String email);
}
