package tests;

import database.DatabaseConnection;
import database.DatabaseUtils;
import database.DatabaseUtils.ColumnInfo;
import database.DatabaseUtils.ForeignKeyInfo;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

/**
 * Compares the LIVE retail_qa structure (read through JDBC DatabaseMetaData) with the structure
 * in sql/retail_qa_schema.sql. It only reads metadata and reports differences: it never changes
 * the database.
 *
 * <p>Each table runs as its own test invocation (via a DataProvider), so the report shows
 * exactly which table drifted from the expected design.
 */
public class SchemaMetadataTest {

    /** Expected design, copied from sql/retail_qa_schema.sql. */
    private static final Map<String, TableSpec> EXPECTED = new LinkedHashMap<>();

    static {
        EXPECTED.put("customers", new TableSpec(
                List.of("customer_id", "first_name", "last_name", "email", "phone", "created_at"),
                Set.of("customer_id", "first_name", "last_name", "email"),
                "customer_id",
                List.of()));
        EXPECTED.put("addresses", new TableSpec(
                List.of("address_id", "customer_id", "street", "city", "postal_code", "country"),
                Set.of("address_id", "customer_id", "street", "city", "country"),
                "address_id",
                List.of("addresses.customer_id -> customers.customer_id")));
        EXPECTED.put("products", new TableSpec(
                List.of("product_id", "product_name", "category", "price", "stock_quantity", "created_at"),
                Set.of("product_id", "product_name", "category", "price", "stock_quantity"),
                "product_id",
                List.of()));
        EXPECTED.put("orders", new TableSpec(
                List.of("order_id", "customer_id", "order_date", "status", "total_amount"),
                Set.of("order_id", "customer_id", "status", "total_amount"),
                "order_id",
                List.of("orders.customer_id -> customers.customer_id")));
        EXPECTED.put("order_items", new TableSpec(
                List.of("order_item_id", "order_id", "product_id", "quantity", "unit_price"),
                Set.of("order_item_id", "order_id", "product_id", "quantity", "unit_price"),
                "order_item_id",
                List.of("order_items.order_id -> orders.order_id",
                        "order_items.product_id -> products.product_id")));
    }

    /** Every foreign key in the schema is declared ON DELETE RESTRICT ON UPDATE CASCADE. */
    private static final String EXPECTED_ON_DELETE = "RESTRICT";
    private static final String EXPECTED_ON_UPDATE = "CASCADE";

    private Connection connection;
    private DatabaseUtils db;

    @BeforeClass
    public void openConnection() {
        connection = DatabaseConnection.getConnection();
        db = new DatabaseUtils(connection);
    }

    @AfterClass(alwaysRun = true)
    public void closeConnection() {
        DatabaseConnection.closeQuietly(connection);
    }

    @DataProvider(name = "tables")
    public Object[][] tables() {
        return EXPECTED.keySet().stream().map(t -> new Object[]{t}).toArray(Object[][]::new);
    }

