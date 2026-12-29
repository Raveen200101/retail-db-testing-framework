package dataproviders;

import org.testng.annotations.DataProvider;

/**
 * Test data for {@link tests.AddressTests}, kept separate from the test logic.
 *
 * <p>Column limits from the live schema: street VARCHAR(200), city VARCHAR(100),
 * postal_code VARCHAR(20) (optional), country VARCHAR(100).
 *
 * <p>The customer an address belongs to is created by the test itself, so these rows hold only the
 * address values.
 *
 * <p>MySQL error codes used as expected results: 1048 NOT NULL, 1406 data too long,
 * 1452 foreign key violation (no such parent row).
 */
public final class AddressDataProvider {

    public static final int STREET_MAX = 200;
    public static final int CITY_MAX = 100;
    public static final int POSTAL_CODE_MAX = 20;
    public static final int COUNTRY_MAX = 100;

    public static final int ERR_NOT_NULL = 1048;
    public static final int ERR_TOO_LONG = 1406;
    public static final int ERR_FK_NO_PARENT = 1452;
    public static final int ERR_FK_HAS_CHILDREN = 1451;

    private AddressDataProvider() {
    }

    /** {description, street, city, postalCode, country} that MySQL must accept. */
    @DataProvider(name = "validAddresses")
    public static Object[][] validAddresses() {
        return new Object[][]{
                {"typical Sri Lankan address", "25 Main Street", "Colombo", "00100", "Sri Lanka"},
                {"no postal code (optional)", "18 Lake Road", "Kandy", null, "Sri Lanka"},
                {"apartment with slash and comma", "Apt 4/2, 77 Station Road", "Jaffna", "40000", "Sri Lanka"},
                {"foreign address with letters in postal code", "10 Downing Street", "London", "SW1A 2AA", "United Kingdom"},
                {"Sinhala characters (utf8mb4)", "ගාලු පාර 45", "ගාල්ල", "80000", "ශ්‍රී ලංකාව"},
        };
    }

    /** {description, street, city, postalCode, country, nullColumn}: one mandatory column is NULL. */
    @DataProvider(name = "nullMandatoryFields")
    public static Object[][] nullMandatoryFields() {
        return new Object[][]{
                {"street is NULL", null, "Colombo", "00100", "Sri Lanka", "street"},
                {"city is NULL", "25 Main Street", null, "00100", "Sri Lanka", "city"},
                {"country is NULL", "25 Main Street", "Colombo", "00100", null, "country"},
        };
    }

    /** {description, street, city, postalCode, country, column}: one value 1 character over the limit. */
    @DataProvider(name = "tooLongValues")
    public static Object[][] tooLongValues() {
        return new Object[][]{
                {"street 201 chars", repeat('S', STREET_MAX + 1), "Colombo", "00100", "Sri Lanka", "street"},
                {"city 101 chars", "25 Main Street", repeat('C', CITY_MAX + 1), "00100", "Sri Lanka", "city"},
                {"postal_code 21 chars", "25 Main Street", "Colombo", repeat('9', POSTAL_CODE_MAX + 1), "Sri Lanka", "postal_code"},
                {"country 101 chars", "25 Main Street", "Colombo", "00100", repeat('L', COUNTRY_MAX + 1), "country"},
        };
    }

    /** {description, street, city, postalCode, country}: values exactly at each column limit. */
    @DataProvider(name = "maxLengthValues")
    public static Object[][] maxLengthValues() {
        return new Object[][]{
                {"street exactly 200 chars", repeat('S', STREET_MAX), "Colombo", "00100", "Sri Lanka"},
                {"city exactly 100 chars", "25 Main Street", repeat('C', CITY_MAX), "00100", "Sri Lanka"},
                {"postal_code exactly 20 chars", "25 Main Street", "Colombo", repeat('9', POSTAL_CODE_MAX), "Sri Lanka"},
                {"country exactly 100 chars", "25 Main Street", "Colombo", "00100", repeat('L', COUNTRY_MAX)},
        };
    }

    /** {description, customerId}: customer ids that do not exist in customers. */
    @DataProvider(name = "nonExistentCustomerIds")
    public static Object[][] nonExistentCustomerIds() {
        return new Object[][]{
                {"customer id 0", 0L},
                {"negative customer id", -1L},
                {"very large customer id", 999_999_999L},
        };
    }

    private static String repeat(char c, int count) {
        return String.valueOf(c).repeat(count);
    }
}
