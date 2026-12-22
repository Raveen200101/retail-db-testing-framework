package repository;

import java.util.List;
import java.util.Optional;

/**
 * Operations every table repository offers. {@code T} is the model record, for example
 * {@link model.Customer}.
 *
 * <p>Repositories are a thin layer over real SQL. They never validate or "fix" data: if a test saves
 * a customer with a null email, the INSERT is sent to MySQL as it is, and MySQL's own constraint
 * decides. Constraint violations surface as {@link database.DatabaseException} with the MySQL error
 * code, so negative tests can assert on the exact reason.
 */
public interface CrudRepository<T> {

    /**
     * Inserts the row and returns it as MySQL stored it, re-read from the table, so the returned
     * object includes the generated id and any column defaults (for example {@code created_at}).
     */
    T save(T entity);

    Optional<T> findById(long id);

    /** All rows, ordered by primary key. */
    List<T> findAll();

    /** Updates every non-key column of the row with the entity's id. Returns rows affected (0 or 1). */
    int update(T entity);

    /** Returns rows affected (0 or 1). */
    int deleteById(long id);

    boolean existsById(long id);

    long count();
}
