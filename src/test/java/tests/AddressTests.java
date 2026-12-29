package tests;

import base.BaseTest;
import dataproviders.AddressDataProvider;
import model.Address;
import model.Customer;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Map;

import static dataproviders.AddressDataProvider.ERR_FK_HAS_CHILDREN;
import static dataproviders.AddressDataProvider.ERR_FK_NO_PARENT;
import static dataproviders.AddressDataProvider.ERR_NOT_NULL;
import static dataproviders.AddressDataProvider.ERR_TOO_LONG;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/**
 * Database tests for the {@code addresses} table and its relationship to {@code customers}.
 *
 * <pre>
 * address_id   INT AUTO_INCREMENT PRIMARY KEY
 * customer_id  INT NOT NULL  FK -> customers.customer_id  ON DELETE RESTRICT  ON UPDATE CASCADE
 * street       VARCHAR(200) NOT NULL
 * city         VARCHAR(100) NOT NULL
 * postal_code  VARCHAR(20)            (optional)
 * country      VARCHAR(100) NOT NULL
 * </pre>
 *
 * Every test creates its own tagged customer, so seed customers and their addresses are never touched.
 */
public class AddressTests extends BaseTest {

    // ------------------------------------------------------------------
    // Positive
    // ------------------------------------------------------------------

    @Test(dataProvider = "validAddresses", dataProviderClass = AddressDataProvider.class,
            description = "ADR-01: A valid address is stored for its customer with exactly the values sent")
    public void validAddressShouldBeStored(String scenario, String street, String city, String postalCode,
                                           String country) {
        Customer customer = testData.createCustomer();

        Address saved = testData.save(Address.of(customer.customerId(), street, city, postalCode, country));

        assertNotNull(saved.addressId(), scenario + ": MySQL should generate an address_id");
        assertEquals(saved.customerId(), customer.customerId(), scenario + ": customer_id");
        assertEquals(saved.street(), street, scenario + ": street");
        assertEquals(saved.city(), city, scenario + ": city");
        assertEquals(saved.postalCode(), postalCode, scenario + ": postal_code");
        assertEquals(saved.country(), country, scenario + ": country");
    }

    @Test(description = "ADR-02: One customer can have several addresses, all returned in order")
    public void customerShouldHaveMultipleAddresses() {
        Customer customer = testData.createCustomer();
        Address home = testData.save(Address.of(customer.customerId(), "1 Home Road", "Colombo", "00100", "Sri Lanka"));
        Address work = testData.save(Address.of(customer.customerId(), "2 Office Lane", "Kandy", "20000", "Sri Lanka"));
        Address other = testData.save(Address.of(customer.customerId(), "3 Beach Road", "Galle", "80000", "Sri Lanka"));

        List<Address> found = addressRepository.findByCustomerId(customer.customerId());

        assertEquals(found, List.of(home, work, other), "All three addresses should be returned, oldest first");
    }

    @Test(description = "ADR-03: Seed customer John has his two seed addresses")
    public void seedAddressesShouldBelongToTheirCustomers() {
        long johnId = customerRepository.findByEmail("john@example.com").orElseThrow().customerId();
        List<String> cities = addressRepository.findByCustomerId(johnId).stream().map(Address::city).toList();
        assertEquals(cities, List.of("Colombo", "Kandy"));
    }

    @Test(description = "ADR-04: postal_code is optional and stored as NULL")
    public void postalCodeShouldBeOptional() {
        Customer customer = testData.createCustomer();
        Address saved = testData.save(Address.of(customer.customerId(), "5 Hill Street", "Nuwara Eliya", null, "Sri Lanka"));

        assertNull(saved.postalCode(), "postal_code should be NULL");
    }

    @Test(dataProvider = "maxLengthValues", dataProviderClass = AddressDataProvider.class,
            description = "ADR-05: Values exactly at the column length limit are accepted (boundary)")
    public void maxLengthValuesShouldBeAccepted(String scenario, String street, String city, String postalCode,
                                                String country) {
        Customer customer = testData.createCustomer();
        Address saved = testData.save(Address.of(customer.customerId(), street, city, postalCode, country));

        assertEquals(saved.street(), street, scenario + ": street must not be cut");
        assertEquals(saved.city(), city, scenario + ": city must not be cut");
        assertEquals(saved.postalCode(), postalCode, scenario + ": postal_code must not be cut");
        assertEquals(saved.country(), country, scenario + ": country must not be cut");
    }

    // ------------------------------------------------------------------
    // Negative: constraints
    // ------------------------------------------------------------------

    @Test(dataProvider = "nonExistentCustomerIds", dataProviderClass = AddressDataProvider.class,
            description = "ADR-06: An address for a customer that does not exist is rejected (foreign key)")
    public void addressForUnknownCustomerShouldBeRejected(String scenario, Long customerId) {
        long countBefore = addressRepository.count();

        var error = assertRejectedWith(ERR_FK_NO_PARENT,
                () -> testData.save(Address.of(customerId, "1 Nowhere Road", "Colombo", "00100", "Sri Lanka")),
                scenario);

        assertTrue(error.getMessage().contains("foreign key constraint fails"),
                scenario + ": message should come from the FK: " + error.getMessage());
        assertEquals(addressRepository.count(), countBefore, scenario + ": no orphan address should be stored");
    }

