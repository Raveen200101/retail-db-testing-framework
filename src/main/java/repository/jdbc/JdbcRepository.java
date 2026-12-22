package repository.jdbc;

import database.DatabaseUtils;
import repository.CrudRepository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Shared JDBC code for the table repositories. Subclasses supply the table name, the column list,
 * the INSERT/UPDATE statements and how to turn one result row into a model record.
 *
 * <p>All SQL runs through {@link DatabaseUtils}, so it uses PreparedStatement with {@code ?}
 * placeholders and the caller's connection. That means repository calls take part in whatever
 * transaction the test has started.
 *
 * <p>Table and column names here are fixed constants written in code, never user input, so building
 * them into the SQL string is safe. Values always go through placeholders.
 */
abstract class JdbcRepository<T> implements CrudRepository<T> {

    protected final DatabaseUtils db;
    private final String table;
    private final String idColumn;
    private final String selectAll;

    /**
     * @param columns every column, primary key first, in the order {@link #mapRow} expects
     */
    protected JdbcRepository(DatabaseUtils db, String table, String idColumn, String columns) {
        this.db = db;
        this.table = table;
        this.idColumn = idColumn;
        this.selectAll = "SELECT " + columns + " FROM " + table;
    }

    /** Converts one row (column label to value) into the model record. */
    protected abstract T mapRow(Map<String, Object> row);

    /** Runs the INSERT for a new entity and returns the generated id. */
    protected abstract long insert(T entity);

    // ------------------------------------------------------------------
    // CrudRepository
    // ------------------------------------------------------------------

    @Override
    public T save(T entity) {
        long id = insert(entity);
        return findById(id).orElseThrow(() ->
                new IllegalStateException(table + " row " + id + " was inserted but could not be read back"));
    }

    @Override
    public Optional<T> findById(long id) {
        return findOne(selectAll + " WHERE " + idColumn + " = ?", id);
    }

    @Override
    public List<T> findAll() {
        return findMany(selectAll + " ORDER BY " + idColumn);
    }

    @Override
    public int deleteById(long id) {
        return db.executeUpdate("DELETE FROM " + table + " WHERE " + idColumn + " = ?", id);
    }

    @Override
    public boolean existsById(long id) {
        return db.countRows(table, idColumn + " = ?", id) > 0;
    }

    @Override
    public long count() {
        return db.countRows(table);
    }

    // ------------------------------------------------------------------
    // Helpers for subclasses
    // ------------------------------------------------------------------

    /** SELECT of all columns, for building finder queries: {@code selectAll() + " WHERE ..."} */
    protected String selectAll() {
        return selectAll;
    }

    protected Optional<T> findOne(String sql, Object... params) {
        Map<String, Object> row = db.querySingleRow(sql, params);
        return row == null ? Optional.empty() : Optional.of(mapRow(row));
    }

    protected List<T> findMany(String sql, Object... params) {
        return db.executeQuery(sql, params).stream().map(this::mapRow).toList();
    }

    /** Ids are INT in MySQL; this accepts any number type and returns a Long (or null). */
    protected static Long toLong(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    protected static Integer toInteger(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }

    protected static BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof BigDecimal bd ? bd : new BigDecimal(value.toString());
    }

    /** MySQL TIMESTAMP may arrive as java.sql.Timestamp or LocalDateTime depending on the driver. */
    protected static LocalDateTime toLocalDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDateTime ldt) {
            return ldt;
        }
        if (value instanceof Timestamp ts) {
            return ts.toLocalDateTime();
        }
        throw new IllegalArgumentException("Unexpected date/time type: " + value.getClass().getName());
    }

    /** Fails fast when update() is called on an entity that was never saved. */
    protected static long requireId(Long id, String what) {
        if (id == null) {
            throw new IllegalArgumentException(what + " has no id: save it before updating it");
        }
        return id;
    }
}
