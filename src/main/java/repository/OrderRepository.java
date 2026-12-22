package repository;

import model.Order;

import java.math.BigDecimal;
import java.util.List;

/** Data access for the {@code orders} table. */
public interface OrderRepository extends CrudRepository<Order> {

    List<Order> findByCustomerId(long customerId);

    List<Order> findByStatus(String status);

    /** Changes only the status. An unknown status is sent to MySQL as it is (the CHECK decides). */
    int updateStatus(long orderId, String newStatus);

    /**
     * Sum of quantity x unit_price over the order's items, calculated by MySQL, or zero when the order
     * has no items. Compare it with {@link model.Order#totalAmount()} to test the order-total business rule.
     */
    BigDecimal calculateItemsTotal(long orderId);

    /** Deletes all orders of a customer. Their items must be deleted first (ON DELETE RESTRICT). */
    int deleteByCustomerId(long customerId);
}
