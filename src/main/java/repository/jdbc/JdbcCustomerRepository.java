package repository.jdbc;

import database.DatabaseUtils;
import model.Customer;
import repository.CustomerRepository;

import java.util.Map;
import java.util.Optional;

/** JDBC implementation of {@link CustomerRepository}. All SQL for {@code customers} lives here. */
public class JdbcCustomerRepository extends JdbcRepository<Customer> implements CustomerRepository {

    private static final String COLUMNS = "customer_id, first_name, last_name, email, phone, created_at";

    private static final String INSERT =
            "INSERT INTO customers (first_name, last_name, email, phone) VALUES (?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE customers SET first_name = ?, last_name = ?, email = ?, phone = ? WHERE customer_id = ?";

    public JdbcCustomerRepository(DatabaseUtils db) {
        super(db, "customers", "customer_id", COLUMNS);
    }

    @Override
    protected long insert(Customer c) {
        return db.executeInsertAndReturnId(INSERT, c.firstName(), c.lastName(), c.email(), c.phone());
    }

    @Override
    public int update(Customer c) {
        return db.executeUpdate(UPDATE, c.firstName(), c.lastName(), c.email(), c.phone(),
                requireId(c.customerId(), "Customer"));
    }

    @Override
    public Optional<Customer> findByEmail(String email) {
        return findOne(selectAll() + " WHERE email = ?", email);
    }

    @Override
    public long countByEmail(String email) {
        return db.countRows("customers", "email = ?", email);
    }

    @Override
    protected Customer mapRow(Map<String, Object> row) {
        return new Customer(
                toLong(row.get("customer_id")),
                (String) row.get("first_name"),
                (String) row.get("last_name"),
                (String) row.get("email"),
                (String) row.get("phone"),
                toLocalDateTime(row.get("created_at")));
    }
}
