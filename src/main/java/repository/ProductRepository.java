package repository;

import model.Product;

import java.util.List;
import java.util.Optional;

/** Data access for the {@code products} table. */
public interface ProductRepository extends CrudRepository<Product> {

    Optional<Product> findByName(String productName);

    List<Product> findByCategory(String category);

    /** Sets stock_quantity directly. A negative value is sent to MySQL as it is (the CHECK decides). */
    int updateStock(long productId, Integer newStockQuantity);
}
