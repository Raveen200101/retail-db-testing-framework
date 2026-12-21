package tests;

import config.DatabaseConfig;
import database.DatabaseConnection;
import database.DatabaseUtils;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/**
 * Verifies that the framework can connect to the local retail_qa database through JDBC.
 * These tests only READ: they never insert, change or delete data.
 *
 * <p>Run: right-click this class (or testng.xml) in IntelliJ and choose Run, or {@code mvn clean test}.
 */
public class DatabaseConnectionTest {

    private static final String EXPECTED_DATABASE = "retail_qa";
    private static final List<String> EXPECTED_TABLES =
            List.of("addresses", "customers", "order_items", "orders", "products");

    /** One shared connection for the read-only checks in this class. */
    private Connection connection;
    private DatabaseUtils db;

    @BeforeClass
    public void openConnection() {
        System.out.println("[DatabaseConnectionTest] Connecting with " + DatabaseConfig.get());
        connection = DatabaseConnection.getConnection();
        db = new DatabaseUtils(connection);
    }

    @AfterClass(alwaysRun = true)
    public void closeConnection() {
        DatabaseConnection.closeQuietly(connection);
    }

    @Test(priority = 1, description = "CONN-01: A connection to MySQL can be established and runs a query")
    public void shouldConnectToDatabaseSuccessfully() {
        Object result = db.querySingleValue("SELECT 1");
        assertEquals(((Number) result).intValue(), 1,
                "SELECT 1 should return 1 when the connection works");
    }

    @Test(priority = 2, description = "CONN-02: The JDBC Connection object is not null")
    public void connectionShouldNotBeNull() {
        assertNotNull(connection, "DatabaseConnection.getConnection() returned null");
    }

    @Test(priority = 3, description = "CONN-03: The connection is open and valid")
    public void connectionShouldBeValid() throws SQLException {
        assertFalse(connection.isClosed(), "Connection should be open");
        assertTrue(DatabaseConnection.isConnectionValid(connection),
                "Connection.isValid() should be true: MySQL did not answer the validation ping");
    }

    @Test(priority = 4, description = "CONN-04: The connected database is retail_qa")
    public void connectedDatabaseShouldBeRetailQa() {
        assertEquals(db.getCurrentDatabaseName(), EXPECTED_DATABASE,
                "JDBC catalog should be the database named in db.url");
        assertEquals(db.querySingleValue("SELECT DATABASE()"), EXPECTED_DATABASE,
                "MySQL's SELECT DATABASE() should report the same database");
    }

    @Test(priority = 5, description = "CONN-05: All five expected tables exist")
    public void allExpectedTablesShouldExist() {
        List<String> actualTables = db.getTableNames();
        System.out.println("[DatabaseConnectionTest] Tables found: " + actualTables);
        for (String table : EXPECTED_TABLES) {
            assertTrue(actualTables.contains(table), "Missing expected table: " + table
                    + ". Tables found: " + actualTables);
        }
        assertEquals(actualTables.size(), EXPECTED_TABLES.size(),
                "retail_qa should contain exactly the 5 expected tables. Found: " + actualTables);
    }

    @Test(priority = 6, description = "CONN-06: Database metadata can be retrieved")
    public void databaseMetadataShouldBeRetrievable() throws SQLException {
        DatabaseMetaData meta = db.getMetaData();
        assertNotNull(meta, "DatabaseMetaData should not be null");

        String product = meta.getDatabaseProductName();
        String version = meta.getDatabaseProductVersion();
        String driver = meta.getDriverName() + " " + meta.getDriverVersion();
        System.out.println("[DatabaseConnectionTest] Server: " + product + " " + version + " | Driver: " + driver);

        assertEquals(product, "MySQL", "Database product should be MySQL");
        assertTrue(meta.getDatabaseMajorVersion() >= 8,
                "MySQL 8.x or later is required (CHECK constraints need 8.0.16+). Found: " + version);
        assertNotNull(meta.getDriverName(), "Driver name should be available");
    }

    @Test(priority = 7, description = "CONN-07: A connection closes successfully")
    public void connectionShouldCloseSuccessfully() throws SQLException {
        // Uses its own connection, so closing it does not affect the shared one.
        Connection separate = DatabaseConnection.getConnection();
        assertTrue(DatabaseConnection.isConnectionValid(separate), "New connection should start valid");

        DatabaseConnection.closeQuietly(separate);

        assertTrue(separate.isClosed(), "Connection should report isClosed() == true after closing");
        assertFalse(DatabaseConnection.isConnectionValid(separate), "A closed connection must not be valid");
    }
}
