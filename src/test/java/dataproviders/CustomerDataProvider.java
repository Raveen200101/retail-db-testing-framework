package dataproviders;

import org.testng.annotations.DataProvider;
import utils.TestDataBuilder;

/**
 * Test data for {@link tests.CustomerTests}, kept separate from the test logic.
 *
 * <p>Column limits come from the live schema: first_name VARCHAR(100), last_name VARCHAR(100),
 * email VARCHAR(150), phone VARCHAR(20).
 *
 * <p>Emails are generated with {@link TestDataBuilder#uniqueEmail()} when the provider runs, so every
 * row is unique per run and tagged for cleanup.
 *
 * <p>MySQL error codes used as expected results:
 * <ul>
 *   <li>1048: column cannot be null (NOT NULL)</li>
 *   <li>1062: duplicate entry (UNIQUE)</li>
 *   <li>1406: data too long for column (strict mode)</li>
 * </ul>
 */
public final class CustomerDataProvider {

    public static final int FIRST_NAME_MAX = 100;
    public static final int LAST_NAME_MAX = 100;
    public static final int EMAIL_MAX = 150;
    public static final int PHONE_MAX = 20;

    public static final int ERR_NOT_NULL = 1048;
    public static final int ERR_DUPLICATE = 1062;
    public static final int ERR_TOO_LONG = 1406;

    private CustomerDataProvider() {
    }

    /** {description, firstName, lastName, email, phone} that MySQL must accept. */
    @DataProvider(name = "validCustomers")
    public static Object[][] validCustomers() {
        return new Object[][]{
                {"typical customer", "QA_AUTO", "Perera", TestDataBuilder.uniqueEmail(), "0771234567"},
                {"no phone (phone is optional)", "QA_AUTO", "Silva", TestDataBuilder.uniqueEmail(), null},
                {"apostrophe in last name", "QA_AUTO", "O'Brien", TestDataBuilder.uniqueEmail(), "0712345678"},
                {"hyphenated last name", "QA_AUTO", "Fernando-Silva", TestDataBuilder.uniqueEmail(), "0759876543"},
                {"Sinhala characters (utf8mb4)", "QA_AUTO", "නිමල් පෙරේරා", TestDataBuilder.uniqueEmail(), "0761234567"},
                {"international phone format", "QA_AUTO", "Jayasinghe", TestDataBuilder.uniqueEmail(), "+94 77 123 4567"},
        };
    }

    /** {description, firstName, lastName, email, phone, nullColumn} with one mandatory column NULL. */
    @DataProvider(name = "nullMandatoryFields")
    public static Object[][] nullMandatoryFields() {
        return new Object[][]{
                {"first_name is NULL", null, "Perera", TestDataBuilder.uniqueEmail(), "0771234567", "first_name"},
                {"last_name is NULL", "QA_AUTO", null, TestDataBuilder.uniqueEmail(), "0771234567", "last_name"},
                {"email is NULL", "QA_AUTO", "Perera", null, "0771234567", "email"},
        };
    }

    /** {description, firstName, lastName, email, phone, column} with one value 1 character over the limit. */
    @DataProvider(name = "tooLongValues")
    public static Object[][] tooLongValues() {
        return new Object[][]{
                {"first_name 101 chars", repeat('A', FIRST_NAME_MAX + 1), "Perera", TestDataBuilder.uniqueEmail(),
                        "0771234567", "first_name"},
                {"last_name 101 chars", "QA_AUTO", repeat('B', LAST_NAME_MAX + 1), TestDataBuilder.uniqueEmail(),
                        "0771234567", "last_name"},
                {"email 151 chars", "QA_AUTO", "Perera", taggedEmailOfLength(EMAIL_MAX + 1),
                        "0771234567", "email"},
                {"phone 21 chars", "QA_AUTO", "Perera", TestDataBuilder.uniqueEmail(),
                        repeat('7', PHONE_MAX + 1), "phone"},
        };
    }

    /** {description, firstName, lastName, email, phone} with a value exactly at the column limit. */
    @DataProvider(name = "maxLengthValues")
    public static Object[][] maxLengthValues() {
        return new Object[][]{
                {"first_name exactly 100 chars", repeat('A', FIRST_NAME_MAX), "Perera",
                        TestDataBuilder.uniqueEmail(), "0771234567"},
                {"last_name exactly 100 chars", "QA_AUTO", repeat('B', LAST_NAME_MAX),
                        TestDataBuilder.uniqueEmail(), "0771234567"},
                {"email exactly 150 chars", "QA_AUTO", "Perera", taggedEmailOfLength(EMAIL_MAX), "0771234567"},
                {"phone exactly 20 chars", "QA_AUTO", "Perera", TestDataBuilder.uniqueEmail(), repeat('7', PHONE_MAX)},
                {"one-character names", "Q", "P", TestDataBuilder.uniqueEmail(), "1"},
        };
    }

    /**
     * {description, transformation} applied to an existing customer's email to build the duplicate.
     * The column uses utf8mb4_unicode_ci: case-insensitive, and trailing spaces are ignored (PAD SPACE),
     * so all of these count as the same email.
     */
    @DataProvider(name = "duplicateEmailVariants")
    public static Object[][] duplicateEmailVariants() {
        return new Object[][]{
                {"exact same email", "SAME"},
                {"same email in UPPER CASE", "UPPER"},
                {"same email in Mixed Case", "MIXED"},
                {"same email with a trailing space", "TRAILING_SPACE"},
        };
    }

    /**
     * {description, firstName, lastName, email}: values a real shop would reject, but this schema has no
     * CHECK constraint for them, so MySQL accepts them. Tests document this as a schema gap.
     */
    @DataProvider(name = "schemaGapValues")
    public static Object[][] schemaGapValues() {
        // Malformed emails still END with the test domain, so the safety sweep can always find them.
        String base = "qa_auto_" + TestDataBuilder.RUN_ID + "_";
        return new Object[][]{
                {"empty first name", "", "Perera", TestDataBuilder.uniqueEmail()},
                {"whitespace-only last name", "QA_AUTO", "   ", TestDataBuilder.uniqueEmail()},
                {"email with two @ signs", "QA_AUTO", "Perera",
                        base + TestDataBuilder.nextSequence() + "@" + TestDataBuilder.EMAIL_DOMAIN},
                {"email containing a space", "QA_AUTO", "Perera",
                        base + TestDataBuilder.nextSequence() + " bad" + TestDataBuilder.EMAIL_DOMAIN},
        };
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    public static String repeat(char c, int count) {
        return String.valueOf(c).repeat(count);
    }

    /** A unique, tagged email (qa_auto_..._n x x x @retailqa.test) of exactly the requested length. */
    public static String taggedEmailOfLength(int length) {
        String prefix = "qa_auto_" + TestDataBuilder.RUN_ID + "_" + TestDataBuilder.nextSequence() + "_";
        int padding = length - prefix.length() - TestDataBuilder.EMAIL_DOMAIN.length();
        return prefix + "x".repeat(padding) + TestDataBuilder.EMAIL_DOMAIN;
    }
}
