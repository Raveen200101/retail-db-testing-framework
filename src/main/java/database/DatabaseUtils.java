package database;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reusable SQL helpers for tests. All JDBC work lives here, so test classes stay short and only
 * say WHAT to check.
 *
 * <p>Design choices:
 * <ul>
 *   <li>Every statement is a {@link PreparedStatement}. Values are bound with {@code ?}
 *       placeholders, never concatenated into SQL, which prevents SQL injection and
 *       quoting bugs.</li>
 *   <li>Statements and result sets are closed with try-with-resources. The {@link Connection}
 *       itself belongs to the caller, so several calls can share one connection and one
 *       transaction.</li>
 *   <li>SELECT results are copied into {@code List<Map<column, value>>}, so they stay usable
 *       for assertions after the ResultSet is closed.</li>
 *   <li>Errors become {@link DatabaseException}, which keeps the MySQL error code.</li>
 * </ul>
 */
public class DatabaseUtils {

    private final Connection connection;

    public DatabaseUtils(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "connection must not be null");
    }

    public Connection getConnection() {
        return connection;
    }

    // ------------------------------------------------------------------
    // SELECT
    // ------------------------------------------------------------------

    /**
     * Runs a SELECT and returns every row as an ordered map of column label to value.
     * Example: {@code executeQuery("SELECT * FROM customers WHERE email = ?", "john@example.com")}
     */
    public List<Map<String, Object>> executeQuery(String sql, Object... params) {
        try (PreparedStatement ps = prepare(sql, params);
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            int columnCount = meta.getColumnCount();
            List<Map<String, Object>> rows = new ArrayList<>();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= columnCount; i++) {
                    row.put(meta.getColumnLabel(i), rs.getObject(i));
                }
                rows.add(row);
            }
            return rows;
        } catch (SQLException e) {
            throw new DatabaseException("Query failed", sql, e);
        }
    }

    /** Returns the first row, or null when the query returns no rows. */
    public Map<String, Object> querySingleRow(String sql, Object... params) {
        List<Map<String, Object>> rows = executeQuery(sql, params);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * Returns the first column of the first row, or null when there are no rows.
     * Handy for {@code SELECT COUNT(*)}, {@code SELECT DATABASE()}, {@code SELECT price ...}.
     */
    public Object querySingleValue(String sql, Object... params) {
        try (PreparedStatement ps = prepare(sql, params);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getObject(1) : null;
        } catch (SQLException e) {
            throw new DatabaseException("Query failed", sql, e);
        }
    }

    /**
     * Counts rows in a table, optionally filtered. Table names cannot be bound as parameters
     * in JDBC, so the name is checked against a strict pattern before it is used.
     * Example: {@code countRows("orders", "customer_id = ?", 1)}
     */
    public long countRows(String tableName, String whereClause, Object... params) {
        String sql = "SELECT COUNT(*) FROM " + safeIdentifier(tableName)
                + (whereClause == null || whereClause.isBlank() ? "" : " WHERE " + whereClause);
        Object value = querySingleValue(sql, params);
        return ((Number) value).longValue();
    }

    public long countRows(String tableName) {
        return countRows(tableName, null);
    }

    // ------------------------------------------------------------------
    // INSERT / UPDATE / DELETE
    // ------------------------------------------------------------------

    /** Runs an INSERT, UPDATE or DELETE and returns the number of rows affected. */
    public int executeUpdate(String sql, Object... params) {
        try (PreparedStatement ps = prepare(sql, params)) {
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException("Update failed", sql, e);
        }
    }

    /**
     * Runs an INSERT and returns the AUTO_INCREMENT id MySQL generated for the new row,
     * so the test can find (and later clean up) exactly the row it created.
     */
    public long executeInsertAndReturnId(String sql, Object... params) {
        try (PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, params);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
                throw new IllegalStateException("INSERT did not return a generated key: " + sql);
            }
        } catch (SQLException e) {
            throw new DatabaseException("Insert failed", sql, e);
        }
    }

    // ------------------------------------------------------------------
    // Transactions
    // ------------------------------------------------------------------

    /** Starts a transaction: following statements are not saved until {@link #commit()}. */
    public void beginTransaction() {
        try {
            connection.setAutoCommit(false);
        } catch (SQLException e) {
            throw new DatabaseException("Could not start transaction", null, e);
        }
    }

    /** Saves everything since {@link #beginTransaction()} and returns to auto-commit mode. */
    public void commit() {
        try {
            connection.commit();
            connection.setAutoCommit(true);
        } catch (SQLException e) {
            throw new DatabaseException("Commit failed", null, e);
        }
    }

    /** Discards everything since {@link #beginTransaction()} and returns to auto-commit mode. */
    public void rollback() {
        try {
            connection.rollback();
            connection.setAutoCommit(true);
        } catch (SQLException e) {
            throw new DatabaseException("Rollback failed", null, e);
        }
    }

    public boolean isInTransaction() {
        try {
            return !connection.getAutoCommit();
        } catch (SQLException e) {
            throw new DatabaseException("Could not read auto-commit state", null, e);
        }
    }

    /**
     * Runs several statements as one unit: commits if all succeed, rolls back if any throws.
     * This is what "atomic" means: all of it happens, or none of it does.
     */
    public void runInTransaction(Runnable work) {
        beginTransaction();
        try {
            work.run();
            commit();
        } catch (RuntimeException e) {
            rollback();
            throw e;
        }
    }

    // ------------------------------------------------------------------
    // Metadata (structure of the database, read through JDBC DatabaseMetaData)
    // ------------------------------------------------------------------

    /** Name of the database (schema) this connection is using, e.g. "retail_qa". */
    public String getCurrentDatabaseName() {
        try {
            return connection.getCatalog();
        } catch (SQLException e) {
            throw new DatabaseException("Could not read current database name", null, e);
        }
    }

    public DatabaseMetaData getMetaData() {
        try {
            return connection.getMetaData();
        } catch (SQLException e) {
            throw new DatabaseException("Could not read database metadata", null, e);
        }
    }

    /** Base tables (not views) in the current database, lower-case, in name order. */
    public List<String> getTableNames() {
        List<String> tables = new ArrayList<>();
        try (ResultSet rs = getMetaData().getTables(getCurrentDatabaseName(), null, "%", new String[]{"TABLE"})) {
            while (rs.next()) {
                tables.add(rs.getString("TABLE_NAME").toLowerCase());
            }
        } catch (SQLException e) {
            throw new DatabaseException("Could not list tables", null, e);
        }
        tables.sort(String::compareTo);
        return tables;
    }

    /** Column name to column details (type, size, nullable), in table order. */
    public Map<String, ColumnInfo> getColumns(String tableName) {
        Map<String, ColumnInfo> columns = new LinkedHashMap<>();
        try (ResultSet rs = getMetaData().getColumns(getCurrentDatabaseName(), null, tableName, "%")) {
            while (rs.next()) {
                String name = rs.getString("COLUMN_NAME").toLowerCase();
                columns.put(name, new ColumnInfo(
                        name,
                        rs.getString("TYPE_NAME"),
                        rs.getInt("COLUMN_SIZE"),
                        rs.getInt("NULLABLE") == DatabaseMetaData.columnNullable,
                        "YES".equalsIgnoreCase(rs.getString("IS_AUTOINCREMENT"))));
            }
        } catch (SQLException e) {
            throw new DatabaseException("Could not read columns of " + tableName, null, e);
        }
        return columns;
    }

    /** Primary key column names of a table, in key order. */
    public List<String> getPrimaryKeyColumns(String tableName) {
        List<String> keyColumns = new ArrayList<>();
        try (ResultSet rs = getMetaData().getPrimaryKeys(getCurrentDatabaseName(), null, tableName)) {
            while (rs.next()) {
                keyColumns.add(rs.getString("COLUMN_NAME").toLowerCase());
            }
        } catch (SQLException e) {
            throw new DatabaseException("Could not read primary key of " + tableName, null, e);
        }
        return keyColumns;
    }

    /** Foreign keys declared on a table (the "child" side of each relationship). */
    public List<ForeignKeyInfo> getForeignKeys(String tableName) {
        List<ForeignKeyInfo> foreignKeys = new ArrayList<>();
        try (ResultSet rs = getMetaData().getImportedKeys(getCurrentDatabaseName(), null, tableName)) {
            while (rs.next()) {
                foreignKeys.add(new ForeignKeyInfo(
                        rs.getString("FK_NAME"),
                        rs.getString("FKTABLE_NAME").toLowerCase(),
                        rs.getString("FKCOLUMN_NAME").toLowerCase(),
                        rs.getString("PKTABLE_NAME").toLowerCase(),
                        rs.getString("PKCOLUMN_NAME").toLowerCase(),
                        ruleName(rs.getShort("DELETE_RULE")),
                        ruleName(rs.getShort("UPDATE_RULE"))));
            }
        } catch (SQLException e) {
            throw new DatabaseException("Could not read foreign keys of " + tableName, null, e);
        }
        return foreignKeys;
    }

    /** One column as reported by DatabaseMetaData. */
    public record ColumnInfo(String name, String typeName, int size, boolean nullable, boolean autoIncrement) {
    }

    /** One foreign key: childTable.childColumn references parentTable.parentColumn. */
    public record ForeignKeyInfo(String constraintName, String childTable, String childColumn,
                                 String parentTable, String parentColumn,
                                 String onDelete, String onUpdate) {
        /** Short form used for comparisons, e.g. "orders.customer_id -> customers.customer_id". */
        public String relationship() {
            return childTable + "." + childColumn + " -> " + parentTable + "." + parentColumn;
        }
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private PreparedStatement prepare(String sql, Object... params) throws SQLException {
        PreparedStatement ps = connection.prepareStatement(sql);
        try {
            bind(ps, params);
            return ps;
        } catch (SQLException e) {
            ps.close();
            throw e;
        }
    }

    private static void bind(PreparedStatement ps, Object... params) throws SQLException {
        if (params == null) {
            return;
        }
        for (int i = 0; i < params.length; i++) {
            ps.setObject(i + 1, params[i]);
        }
    }

    /** Allows only letters, digits and underscores, so a table name can't smuggle in SQL. */
    private static String safeIdentifier(String identifier) {
        if (identifier == null || !identifier.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new IllegalArgumentException("Not a valid table name: " + identifier);
        }
        return "`" + identifier + "`";
    }

    private static String ruleName(short rule) {
        return switch (rule) {
            case DatabaseMetaData.importedKeyCascade -> "CASCADE";
            case DatabaseMetaData.importedKeyRestrict -> "RESTRICT";
            case DatabaseMetaData.importedKeySetNull -> "SET NULL";
            case DatabaseMetaData.importedKeyNoAction -> "NO ACTION";
            case DatabaseMetaData.importedKeySetDefault -> "SET DEFAULT";
            default -> "UNKNOWN(" + rule + ")";
        };
    }
}
