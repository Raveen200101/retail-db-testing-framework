package repository.jdbc;

import database.DatabaseUtils;
import model.Product;
import repository.ProductRepository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** JDBC implementation of {@link ProductRepository}. All SQL for {@code products} lives here. */
public class JdbcProductRepository extends JdbcRepository<Product> implements ProductRepository {

    private static final String COLUMNS = "product_id, product_name, category, price, stock_quantity, created_at";

    private static final String INSERT =
            "INSERT INTO products (product_name, category, price, stock_quantity) VALUES (?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE products SET product_name = ?, category = ?, price = ?, stock_quantity = ? WHERE product_id = ?";

    public JdbcProductRepository(DatabaseUtils db) {
        super(db, "products", "product_id", COLUMNS);
    }

    @Override
    protected long insert(Product p) {
        return db.executeInsertAndReturnId(INSERT, p.productName(), p.category(), p.price(), p.stockQuantity());
    }

    @Override
    public int update(Product p) {
        return db.executeUpdate(UPDATE, p.productName(), p.category(), p.price(), p.stockQuantity(),
                requireId(p.productId(), "Product"));
    }

    @Override
    public Optional<Product> findByName(String productName) {
        return findOne(selectAll() + " WHERE product_name = ? ORDER BY product_id LIMIT 1", productName);
    }

    @Override
    public List<Product> findByCategory(String category) {
        return findMany(selectAll() + " WHERE category = ? ORDER BY product_id", category);
    }

    @Override
    public int updateStock(long productId, Integer newStockQuantity) {
        return db.executeUpdate("UPDATE products SET stock_quantity = ? WHERE product_id = ?",
                newStockQuantity, productId);
    }

    @Override
    protected Product mapRow(Map<String, Object> row) {
        return new Product(
                toLong(row.get("product_id")),
                (String) row.get("product_name"),
                (String) row.get("category"),
                toBigDecimal(row.get("price")),
                toInteger(row.get("stock_quantity")),
                toLocalDateTime(row.get("created_at")));
    }
}
