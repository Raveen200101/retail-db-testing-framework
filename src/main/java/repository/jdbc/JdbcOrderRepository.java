package repository.jdbc;

import database.DatabaseUtils;
import model.Order;
import repository.OrderRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** JDBC implementation of {@link OrderRepository}. All SQL for {@code orders} lives here. */
public class JdbcOrderRepository extends JdbcRepository<Order> implements OrderRepository {

    private static final String COLUMNS = "order_id, customer_id, order_date, status, total_amount";

    private static final String INSERT =
            "INSERT INTO orders (customer_id, status, total_amount) VALUES (?, ?, ?)";

    private static final String UPDATE =
            "UPDATE orders SET customer_id = ?, status = ?, total_amount = ? WHERE order_id = ?";

    public JdbcOrderRepository(DatabaseUtils db) {
        super(db, "orders", "order_id", COLUMNS);
    }

    @Override
    protected long insert(Order o) {
        return db.executeInsertAndReturnId(INSERT, o.customerId(), o.status(), o.totalAmount());
    }

    @Override
    public int update(Order o) {
        return db.executeUpdate(UPDATE, o.customerId(), o.status(), o.totalAmount(),
                requireId(o.orderId(), "Order"));
    }

    @Override
    public List<Order> findByCustomerId(long customerId) {
        return findMany(selectAll() + " WHERE customer_id = ? ORDER BY order_id", customerId);
    }

    @Override
    public List<Order> findByStatus(String status) {
        return findMany(selectAll() + " WHERE status = ? ORDER BY order_id", status);
    }

    @Override
    public int updateStatus(long orderId, String newStatus) {
        return db.executeUpdate("UPDATE orders SET status = ? WHERE order_id = ?", newStatus, orderId);
    }

    @Override
    public BigDecimal calculateItemsTotal(long orderId) {
        Object sum = db.querySingleValue(
                "SELECT COALESCE(SUM(quantity * unit_price), 0) FROM order_items WHERE order_id = ?", orderId);
        return toBigDecimal(sum);
    }

    @Override
    public int deleteByCustomerId(long customerId) {
        return db.executeUpdate("DELETE FROM orders WHERE customer_id = ?", customerId);
    }

    @Override
    protected Order mapRow(Map<String, Object> row) {
        return new Order(
                toLong(row.get("order_id")),
                toLong(row.get("customer_id")),
                toLocalDateTime(row.get("order_date")),
                (String) row.get("status"),
                toBigDecimal(row.get("total_amount")));
    }
}