    @Test(description = "ADR-07: An address without a customer (NULL customer_id) is rejected")
    public void addressWithNullCustomerShouldBeRejected() {
        assertRejectedWith(ERR_NOT_NULL,
                () -> testData.save(Address.of(null, "1 Main Street", "Colombo", "00100", "Sri Lanka")),
                "customer_id is NULL");
    }

    @Test(dataProvider = "nullMandatoryFields", dataProviderClass = AddressDataProvider.class,
            description = "ADR-08: NULL in a mandatory address column is rejected (NOT NULL)")
    public void nullMandatoryFieldShouldBeRejected(String scenario, String street, String city, String postalCode,
                                                   String country, String nullColumn) {
        Customer customer = testData.createCustomer();

        var error = assertRejectedWith(ERR_NOT_NULL,
                () -> testData.save(Address.of(customer.customerId(), street, city, postalCode, country)), scenario);

        assertTrue(error.getMessage().contains(nullColumn),
                scenario + ": error should name the column " + nullColumn + ": " + error.getMessage());
        assertTrue(addressRepository.findByCustomerId(customer.customerId()).isEmpty(),
                scenario + ": no address should be stored");
    }

    @Test(dataProvider = "tooLongValues", dataProviderClass = AddressDataProvider.class,
            description = "ADR-09: A value longer than its column is rejected, not silently cut")
    public void tooLongValueShouldBeRejected(String scenario, String street, String city, String postalCode,
                                             String country, String column) {
        Customer customer = testData.createCustomer();

        var error = assertRejectedWith(ERR_TOO_LONG,
                () -> testData.save(Address.of(customer.customerId(), street, city, postalCode, country)), scenario);

        assertTrue(error.getMessage().contains(column),
                scenario + ": error should name the column " + column + ": " + error.getMessage());
    }

    // ------------------------------------------------------------------
    // Relationship rules (ON DELETE RESTRICT, ON UPDATE CASCADE)
    // ------------------------------------------------------------------

    @Test(description = "ADR-10: A customer who still has an address cannot be deleted (ON DELETE RESTRICT)")
    public void customerWithAddressShouldNotBeDeletable() {
        Customer customer = testData.createCustomer();
        Address address = testData.createAddress(customer.customerId());

        assertRejectedWith(ERR_FK_HAS_CHILDREN,
                () -> customerRepository.deleteById(customer.customerId()), "delete customer with an address");

        assertTrue(customerRepository.existsById(customer.customerId()), "Customer must still exist");
        assertTrue(addressRepository.existsById(address.addressId()), "Address must still exist");
    }

    @Test(description = "ADR-11: Changing a customer's id updates their addresses too (ON UPDATE CASCADE)")
    public void customerIdChangeShouldCascadeToAddresses() {
        Customer customer = testData.createCustomer();
        Address address = testData.createAddress(customer.customerId());

        long newId = ((Number) db.querySingleValue("SELECT MAX(customer_id) + 1 FROM customers")).longValue();
        testData.trackCustomer(newId); // so cleanup also removes the customer under its new id
        int updated = db.executeUpdate("UPDATE customers SET customer_id = ? WHERE customer_id = ?",
                newId, customer.customerId());

        assertEquals(updated, 1, "The customer's id should change");
        assertEquals(addressRepository.findById(address.addressId()).orElseThrow().customerId(), Long.valueOf(newId),
                "The address should now point to the new customer id");
        assertTrue(addressRepository.findByCustomerId(customer.customerId()).isEmpty(),
                "No address should still point to the old id");
    }

    @Test(description = "ADR-12: An address can be moved to another existing customer, but not to a missing one")
    public void addressCustomerChangeShouldRespectForeignKey() {
        Customer first = testData.createCustomer();
        Customer second = testData.createCustomer();
        Address address = testData.createAddress(first.customerId());

        Address moved = new Address(address.addressId(), second.customerId(), address.street(), address.city(),
                address.postalCode(), address.country());
        assertEquals(addressRepository.update(moved), 1);
        assertEquals(addressRepository.findById(address.addressId()).orElseThrow().customerId(), second.customerId());

        Address toNowhere = new Address(address.addressId(), 999_999_999L, address.street(), address.city(),
                address.postalCode(), address.country());
        assertRejectedWith(ERR_FK_NO_PARENT, () -> addressRepository.update(toNowhere), "move to a missing customer");
        assertEquals(addressRepository.findById(address.addressId()).orElseThrow().customerId(), second.customerId(),
                "A rejected update must leave the address unchanged");
    }

    @Test(description = "ADR-13: Updating an address city is persisted")
    public void addressUpdateShouldPersist() {
        Customer customer = testData.createCustomer();
        Address address = testData.createAddress(customer.customerId());

        assertEquals(addressRepository.update(address.withCity("Matara")), 1);
        assertEquals(addressRepository.findById(address.addressId()).orElseThrow().city(), "Matara");
    }

    // ------------------------------------------------------------------
    // Audit
    // ------------------------------------------------------------------

    @Test(description = "ADR-14: Audit finds no orphan addresses (every address has an existing customer)")
    public void auditShouldFindNoOrphanAddresses() {
        List<Map<String, Object>> orphans = db.executeQuery(
                "SELECT a.address_id, a.customer_id FROM addresses a "
                        + "LEFT JOIN customers c ON c.customer_id = a.customer_id WHERE c.customer_id IS NULL");
        assertTrue(orphans.isEmpty(), "Orphan addresses found: " + orphans);
    }
}
