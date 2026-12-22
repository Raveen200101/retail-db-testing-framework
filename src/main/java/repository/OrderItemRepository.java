package repository;

import model.OrderItem;

import java.util.List;

/** Data access for the {@code order_items} table. */
public interface OrderItemRepository extends CrudRepository<OrderItem> {

    List<OrderItem> findByOrderId(long orderId);

    List<OrderItem> findByProductId(long productId);

    int deleteByOrderId(long orderId);

    int deleteByProductId(long productId);

    /** Deletes the items of every order that belongs to the customer. */
    int deleteByCustomerId(long customerId);
}
