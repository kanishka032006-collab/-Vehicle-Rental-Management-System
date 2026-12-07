import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

/** Opens SQLite connections, creates the schema and runs transactions. */
public final class DatabaseConnection {

    public static final String DB_FILE = "vehicle_rental.db";

    /** A unit of database work that uses one connection. */
    public interface SqlWork<T> {
        T run(Connection con) throws SQLException;
    }

    private static final String[] SCHEMA = {
        "CREATE TABLE IF NOT EXISTS vehicles ("
            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
            + " name TEXT NOT NULL,"
            + " type TEXT NOT NULL,"
            + " registration_no TEXT NOT NULL,"
            + " daily_rate_paise INTEGER NOT NULL CHECK (daily_rate_paise > 0),"
            + " status TEXT NOT NULL DEFAULT 'AVAILABLE'"
            + "   CHECK (status IN ('AVAILABLE','RENTED','MAINTENANCE')),"
            + " active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0,1)))",
        "CREATE TABLE IF NOT EXISTS customers ("
            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
            + " name TEXT NOT NULL,"
            + " phone TEXT NOT NULL,"
            + " email TEXT NOT NULL DEFAULT '',"
            + " license_no TEXT NOT NULL,"
            + " address TEXT NOT NULL,"
            + " active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0,1)))",
        "CREATE TABLE IF NOT EXISTS rentals ("
            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
            + " vehicle_id INTEGER NOT NULL REFERENCES vehicles(id) ON DELETE RESTRICT,"
            + " customer_id INTEGER NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,"
            + " start_date TEXT NOT NULL,"
            + " end_date TEXT NOT NULL,"
            + " rental_days INTEGER NOT NULL CHECK (rental_days > 0),"
            + " daily_rate_paise INTEGER NOT NULL CHECK (daily_rate_paise > 0),"
            + " estimated_paise INTEGER NOT NULL CHECK (estimated_paise >= 0),"
            + " status TEXT NOT NULL DEFAULT 'OPEN'"
            + "   CHECK (status IN ('OPEN','RETURNED','CANCELLED')),"
            + " CHECK (end_date >= start_date))",
        "CREATE TABLE IF NOT EXISTS returns ("
            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
            + " rental_id INTEGER NOT NULL UNIQUE REFERENCES rentals(id) ON DELETE RESTRICT,"
            + " return_date TEXT NOT NULL,"
            + " late_days INTEGER NOT NULL CHECK (late_days >= 0),"
            + " base_paise INTEGER NOT NULL CHECK (base_paise >= 0),"
            + " late_fee_paise INTEGER NOT NULL CHECK (late_fee_paise >= 0),"
            + " total_paise INTEGER NOT NULL CHECK (total_paise >= 0))",
        "CREATE TABLE IF NOT EXISTS payments ("
            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
            + " rental_id INTEGER NOT NULL REFERENCES rentals(id) ON DELETE RESTRICT,"
            + " amount_paise INTEGER NOT NULL CHECK (amount_paise > 0),"
            + " method TEXT NOT NULL CHECK (method IN ('CASH','UPI')),"
            + " upi_reference TEXT UNIQUE,"
            + " paid_at TEXT NOT NULL)",
        // Uniqueness applies only to records that have not been deleted.
        "CREATE UNIQUE INDEX IF NOT EXISTS ux_vehicle_reg ON vehicles(registration_no) WHERE active = 1",
        "CREATE UNIQUE INDEX IF NOT EXISTS ux_customer_phone ON customers(phone) WHERE active = 1",
        "CREATE UNIQUE INDEX IF NOT EXISTS ux_customer_license ON customers(license_no) WHERE active = 1",
        "CREATE INDEX IF NOT EXISTS ix_rentals_vehicle ON rentals(vehicle_id, status)",
        "CREATE INDEX IF NOT EXISTS ix_rentals_customer ON rentals(customer_id)"
    };

    private DatabaseConnection() {
    }

    public static Connection getConnection() throws SQLException {
        Properties props = new Properties();
        // Take the write lock when a transaction starts, so that two running copies
        // of the program cannot both pass the availability check.
        props.setProperty("transaction_mode", "IMMEDIATE");
        String url = "jdbc:sqlite:" + System.getProperty("vrms.db", DB_FILE);
        Connection con = DriverManager.getConnection(url, props);
        try (Statement st = con.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
            st.execute("PRAGMA busy_timeout = 5000");
        } catch (SQLException e) {
            con.close();
            throw e;
        }
        return con;
    }

    /** Creates the database file, tables and indexes if they do not exist. */
    public static void initializeDatabase() throws SQLException {
        transaction(con -> {
            try (Statement st = con.createStatement()) {
                for (String sql : SCHEMA) {
                    st.execute(sql);
                }
            }
            return null;
        });
    }

    /** Runs read-only or single-statement work. */
    public static <T> T query(SqlWork<T> work) throws SQLException {
        try (Connection con = getConnection()) {
            return work.run(con);
        }
    }

    /** Runs work atomically: everything is committed, or everything is rolled back. */
    public static <T> T transaction(SqlWork<T> work) throws SQLException {
        try (Connection con = getConnection()) {
            con.setAutoCommit(false);
            try {
                T result = work.run(con);
                con.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                try {
                    con.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        }
    }
}
