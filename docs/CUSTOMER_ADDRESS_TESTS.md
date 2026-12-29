# Customer and address tests

31 test methods (65 executions with DataProvider rows) for the `customers` and `addresses` tables.
Negative tests assert the **exact MySQL error code**, which proves the database rejected the data for
the right reason.

| Code | Meaning |
|---|---|
| 1048 | Column cannot be null (NOT NULL) |
| 1062 | Duplicate entry (UNIQUE) |
| 1406 | Data too long for column (strict mode) |
| 1451 | Cannot delete a parent row: child rows exist (FK ON DELETE RESTRICT) |
| 1452 | Foreign key fails: parent row does not exist |

## Files

| File | Location | Purpose |
|---|---|---|
| `CustomerDataProvider.java` | `src/test/java/dataproviders/` | Valid, NULL, too-long, max-length, duplicate-email and schema-gap datasets |
| `AddressDataProvider.java` | `src/test/java/dataproviders/` | Valid, NULL, too-long, max-length and missing-customer datasets |
| `CustomerTests.java` | `src/test/java/tests/` | CUS-01 to CUS-17 |
| `AddressTests.java` | `src/test/java/tests/` | ADR-01 to ADR-14 |
| `BaseTest.java` | `src/main/java/base/` | New helper `assertRejectedWith(errorCode, action, scenario)` |
| `testng.xml` | project root | New `<test>` block "Customer and address tests" |

## Customer tests

| ID | Scenario | Type | Data rows |
|---|---|---|---|
| CUS-01 | Valid customer stored with exactly the values sent (incl. apostrophe, Sinhala, no phone) | Positive | 6 |
| CUS-02 | Retrieve by id and by email returns identical values | Positive | |
| CUS-03 | Seed customer Sarah retrievable with expected values | Positive | |
| CUS-04 | `created_at` filled automatically, within the last minute | Positive | |
| CUS-05 | `phone` optional, stored as real SQL NULL | Positive | |
| CUS-06 | Values exactly at the column limit accepted (100/100/150/20, and 1 char) | Boundary | 5 |
| CUS-07 | Duplicate email rejected: same, UPPER, Mixed case, trailing space (1062) | Negative | 4 |
| CUS-08 | A seed customer's email cannot be reused (1062) | Negative | |
| CUS-09 | NULL first_name / last_name / email rejected (1048), no row added | Negative | 3 |
| CUS-10 | One character over the limit rejected, not cut (1406) | Negative / Boundary | 4 |
| CUS-11 | Name and phone updates persist, `created_at` unchanged | Positive | |
| CUS-12 | Changing an email to one in use rejected (1062), row unchanged | Negative | |
| CUS-13 | Customer with no addresses or orders can be deleted | Positive | |
| CUS-14 | SQL injection text stored literally; table still exists | Security | |
| CUS-15 | Audit: no duplicate emails ignoring case and spaces | Audit | |
| CUS-16 | Audit: no duplicate customers by name + phone | Audit | |
| CUS-17 | **Known gap:** blank names and malformed emails are accepted | Gap | 4 |

## Address tests

| ID | Scenario | Type | Data rows |
|---|---|---|---|
| ADR-01 | Valid address stored with exactly the values sent | Positive | 5 |
| ADR-02 | One customer can have several addresses, returned in order | Positive | |
| ADR-03 | Seed customer John has his 2 seed addresses | Positive | |
| ADR-04 | `postal_code` optional (NULL) | Positive | |
| ADR-05 | Values exactly at the column limit accepted (200/100/20/100) | Boundary | 4 |
| ADR-06 | Address for a customer that doesn't exist rejected (1452), no orphan stored | Negative | 3 |
| ADR-07 | NULL `customer_id` rejected (1048) | Negative | |
| ADR-08 | NULL street / city / country rejected (1048) | Negative | 3 |
| ADR-09 | One character over the limit rejected (1406) | Negative / Boundary | 4 |
| ADR-10 | Deleting a customer who has an address is blocked (1451); both rows kept | Negative | |
| ADR-11 | Changing a customer's id updates their addresses (ON UPDATE CASCADE) | Positive | |
| ADR-12 | Address can move to another customer, but not to a missing one (1452) | Positive / Negative | |
| ADR-13 | City update persists | Positive | |
| ADR-14 | Audit: no orphan addresses | Audit | |

## Findings

### Confirmed MySQL behaviour worth knowing

* **Email uniqueness ignores case and trailing spaces.** The `utf8mb4_unicode_ci` collation is
  case-insensitive and PAD SPACE, so `john@example.com`, `JOHN@EXAMPLE.COM` and `john@example.com `
  are all the same email to the UNIQUE index (CUS-07).
* **Strict mode rejects over-long values** instead of silently cutting them (CUS-10, ADR-09).

### Schema gaps (candidates for the defect report)

CUS-17 asserts what MySQL **currently does**, so the gap shows in every report without failing the build:

| Input | Result | Suggested fix |
|---|---|---|
| `first_name = ''` | Accepted | `CHECK (CHAR_LENGTH(TRIM(first_name)) > 0)` |
| `last_name = '   '` | Accepted | `CHECK (CHAR_LENGTH(TRIM(last_name)) > 0)` |
| Email with two `@` signs | Accepted | Basic shape CHECK, e.g. `email REGEXP '^[^@ ]+@[^@ ]+\\.[^@ ]+$'` |
| Email containing a space | Accepted | Same CHECK |

The database structure was **not changed**. Whether to add these constraints is your decision.

## Verified on 29 Dec 2026

`mvn clean test` run twice in a row: **97 tests, 0 failures, 0 skipped**, BUILD SUCCESS both times.
Table counts after both runs: customers 4, addresses 5, products 5, orders 4, order_items 6 (the seed data).
