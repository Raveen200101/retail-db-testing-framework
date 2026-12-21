# Base layer: BaseTest, TestDataBuilder and cleanup

Every test class that creates data extends `BaseTest` and uses `TestDataBuilder`. Together they make
tests **repeatable**: you can run the suite any number of times and the database ends exactly as it
started.

## Files

| File | Location | Purpose |
|---|---|---|
| `BaseTest.java` | `src/main/java/base/` | TestNG lifecycle shared by all test classes (see below). |
| `TestDataBuilder.java` | `src/main/java/utils/` | Creates unique, tagged rows, remembers their IDs and deletes them after each test. |
| `BaseLayerTest.java` | `src/test/java/tests/` | Proves the base layer works (BASE-01 to BASE-05). |
| `pom.xml` | project root | TestNG moved from `test` scope to compile scope, because `BaseTest` lives in `src/main/java` and uses TestNG annotations. |
| `testng.xml` | project root | New `<test>` block for `BaseLayerTest`. |

## The TestNG lifecycle in BaseTest

| Annotation | Runs | What it does |
|---|---|---|
| `@BeforeSuite` | once per run | Connects and checks preconditions: MySQL 8.0.16 or later (CHECK constraints enforced), **strict SQL mode** on, seed data present. Then sweeps leftover tagged rows from any crashed run. If a check fails, every test is skipped with one clear reason. |
| `@BeforeClass` | once per test class | Opens the class's connection and creates `db` (`DatabaseUtils`) and `testData` (`TestDataBuilder`). |
| `@BeforeMethod` | before every test | Makes sure no transaction is left open. |
| `@AfterMethod` | after every test, pass or fail | Rolls back any open transaction, then deletes the rows the test created. |
| `@AfterClass` | once per test class | Closes the connection. |
| `@AfterSuite` | once per run | Final sweep of tagged rows. |

**Why strict mode matters:** without it, MySQL accepts bad values (for example a too-long name) by
silently cutting them and raising only a warning. Negative tests would then pass or fail for the
wrong reason.

## How test data is recognised and cleaned

| Table | How a test row is tagged |
|---|---|
| customers | email `qa_auto_<runId>_<n>@retailqa.test`, first name `QA_AUTO` |
| products | name starting with `QA_AUTO_` |
| addresses, orders | belong to a tagged customer |
| order_items | belong to an order of a tagged customer, or point to a tagged product |

`runId` is the start time of the run (for example `20261221130606`), so no two runs ever create the
same email.

**Cleanup order is children first.** All foreign keys are `ON DELETE RESTRICT`, so MySQL refuses to
delete a customer that still has orders or addresses. Cleanup deletes order items, then orders and
addresses, then customers and products.

**Seed data is never touched.** Cleanup deletes only tracked IDs, and the sweep only matches the tag
patterns above. Your 4 customers, 5 addresses, 5 products, 4 orders and 6 order items stay as they are.

**One rule for later tests:** an order created by a test must belong to a customer created by the
test, never to a seed customer. That way the sweep can always find it.

## Using it in a test class

```java
public class CustomerTests extends BaseTest {

    @Test
    public void shouldStoreCustomer() {
        long id = testData.createCustomer();          // inserted, tracked, tagged
        Map<String, Object> row = db.querySingleRow(
                "SELECT email FROM customers WHERE customer_id = ?", id);
        assertNotNull(row);
    }                                                  // @AfterMethod deletes the row
}
```

## Verified on 21 Dec 2026

* `mvn clean test` run twice in a row: **23 tests, 0 failures, 0 skipped**, BUILD SUCCESS both times.
* Row counts after both runs: customers 4, addresses 5, products 5, orders 4, order_items 6 (same as the seed data), and 0 tagged rows.
* Crash simulation: a tagged customer inserted by hand before a run was removed by the `@BeforeSuite` sweep ("Leftover test rows removed: 1").
