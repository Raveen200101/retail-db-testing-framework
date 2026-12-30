package tests;

import base.BaseTest;
import dataproviders.CustomerDataProvider;
import model.Customer;
import org.testng.annotations.Test;
import utils.TestDataBuilder;

import java.util.List;
import java.util.Map;

import static dataproviders.CustomerDataProvider.ERR_DUPLICATE;
import static dataproviders.CustomerDataProvider.ERR_NOT_NULL;
import static dataproviders.CustomerDataProvider.ERR_TOO_LONG;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/**
 * Database tests for the {@code customers} table.
 *
 * <pre>
 * customer_id  INT AUTO_INCREMENT PRIMARY KEY
 * first_name   VARCHAR(100) NOT NULL
 * last_name    VARCHAR(100) NOT NULL
 * email        VARCHAR(150) NOT NULL UNIQUE
 * phone        VARCHAR(20)            (optional)
 * created_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
 * </pre>
 *
 * Every row a test creates is tagged and deleted after the test, so the seed customers stay as they are.
 */
public class CustomerTests extends BaseTest {

    // ------------------------------------------------------------------
    // Positive: creation and retrieval
    // ------------------------------------------------------------------

    @Test(dataProvider = "validCustomers", dataProviderClass = CustomerDataProvider.class,
            description = "CUS-01: A valid customer is stored with exactly the values sent")
    public void validCustomerShouldBeStored(String scenario, String firstName, String lastName,
                                            String email, String phone) {
        Customer saved = testData.save(Customer.of(firstName, lastName, email, phone));

        assertNotNull(saved.customerId(), scenario + ": MySQL should generate a customer_id");
        assertEquals(saved.firstName(), firstName, scenario + ": first_name");
        assertEquals(saved.lastName(), lastName, scenario + ": last_name");
        assertEquals(saved.email(), email, scenario + ": email");
        assertEquals(saved.phone(), phone, scenario + ": phone");
    }

    @Test(description = "CUS-02: A customer can be retrieved by id and by email with identical values")
    public void customerShouldBeRetrievableByIdAndEmail() {
        Customer saved = testData.createCustomer();

        Customer byId = customerRepository.findById(saved.customerId()).orElseThrow();
        Customer byEmail = customerRepository.findByEmail(saved.email()).orElseThrow();

        assertEquals(byId, saved, "findById should return the stored row");
        assertEquals(byEmail, saved, "findByEmail should return the same row");
    }

    @Test(description = "CUS-03: Seed customers are retrievable with the expected values")
    public void seedCustomersShouldBeRetrievable() {
        Customer sarah = customerRepository.findByEmail("sarah@example.com")
                .orElseThrow(() -> new AssertionError("Seed customer sarah@example.com is missing"));
        assertEquals(sarah.firstName(), "Sarah");
        assertEquals(sarah.lastName(), "Fernando");
        assertEquals(sarah.phone(), "0759876543");
        assertTrue(customerRepository.count() >= 4, "At least the 4 seed customers should exist");
    }

    @Test(description = "CUS-04: created_at is filled automatically with the current time")
    public void createdAtShouldBeSetAutomatically() {
        Customer saved = testData.createCustomer();
        assertNotNull(saved.createdAt(), "created_at should be filled by DEFAULT CURRENT_TIMESTAMP");

        // Compare on the server, so client and server time zones cannot affect the result.
        long secondsAgo = ((Number) db.querySingleValue(
                "SELECT TIMESTAMPDIFF(SECOND, created_at, NOW()) FROM customers WHERE customer_id = ?",
                saved.customerId())).longValue();
        assertTrue(secondsAgo >= 0 && secondsAgo < 60,
                "created_at should be within the last minute, but was " + secondsAgo + " seconds ago");
    }

    @Test(description = "CUS-05: phone is optional and stored as NULL when not given")
    public void phoneShouldBeOptional() {
        Customer saved = testData.save(Customer.of("QA_AUTO", "NoPhone", TestDataBuilder.uniqueEmail(), null));

        assertNull(saved.phone(), "phone should be NULL");
        assertEquals(db.countRows("customers", "customer_id = ? AND phone IS NULL", saved.customerId()), 1L,
                "The row should really hold SQL NULL, not an empty string");
    }

