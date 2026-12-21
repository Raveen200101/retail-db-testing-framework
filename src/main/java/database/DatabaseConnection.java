package database;

import config.DatabaseConfig;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Opens, validates and closes JDBC connections to MySQL.
 *
 * <p>Every call to {@link #getConnection()} returns a NEW connection. The caller owns it and must
 * close it, ideally with try-with-resources or {@link #closeQuietly(Connection)}. Test classes will
 * normally open one connection per class (in {@code @BeforeClass}) and close it in {@code @AfterClass}.
 */
public final class DatabaseConnection {

    /** Seconds to wait for the server to answer a validation check. */
    private static final int VALIDATION_TIMEOUT_SECONDS = 5;

    private static volatile boolean driverLoaded;

    private DatabaseConnection() {
        // static helper class, no instances
    }

    /**
     * Opens a new connection to the configured database.
     *
     * @throws DatabaseException if MySQL refuses the connection (wrong password, server down,
     *                           unknown database, ...). The password is never part of the message.
     */
    public static Connection getConnection() {
        DatabaseConfig config = DatabaseConfig.get();
        loadDriver(config.getDriver());
        try {
            return DriverManager.getConnection(config.getUrl(), config.getUsername(), config.getPassword());
        } catch (SQLException e) {
            throw new DatabaseException("Could not connect using " + config, null, e);
        }
    }

    /**
     * Returns true when the connection is open and the server answers within the timeout.
     * Uses JDBC's {@link Connection#isValid(int)}, which sends a lightweight ping to MySQL.
     */
    public static boolean isConnectionValid(Connection connection) {
        if (connection == null) {
            return false;
        }
        try {
            return !connection.isClosed() && connection.isValid(VALIDATION_TIMEOUT_SECONDS);
        } catch (SQLException e) {
            return false;
        }
    }

    /**
     * Closes the connection if it is open. Never throws, so it is safe in teardown methods.
     * If a transaction was left open, it is rolled back first so half-finished work is discarded.
     */
    public static void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            if (!connection.isClosed()) {
                if (!connection.getAutoCommit()) {
                    connection.rollback();
                }
                connection.close();
            }
        } catch (SQLException e) {
            System.err.println("[DatabaseConnection] Warning: problem while closing connection: "
                    + e.getMessage());
        }
    }

    /**
     * Explicitly loads the JDBC driver class named in config.properties.
     * Modern drivers register themselves automatically (JDBC 4 service loading), so this is a
     * safety net and gives a clear error if the mysql-connector-j dependency is missing.
     */
    private static void loadDriver(String driverClassName) {
        if (driverLoaded) {
            return;
        }
        try {
            Class.forName(driverClassName);
            driverLoaded = true;
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("JDBC driver " + driverClassName + " not found. "
                    + "Check the mysql-connector-j dependency in pom.xml.", e);
        }
    }
}