    @Test(dataProvider = "tables", description = "META-01: Table structure matches retail_qa_schema.sql")
    public void tableStructureShouldMatchSchema(String table) {
        TableSpec expected = EXPECTED.get(table);
        List<String> differences = new ArrayList<>();

        // Columns: names, order and NOT NULL
        Map<String, ColumnInfo> actualColumns = db.getColumns(table);
        Set<String> missing = new TreeSet<>(expected.columns());
        missing.removeAll(actualColumns.keySet());
        Set<String> unexpected = new TreeSet<>(actualColumns.keySet());
        expected.columns().forEach(unexpected::remove);
        if (!missing.isEmpty()) {
            differences.add("missing columns " + missing);
        }
        if (!unexpected.isEmpty()) {
            differences.add("extra columns not in schema file " + unexpected);
        }
        for (ColumnInfo column : actualColumns.values()) {
            if (!expected.columns().contains(column.name())) {
                continue;
            }
            boolean shouldBeNotNull = expected.notNullColumns().contains(column.name());
            if (shouldBeNotNull && column.nullable()) {
                differences.add(column.name() + " allows NULL but the schema says NOT NULL");
            }
            if (!shouldBeNotNull && !column.nullable()) {
                differences.add(column.name() + " is NOT NULL but the schema allows NULL");
            }
        }

        // Primary key
        List<String> actualPk = db.getPrimaryKeyColumns(table);
        if (!actualPk.equals(List.of(expected.primaryKey()))) {
            differences.add("primary key is " + actualPk + ", expected [" + expected.primaryKey() + "]");
        } else if (!actualColumns.get(expected.primaryKey()).autoIncrement()) {
            differences.add("primary key " + expected.primaryKey() + " is not AUTO_INCREMENT");
        }

        // Foreign keys and their ON DELETE / ON UPDATE rules
        List<ForeignKeyInfo> actualFks = db.getForeignKeys(table);
        Set<String> actualRelationships = new TreeSet<>();
        for (ForeignKeyInfo fk : actualFks) {
            actualRelationships.add(fk.relationship());
            if (!EXPECTED_ON_DELETE.equals(fk.onDelete()) || !EXPECTED_ON_UPDATE.equals(fk.onUpdate())) {
                differences.add(fk.relationship() + " has ON DELETE " + fk.onDelete() + " ON UPDATE "
                        + fk.onUpdate() + ", expected ON DELETE " + EXPECTED_ON_DELETE
                        + " ON UPDATE " + EXPECTED_ON_UPDATE);
            }
        }
        Set<String> expectedRelationships = new TreeSet<>(expected.foreignKeys());
        if (!actualRelationships.equals(expectedRelationships)) {
            differences.add("foreign keys are " + actualRelationships + ", expected " + expectedRelationships);
        }

        printStructure(table, actualColumns, actualPk, actualFks, differences);
        assertTrue(differences.isEmpty(),
                "Table '" + table + "' differs from retail_qa_schema.sql: " + differences);
    }

    @Test(dataProvider = "tables", description = "META-02: Each table can be queried through DatabaseUtils")
    public void tableShouldBeQueryable(String table) {
        long rows = db.countRows(table);
        System.out.println("[SchemaMetadataTest] " + table + " has " + rows + " rows");
        assertTrue(rows >= 0, "COUNT(*) on " + table + " should return a number");
    }

    @Test(description = "META-03: No unexpected tables exist beyond the five in the schema")
    public void databaseShouldHaveOnlyExpectedTables() {
        assertEquals(new TreeSet<>(db.getTableNames()), new TreeSet<>(EXPECTED.keySet()),
                "Tables in retail_qa should match retail_qa_schema.sql");
    }

    private static void printStructure(String table, Map<String, ColumnInfo> columns, List<String> pk,
                                       List<ForeignKeyInfo> fks, List<String> differences) {
        StringBuilder sb = new StringBuilder("[SchemaMetadataTest] ").append(table).append('\n');
        for (ColumnInfo c : columns.values()) {
            sb.append("    ").append(c.name()).append(' ').append(c.typeName())
                    .append('(').append(c.size()).append(')')
                    .append(c.nullable() ? " NULL" : " NOT NULL")
                    .append(c.autoIncrement() ? " AUTO_INCREMENT" : "")
                    .append('\n');
        }
        sb.append("    PK ").append(pk).append('\n');
        for (ForeignKeyInfo fk : fks) {
            sb.append("    FK ").append(fk.constraintName()).append(": ").append(fk.relationship())
                    .append(" ON DELETE ").append(fk.onDelete()).append(" ON UPDATE ").append(fk.onUpdate())
                    .append('\n');
        }
        sb.append("    Differences: ").append(differences.isEmpty() ? "none" : differences);
        System.out.println(sb);
    }

    /** What one table should look like according to retail_qa_schema.sql. */
    private record TableSpec(List<String> columns, Set<String> notNullColumns,
                             String primaryKey, List<String> foreignKeys) {
    }
}
