package base;

import config.DatabaseConfig;
import database.DatabaseConnection;
import database.DatabaseException;
import org.testng.Assert;
import database.DatabaseUtils;
import org.testng.ITestResult;
import org.testng.SkipException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.AfterSuite;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.BeforeSuite;
import repository.AddressRepository;
import repository.CustomerRepository;
import repository.OrderItemRepository;
import repository.OrderRepository;
import repository.ProductRepository;
import repository.Repositories;
import utils.TestDataBuilder;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;

/**
 * Parent class for every database test class. It owns the test lifecycle so test classes only
 * contain checks.
 *
 * <pre>
 * &#64;BeforeSuite   once per run    connect, check MySQL preconditions, sweep leftover test data
 * &#64;BeforeClass   once per class  open this class's connection, create DatabaseUtils + TestDataBuilder
 * &#64;BeforeMethod  before each test  make sure no transaction is left open
 * &#64;AfterMethod   after each test   roll back any open transaction, delete rows the test created
 * &#64;AfterClass    once per class  close the connection
 * &#64;AfterSuite    once per run    final sweep of any tagged test data
 * </pre>
 *
 * <p>Subclasses use the repositories ({@link #customerRepository}, {@link #productRepository}, ...)
 * to read and write rows, {@link #testData} to create tagged rows that are cleaned up automatically,
 * and {@link #db} only for special SQL such as audit queries.
 */
public abstract class BaseTest {

    /** CHECK constraints are parsed but ignored before MySQL 8.0.16. */
    private static final int MIN_MAJOR = 8;
    private static final int MIN_MINOR = 0;
    private static final String MIN_VERSION_TEXT = "8.0.16";

    private Connection connection;

    /** SQL helper bound to this class's connection. */
    protected DatabaseUtils db;

    /** Creates tagged data and deletes it after each test. */
    protected TestDataBuilder testData;

    /** Table repositories on this class's connection: tests use these instead of writing SQL. */
    protected CustomerRepository customerRepository;
    protected AddressRepository addressRepository;
    protected ProductRepository productRepository;
    protected OrderRepository orderRepository;
    protected OrderItemRepository orderItemRepository;

    // ------------------------------------------------------------------
    // Suite level
    // ------------------------------------------------------------------

    /**
     * Checks the environment once before any test runs. If a precondition fails, every test is
     * skipped with one clear reason instead of failing in confusing ways.
     */
    @BeforeSuite(alwaysRun = true)
    public void verifyDatabasePreconditions() {
        log("Run id " + TestDataBuilder.RUN_ID + ", connecting with " + DatabaseConfig.get());
        try (Connection suiteConnection = DatabaseConnection.getConnection()) {
            DatabaseUtils suiteDb = new DatabaseUtils(suiteConnection);

            DatabaseMetaData meta = suiteDb.getMetaData();
            String version = meta.getDatabaseProductVersion();
            if (!isSupportedVersion(meta, version)) {
                throw new SkipException("MySQL " + MIN_VERSION_TEXT + " or later is required so CHECK "
                        + "constraints are enforced. Found " + version);
            }

            // Strict mode makes MySQL REJECT bad values. Without it, MySQL silently truncates or
            // converts them with only a warning, and negative tests would give wrong results.
            String sqlMode = String.valueOf(suiteDb.querySingleValue("SELECT @@SESSION.sql_mode"));
            if (!sqlMode.contains("STRICT_TRANS_TABLES") && !sqlMode.contains("STRICT_ALL_TABLES")) {
                throw new SkipException("MySQL is not in strict SQL mode (sql_mode=" + sqlMode + "). "
                        + "Constraint tests would be unreliable.");
            }

            long seedCustomers = suiteDb.countRows("customers");
            if (seedCustomers == 0) {
                throw new SkipException("retail_qa has no customers. Load the seed data from "
                        + "sql/retail_qa_schema.sql first.");
            }

            int swept = TestDataBuilder.sweepTaggedData(suiteDb);
            log("Preconditions OK: MySQL " + version + ", strict mode on, " + seedCustomers
                    + " customers present. Leftover test rows removed: " + swept);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read database metadata", e);
        }
    }

    @AfterSuite(alwaysRun = true)
    public void sweepTestDataAfterSuite() {
        try (Connection suiteConnection = DatabaseConnection.getConnection()) {
            int swept = TestDataBuilder.sweepTaggedData(new DatabaseUtils(suiteConnection));
            log("Final sweep removed " + swept + " leftover test rows");
        } catch (Exception e) {
            log("Warning: final sweep failed: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Class level
    // ------------------------------------------------------------------

    @BeforeClass(alwaysRun = true)
    public void openClassConnection() {
        connection = DatabaseConnection.getConnection();
        db = new DatabaseUtils(connection);
        Repositories repos = new Repositories(db);
        customerRepository = repos.customers();
        addressRepository = repos.addresses();
        productRepository = repos.products();
        orderRepository = repos.orders();
        orderItemRepository = repos.orderItems();
        testData = new TestDataBuilder(repos);
    }

    @AfterClass(alwaysRun = true)
    public void closeClassConnection() {
        DatabaseConnection.closeQuietly(connection);
    }

    // ------------------------------------------------------------------
    // Method level
    // ------------------------------------------------------------------

    @BeforeMethod(alwaysRun = true)
    public void ensureCleanStateBeforeTest() {
        if (db.isInTransaction()) {
            db.rollback();
        }
    }

    /**
     * Runs after every test, passed or failed. A transaction left open by a failing test is rolled
     * back first, then all rows the test created are deleted.
     */
    @AfterMethod(alwaysRun = true)
    public void cleanUpAfterTest(ITestResult result) {
        if (db == null) {
            return;
        }
        if (db.isInTransaction()) {
            db.rollback();
        }
        int tracked = testData.trackedRowCount();
        if (tracked > 0) {
            int deleted = testData.cleanup();
            log(result.getMethod().getMethodName() + ": cleanup deleted " + deleted + " row(s)");
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /**
     * Asserts that MySQL rejects an operation with the expected error code, for example 1062
     * duplicate entry, 1048 NULL in a NOT NULL column, 1452 foreign key violation.
     *
     * <p>Checking the code (not just "an exception happened") proves the database rejected the data
     * for the RIGHT reason: a typo in the SQL would raise a different error and fail the test.
     *
     * @return the exception, for further checks on its message
     */
    protected static DatabaseException assertRejectedWith(int expectedErrorCode, Assert.ThrowingRunnable action,
                                                          String scenario) {
        DatabaseException error = Assert.expectThrows(DatabaseException.class, action);
        Assert.assertEquals(error.getErrorCode(), expectedErrorCode,
                scenario + ": expected MySQL error " + expectedErrorCode + " but got " + error.getErrorCode()
                        + " (" + error.getMessage() + ")");
        log(scenario + ": rejected as expected with MySQL error " + error.getErrorCode());
        return error;
    }

    protected static void log(String message) {
        System.out.println("[BaseTest] " + message);
    }

    private static boolean isSupportedVersion(DatabaseMetaData meta, String version) throws SQLException {
        int major = meta.getDatabaseMajorVersion();
        int minor = meta.getDatabaseMinorVersion();
        if (major != MIN_MAJOR || minor != MIN_MINOR) {
            return major > MIN_MAJOR || (major == MIN_MAJOR && minor > MIN_MINOR);
        }
        // 8.0.x: need patch level 16 or later
        String[] parts = version.split("[.-]");
        int patch = parts.length > 2 ? Integer.parseInt(parts[2].replaceAll("\\D.*", "")) : 0;
        return patch >= 16;
    }
}
