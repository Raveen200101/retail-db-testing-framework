package database;

import java.sql.SQLException;

/**
 * Unchecked wrapper for {@link SQLException}.
 *
 * <p>It keeps the two values database tests care most about:
 * <ul>
 *   <li>{@code sqlState}: the standard 5-character SQL error class (for example 23000 = integrity
 *       constraint violation).</li>
 *   <li>{@code errorCode}: MySQL's own error number, for example 1062 duplicate key,
 *       1452 foreign key violation, 3819 CHECK constraint violation, 1048 NULL in a NOT NULL column.</li>
 * </ul>
 * Negative tests later assert on these codes, which proves the database rejected the data for
 * the <em>right</em> reason, not just that "some exception happened".
 *
 * <p>It also records the SQL that failed (with {@code ?} placeholders, never the bound values,
 * so test data and secrets do not leak into logs).
 */
public class DatabaseException extends RuntimeException {

    private final String sql;
    private final String sqlState;
    private final int errorCode;

    public DatabaseException(String message, String sql, SQLException cause) {
        super(message + " [MySQL error " + cause.getErrorCode() + ", SQLState " + cause.getSQLState()
                + "]: " + cause.getMessage(), cause);
        this.sql = sql;
        this.sqlState = cause.getSQLState();
        this.errorCode = cause.getErrorCode();
    }

    /** The statement that failed, with ? placeholders. May be null for connection errors. */
    public String getSql() {
        return sql;
    }

    public String getSqlState() {
        return sqlState;
    }

    /** MySQL vendor error code, e.g. 1062, 1452, 3819, 1048. */
    public int getErrorCode() {
        return errorCode;
    }
}
