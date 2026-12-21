package config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Loads and validates the database connection settings.
 *
 * <p>Where each value comes from:
 * <ul>
 *   <li>{@code db.url}, {@code db.username}, {@code db.driver}: from {@code config.properties}
 *       on the classpath. The environment variables {@code DB_URL} and {@code DB_USERNAME}
 *       override the file when set (that is how GitHub Actions will point at its own MySQL).</li>
 *   <li>Password: ONLY from the {@code DB_PASSWORD} environment variable. It is never read
 *       from a file, so it can never be committed to Git by accident.</li>
 * </ul>
 *
 * <p>The values are read once, the first time {@link #get()} is called, and validated
 * straight away, so a missing setting fails fast with a clear message instead of a
 * confusing JDBC error later.
 */
public final class DatabaseConfig {

    private static final String CONFIG_FILE = "config.properties";
    private static final String PASSWORD_ENV_VAR = "DB_PASSWORD";

    private static DatabaseConfig instance;

    private final String url;
    private final String username;
    private final String password;
    private final String driver;

    private DatabaseConfig(Properties fileProps) {
        this.url = firstNonBlank(System.getenv("DB_URL"), fileProps.getProperty("db.url"));
        this.username = firstNonBlank(System.getenv("DB_USERNAME"), fileProps.getProperty("db.username"));
        this.driver = firstNonBlank(null, fileProps.getProperty("db.driver"));
        this.password = System.getenv(PASSWORD_ENV_VAR);
        validate();
    }

    /** Returns the single, validated configuration (loaded on first use). */
    public static synchronized DatabaseConfig get() {
        if (instance == null) {
            instance = new DatabaseConfig(loadPropertiesFile());
        }
        return instance;
    }

    public String getUrl() {
        return url;
    }

    public String getUsername() {
        return username;
    }

    /** Only for building the JDBC connection. Never log or print this value. */
    public String getPassword() {
        return password;
    }

    public String getDriver() {
        return driver;
    }

    /**
     * Safe description for logs and reports: shows where we connect, never the password.
     * The URL is shown without any query string, in case parameters are added there later.
     */
    @Override
    public String toString() {
        String safeUrl = url.contains("?") ? url.substring(0, url.indexOf('?')) : url;
        return "DatabaseConfig{url=" + safeUrl + ", username=" + username
                + ", driver=" + driver + ", password=****}";
    }

    private static Properties loadPropertiesFile() {
        Properties props = new Properties();
        try (InputStream in = DatabaseConfig.class.getClassLoader().getResourceAsStream(CONFIG_FILE)) {
            if (in == null) {
                throw new IllegalStateException(CONFIG_FILE + " was not found on the classpath. "
                        + "Expected it at src/test/resources/" + CONFIG_FILE);
            }
            props.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + CONFIG_FILE, e);
        }
        return props;
    }

    private void validate() {
        requireValue(url, "db.url (or DB_URL environment variable)");
        requireValue(username, "db.username (or DB_USERNAME environment variable)");
        requireValue(driver, "db.driver");
        if (!url.startsWith("jdbc:mysql://")) {
            throw new IllegalStateException("db.url must start with jdbc:mysql:// but was: " + url);
        }
        if (password == null || password.isEmpty()) {
            throw new IllegalStateException("The " + PASSWORD_ENV_VAR + " environment variable is not set. "
                    + "Set it once in PowerShell with: setx " + PASSWORD_ENV_VAR + " \"your-mysql-password\" "
                    + "and then restart IntelliJ IDEA and any open terminals so they can see it.");
        }
    }

    private static void requireValue(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required database setting: " + name);
        }
    }

    private static String firstNonBlank(String preferred, String fallback) {
        if (preferred != null && !preferred.isBlank()) {
            return preferred.trim();
        }
        return fallback == null ? null : fallback.trim();
    }
}