    @Test(dataProvider = "maxLengthValues", dataProviderClass = CustomerDataProvider.class,
            description = "CUS-06: Values exactly at the column length limit are accepted (boundary)")
    public void maxLengthValuesShouldBeAccepted(String scenario, String firstName, String lastName,
                                                String email, String phone) {
        Customer saved = testData.save(Customer.of(firstName, lastName, email, phone));

        assertEquals(saved.firstName(), firstName, scenario + ": first_name must not be cut");
        assertEquals(saved.lastName(), lastName, scenario + ": last_name must not be cut");
        assertEquals(saved.email(), email, scenario + ": email must not be cut");
        assertEquals(saved.phone(), phone, scenario + ": phone must not be cut");
    }

    // ------------------------------------------------------------------
    // Negative: constraints MySQL must enforce
    // ------------------------------------------------------------------

    @Test(dataProvider = "duplicateEmailVariants", dataProviderClass = CustomerDataProvider.class,
            description = "CUS-07: A duplicate email is rejected, ignoring case and trailing spaces (UNIQUE)")
    public void duplicateEmailShouldBeRejected(String scenario, String variant) {
        Customer existing = testData.createCustomer();
        String duplicate = switch (variant) {
            case "SAME" -> existing.email();
            case "UPPER" -> existing.email().toUpperCase();
            case "MIXED" -> Character.toUpperCase(existing.email().charAt(0)) + existing.email().substring(1);
            case "TRAILING_SPACE" -> existing.email() + " ";
            default -> throw new IllegalArgumentException("Unknown variant " + variant);
        };

        assertRejectedWith(ERR_DUPLICATE,
                () -> testData.save(Customer.of("QA_AUTO", "Duplicate", duplicate, null)), scenario);
        assertEquals(customerRepository.countByEmail(existing.email()), 1L,
                scenario + ": exactly one customer should own this email");
    }

    @Test(description = "CUS-08: A seed customer's email cannot be reused")
    public void seedEmailShouldNotBeReusable() {
        assertRejectedWith(ERR_DUPLICATE,
                () -> testData.save(Customer.of("QA_AUTO", "Copy", "john@example.com", null)),
                "reuse john@example.com");
    }

    @Test(dataProvider = "nullMandatoryFields", dataProviderClass = CustomerDataProvider.class,
            description = "CUS-09: NULL in a mandatory column is rejected (NOT NULL)")
    public void nullMandatoryFieldShouldBeRejected(String scenario, String firstName, String lastName,
                                                   String email, String phone, String nullColumn) {
        long countBefore = customerRepository.count();

        var error = assertRejectedWith(ERR_NOT_NULL,
                () -> testData.save(Customer.of(firstName, lastName, email, phone)), scenario);

        assertTrue(error.getMessage().contains(nullColumn),
                scenario + ": error should name the column " + nullColumn + ": " + error.getMessage());
        assertEquals(customerRepository.count(), countBefore, scenario + ": no row should be added");
    }

    @Test(dataProvider = "tooLongValues", dataProviderClass = CustomerDataProvider.class,
            description = "CUS-10: A value longer than its column is rejected, not silently cut (strict mode)")
    public void tooLongValueShouldBeRejected(String scenario, String firstName, String lastName,
                                             String email, String phone, String column) {
        var error = assertRejectedWith(ERR_TOO_LONG,
                () -> testData.save(Customer.of(firstName, lastName, email, phone)), scenario);

        assertTrue(error.getMessage().contains(column),
                scenario + ": error should name the column " + column + ": " + error.getMessage());
    }

    // ------------------------------------------------------------------
    // Updates and deletes
    // ------------------------------------------------------------------

