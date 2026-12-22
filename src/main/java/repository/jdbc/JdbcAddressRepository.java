package repository.jdbc;

import database.DatabaseUtils;
import model.Address;
import repository.AddressRepository;

import java.util.List;
import java.util.Map;

/** JDBC implementation of {@link AddressRepository}. All SQL for {@code addresses} lives here. */
public class JdbcAddressRepository extends JdbcRepository<Address> implements AddressRepository {

    private static final String COLUMNS = "address_id, customer_id, street, city, postal_code, country";

    private static final String INSERT =
            "INSERT INTO addresses (customer_id, street, city, postal_code, country) VALUES (?, ?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE addresses SET customer_id = ?, street = ?, city = ?, postal_code = ?, country = ? "
                    + "WHERE address_id = ?";

    public JdbcAddressRepository(DatabaseUtils db) {
        super(db, "addresses", "address_id", COLUMNS);
    }

    @Override
    protected long insert(Address a) {
        return db.executeInsertAndReturnId(INSERT, a.customerId(), a.street(), a.city(), a.postalCode(), a.country());
    }

    @Override
    public int update(Address a) {
        return db.executeUpdate(UPDATE, a.customerId(), a.street(), a.city(), a.postalCode(), a.country(),
                requireId(a.addressId(), "Address"));
    }

    @Override
    public List<Address> findByCustomerId(long customerId) {
        return findMany(selectAll() + " WHERE customer_id = ? ORDER BY address_id", customerId);
    }

    @Override
    public int deleteByCustomerId(long customerId) {
        return db.executeUpdate("DELETE FROM addresses WHERE customer_id = ?", customerId);
    }

    @Override
    protected Address mapRow(Map<String, Object> row) {
        return new Address(
                toLong(row.get("address_id")),
                toLong(row.get("customer_id")),
                (String) row.get("street"),
                (String) row.get("city"),
                (String) row.get("postal_code"),
                (String) row.get("country"));
    }
}
