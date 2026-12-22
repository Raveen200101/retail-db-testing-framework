package repository.jdbc;

import database.DatabaseUtils;
import model.OrderItem;
import repository.OrderItemRepository;

import java.util.List;
import java.util.Map;

/** JDBC implementation of {@link OrderItemRepository}. All SQL for {@code order_items} lives here. */
public class JdbcOrderItemRepository extends JdbcRepository<OrderItem> implements OrderItemRepository {

    private static final String COLUMNS = "order_item_id, order_id, product_id, quantity, unit_price";

    private static final String INSERT =
            "INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE order_items SET order_id = ?, product_id = ?, quantity = ?, unit_price = ? "
                    + "WHERE order_item_id = ?";

    public JdbcOrderItemRepository(DatabaseUtils db) {
        super(db, "order_items", "order_item_id", COLUMNS);
    }

    @Override
    protected long insert(OrderItem i) {
        return db.executeInsertAndReturnId(INSERT, i.orderId(), i.productId(), i.quantity(), i.unitPrice());
    }

    @Override
    public int update(OrderItem i) {
        return db.executeUpdate(UPDATE, i.orderId(), i.productId(), i.quantity(), i.unitPrice(),
                requireId(i.orderItemId(), "OrderItem"));
    }

    @Override
    public List<OrderItem> findByOrderId(long orderId) {
        return findMany(selectAll() + " WHERE order_id = ? ORDER BY order_item_id", orderId);
    }

    @Override
    public List<OrderItem> findByProductId(long productId) {
        return findMany(selectAll() + " WHERE product_id = ? ORDER BY order_item_id", productId);
    }

    @Override
    public int deleteByOrderId(long orderId) {
        return db.executeUpdate("DELETE FROM order_items WHERE order_id = ?", orderId);
    }

    @Override
    public int deleteByProductId(long productId) {
        return db.executeUpdate("DELETE FROM order_items WHERE product_id = ?", productId);
    }

    @Override
    public int deleteByCustomerId(long customerId) {
        return db.executeUpdate("DELETE oi FROM order_items oi JOIN orders o ON o.order_id = oi.order_id "
                + "WHERE o.customer_id = ?", customerId);
    }

    @Override
    protected OrderItem mapRow(Map<String, Object> row) {
        return new OrderItem(
                toLong(row.get("order_item_id")),
                toLong(row.get("order_id")),
                toLong(row.get("product_id")),
                toInteger(row.get("quantity")),
                toBigDecimal(row.get("unit_price")));
    }
}