    @Test(description = "CUS-11: Updates to name and phone are persisted")
    public void customerUpdateShouldPersist() {
        Customer saved = testData.createCustomer();
        Customer changed = new Customer(saved.customerId(), "QA_AUTO", "Updated", saved.email(), "0710000000",
                saved.createdAt());

        assertEquals(customerRepository.update(changed), 1, "Exactly one row should be updated");

        Customer reloaded = customerRepository.findById(saved.customerId()).orElseThrow();
        assertEquals(reloaded.lastName(), "Updated");
        assertEquals(reloaded.phone(), "0710000000");
        assertEquals(reloaded.createdAt(), saved.createdAt(), "created_at must not change on update");
    }

    @Test(description = "CUS-12: Changing an email to one already in use is rejected and nothing changes")
    public void updateToExistingEmailShouldBeRejected() {
        Customer first = testData.createCustomer();
        Customer second = testData.createCustomer();

        assertRejectedWith(ERR_DUPLICATE,
                () -> customerRepository.update(second.withEmail(first.email())), "update to a used email");

        assertEquals(customerRepository.findById(second.customerId()).orElseThrow().email(), second.email(),
                "The second customer's email should be unchanged");
    }

    @Test(description = "CUS-13: A customer with no addresses or orders can be deleted")
    public void customerWithoutChildrenShouldBeDeletable() {
        Customer saved = testData.createCustomer();

        assertEquals(customerRepository.deleteById(saved.customerId()), 1);
        assertFalse(customerRepository.existsById(saved.customerId()), "Customer should be gone");
    }

    // ------------------------------------------------------------------
    // Safety and audits
    // ------------------------------------------------------------------

    @Test(description = "CUS-14: SQL-like input is stored as plain text (PreparedStatement prevents injection)")
    public void sqlInjectionTextShouldBeStoredLiterally() {
        String malicious = "Robert'); DROP TABLE customers; --";
        Customer saved = testData.save(Customer.of("QA_AUTO", malicious, TestDataBuilder.uniqueEmail(), null));

        assertEquals(saved.lastName(), malicious, "The text should be stored exactly as given");
        assertTrue(db.getTableNames().contains("customers"), "customers table must still exist");
    }

    @Test(description = "CUS-15: Audit finds no duplicate customers by email (ignoring case and spaces)")
    public void auditShouldFindNoDuplicateEmails() {
        List<Map<String, Object>> duplicates = db.executeQuery(
                "SELECT LOWER(TRIM(email)) AS normalized_email, COUNT(*) AS copies FROM customers "
                        + "GROUP BY LOWER(TRIM(email)) HAVING COUNT(*) > 1");
        assertTrue(duplicates.isEmpty(), "Duplicate customers found: " + duplicates);
    }

    @Test(description = "CUS-16: Audit finds no duplicate customers by full name and phone")
    public void auditShouldFindNoDuplicateNamePhone() {
        List<Map<String, Object>> duplicates = db.executeQuery(
                "SELECT first_name, last_name, phone, COUNT(*) AS copies FROM customers "
                        + "WHERE phone IS NOT NULL GROUP BY first_name, last_name, phone HAVING COUNT(*) > 1");
        assertTrue(duplicates.isEmpty(), "Possible duplicate customers (same name and phone): " + duplicates);
    }

    // ------------------------------------------------------------------
    // Schema gaps: documented behaviour, not desired behaviour
    // ------------------------------------------------------------------

    /**
     * The schema has no CHECK constraints for blank names or email format, so MySQL ACCEPTS these
     * values. This test asserts the actual behaviour so the gap is visible in every report; it is
     * recorded as a defect / improvement (add CHECK constraints) in the test documentation.
     */
    @Test(dataProvider = "schemaGapValues", dataProviderClass = CustomerDataProvider.class,
            description = "CUS-17: KNOWN GAP: blank names and malformed emails are accepted (no CHECK constraint)")
    public void schemaGapValuesAreCurrentlyAccepted(String scenario, String firstName, String lastName,
                                                    String email) {
        Customer saved = testData.save(Customer.of(firstName, lastName, email, null));

        assertNotNull(saved.customerId(), scenario + ": currently accepted by MySQL");
        log("SCHEMA GAP (" + scenario + "): MySQL accepted the value. "
                + "A CHECK constraint would be needed to reject it.");
    }
}
