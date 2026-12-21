# JDBC integration: how the framework connects to retail_qa

This stage connects the Java/TestNG framework to your existing local MySQL database `retail_qa`
and proves the connection works. It does **not** create, change or delete anything in the database.

## 1. What was found before writing code

| Check | Finding | Action |
|---|---|---|
| Project structure | Fresh IntelliJ Maven project with only a "Hello world" `org/example/Main.java` | Removed the sample. It used Java 25's `IO.println`, which does not compile on JDK 21 and is not part of the framework. |
| Java version | `pom.xml` targeted Java 25, but the installed JDK is Temurin 21 | `pom.xml` now uses `maven.compiler.release=21`. Set IntelliJ's Project SDK to 21 as well (File → Project Structure → Project). |
| Dependencies | None | Added MySQL Connector/J 9.7.0 and TestNG 7.12.0 only. |
| TestNG config | None | Added `testng.xml`. |
| Your schema | 5 tables, `ENGINE` not stated (MySQL 8.4 defaults to InnoDB), foreign keys have no explicit names (MySQL names them `addresses_ibfk_1` and so on) | Used as the expected design in `SchemaMetadataTest`. Database not modified. |
| Earlier draft SQL scripts | `sql/01_schema.sql` from the first blueprint used a different 4-table design and started with `DROP DATABASE retail_qa` | Deleted, so it can never wipe your real database by accident. Your own script is kept as `sql/retail_qa_schema.sql`. |
| Credentials | You chose the `root` user | Works. For a portfolio project, a dedicated least-privilege user is better practice later (only `SELECT/INSERT/UPDATE/DELETE` on `retail_qa`). The password comes only from `DB_PASSWORD`. |

### Schema observations worth testing later (no changes made)

* `products.price >= 0` and `order_items.unit_price >= 0` allow a **zero** price.
* `order_items` has no `UNIQUE (order_id, product_id)`, so the same product can appear twice in one order.
* `order_items.order_id` is `ON DELETE RESTRICT`: an order cannot be deleted while it has items.
* `orders.total_amount` equal to the sum of its items is a **business rule** MySQL cannot enforce with a CHECK. The seed data is consistent, and audit queries will test it.
* `status` uses the collation `utf8mb4_unicode_ci`, which is case-insensitive, so `'pending'` passes the `IN ('PENDING', ...)` check.

## 2. Files

| File | Location | Purpose |
|---|---|---|
| `pom.xml` | project root | Java 21, Connector/J, TestNG, Surefire runs `testng.xml`. |
| `config.properties` | `src/test/resources/` | `db.url`, `db.username`, `db.driver`. **No password.** |
| `DatabaseConfig.java` | `src/main/java/config/` | Loads `config.properties`, reads the password from `DB_PASSWORD`, validates everything, and masks the password in `toString()`. `DB_URL` / `DB_USERNAME` env vars override the file (for CI). |
| `DatabaseConnection.java` | `src/main/java/database/` | Loads the driver, opens connections with `DriverManager`, validates with `Connection.isValid()`, closes safely (`closeQuietly`). |
| `DatabaseUtils.java` | `src/main/java/database/` | `PreparedStatement` helpers: `executeQuery`, `querySingleRow`, `querySingleValue`, `countRows`, `executeUpdate`, `executeInsertAndReturnId`; transactions (`beginTransaction`, `commit`, `rollback`, `runInTransaction`); metadata (`getTableNames`, `getColumns`, `getPrimaryKeyColumns`, `getForeignKeys`). |
| `DatabaseException.java` | `src/main/java/database/` | Unchecked wrapper that keeps the MySQL error code (1062, 1452, 3819 ...) for precise negative tests later. |
| `DatabaseConnectionTest.java` | `src/test/java/tests/` | 7 connection tests (CONN-01..07). |
| `SchemaMetadataTest.java` | `src/test/java/tests/` | Compares live columns, NOT NULL, primary keys, foreign keys and their rules against `retail_qa_schema.sql`, one test per table, and prints the structure. Reports differences; never changes the database. |
| `testng.xml` | project root | Suite with the two test classes. |
| `.gitignore` | project root | Adds `.env`, `config.local.properties`, `*.secret`, `test-output/`. |

### Connection tests

| ID | Checks |
|---|---|
| CONN-01 | A connection is established and `SELECT 1` returns 1 |
| CONN-02 | The `Connection` object is not null |
| CONN-03 | The connection is open and `isValid()` is true |
| CONN-04 | `getCatalog()` and `SELECT DATABASE()` both return `retail_qa` |
| CONN-05 | Exactly the 5 tables exist: addresses, customers, order_items, orders, products |
| CONN-06 | `DatabaseMetaData` is readable: product is MySQL, major version is at least 8 |
| CONN-07 | A separate connection closes: `isClosed()` is true and it is no longer valid |

### Schema tests

| ID | Checks |
|---|---|
| META-01 (x5 tables) | Columns, NOT NULL, AUTO_INCREMENT primary key, foreign keys with `ON DELETE RESTRICT ON UPDATE CASCADE` |
| META-02 (x5 tables) | Each table can be queried through `DatabaseUtils.countRows` |
| META-03 | No tables beyond the expected five |

## 3. Setting the password (once)

In PowerShell:

```powershell
setx DB_PASSWORD "your-mysql-root-password"
```

`setx` saves it for your Windows user. Programs that are already open don't see it, so **close and reopen IntelliJ IDEA and any terminals** afterwards. Check it worked in a new PowerShell window. This prints `True` without showing the password:

```powershell
[bool]$env:DB_PASSWORD
```

## 4. Running the tests

* **IntelliJ IDEA:** right-click `testng.xml` → Run. Or right-click a single test class → Run.
* **Command line**, from the project folder:

```powershell
mvn clean test
```

## 5. Verifying success

* The console ends with `Tests run: 18, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.
* The console shows the MySQL server and driver versions, the five table names, and a structure block per table ending with `Differences: none`.
* The password never appears; the connection is printed as `password=****`.
* TestNG's HTML report is at `target/surefire-reports/index.html`.

If `DB_PASSWORD` is missing, every test is skipped with one clear message telling you how to set it. A wrong password fails with MySQL error 1045 (Access denied).
