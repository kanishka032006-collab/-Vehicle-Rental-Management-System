import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** SQL for the rentals table. Dates are stored as yyyy-MM-dd text, which sorts correctly. */
public class RentalDAO {

    private static final String FAR_FUTURE = "9999-12-31";

    private static final String SELECT =
        "SELECT r.id, r.vehicle_id, r.customer_id, r.start_date, r.end_date, r.rental_days,"
        + " r.daily_rate_paise, r.estimated_paise, r.status,"
        + " v.name AS vehicle_name, c.name AS customer_name"
        + " FROM rentals r"
        + " JOIN vehicles v ON v.id = r.vehicle_id"
        + " JOIN customers c ON c.id = r.customer_id";

    public int insert(Connection con, Rental r) throws SQLException {
        String sql = "INSERT INTO rentals (vehicle_id, customer_id, start_date, end_date, rental_days,"
                   + " daily_rate_paise, estimated_paise) VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, r.getVehicleId());
            ps.setInt(2, r.getCustomerId());
            ps.setString(3, r.getStartDate().toString());
            ps.setString(4, r.getEndDate().toString());
            ps.setInt(5, r.getDays());
            ps.setLong(6, r.getDailyRatePaise());
            ps.setLong(7, r.getEstimatedPaise());
            ps.executeUpdate();
        }
        try (PreparedStatement ps = con.prepareStatement("SELECT last_insert_rowid()");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /** Returns null when there is no such rental. */
    public Rental findById(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " WHERE r.id = ?")) {
            ps.setInt(1, id);
            List<Rental> list = read(ps);
            return list.isEmpty() ? null : list.get(0);
        }
    }

    public List<Rental> findAll(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " ORDER BY r.id")) {
            return read(ps);
        }
    }

    /** All rentals not yet returned or cancelled, including advance bookings. */
    public List<Rental> findOpen(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                SELECT + " WHERE r.status = 'OPEN' ORDER BY r.start_date, r.id")) {
            return read(ps);
        }
    }

    /** Rentals whose vehicle is out with the customer today. */
    public List<Rental> findCurrentlyRented(Connection con, LocalDate today) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                SELECT + " WHERE r.status = 'OPEN' AND r.start_date <= ? ORDER BY r.end_date, r.id")) {
            ps.setString(1, today.toString());
            return read(ps);
        }
    }

    public List<Rental> findByCustomer(Connection con, int customerId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " WHERE r.customer_id = ? ORDER BY r.id")) {
            ps.setInt(1, customerId);
            return read(ps);
        }
    }

    /**
     * Finds a rental that clashes with the requested dates (both days inclusive).
     * An overdue vehicle is treated as occupied until it is returned. A returned
     * vehicle can be rented again from its return day. Returns null if free.
     */
    public Rental findConflict(Connection con, int vehicleId, LocalDate start, LocalDate end,
                               LocalDate today) throws SQLException {
        String requestedEnd = end.isBefore(today) ? FAR_FUTURE : end.toString();
        String sql = SELECT
            + " LEFT JOIN returns x ON x.rental_id = r.id"
            + " WHERE r.vehicle_id = ? AND r.start_date <= ? AND ("
            + "   (r.status = 'OPEN' AND (CASE WHEN r.end_date < ? THEN ? ELSE r.end_date END) >= ?)"
            + "   OR (r.status = 'RETURNED' AND x.return_date > ?))"
            + " ORDER BY r.start_date LIMIT 1";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, vehicleId);
            ps.setString(2, requestedEnd);
            ps.setString(3, today.toString());
            ps.setString(4, FAR_FUTURE);
            ps.setString(5, start.toString());
            ps.setString(6, start.toString());
            List<Rental> list = read(ps);
            return list.isEmpty() ? null : list.get(0);
        }
    }

    /** An unreturned rental of the same vehicle that started before this one, or null. */
    public Rental findEarlierOpen(Connection con, Rental rental) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT
                + " WHERE r.vehicle_id = ? AND r.status = 'OPEN' AND r.start_date < ?"
                + " ORDER BY r.start_date LIMIT 1")) {
            ps.setInt(1, rental.getVehicleId());
            ps.setString(2, rental.getStartDate().toString());
            List<Rental> list = read(ps);
            return list.isEmpty() ? null : list.get(0);
        }
    }

    public void updateStatus(Connection con, int id, String status) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("UPDATE rentals SET status = ? WHERE id = ?")) {
            ps.setString(1, status);
            ps.setInt(2, id);
            ps.executeUpdate();
        }
    }

    public int countForVehicle(Connection con, int vehicleId, boolean openOnly) throws SQLException {
        return count(con, "SELECT COUNT(*) FROM rentals WHERE vehicle_id = ?"
                + (openOnly ? " AND status = 'OPEN'" : ""), vehicleId);
    }

    public int countForCustomer(Connection con, int customerId, boolean openOnly) throws SQLException {
        return count(con, "SELECT COUNT(*) FROM rentals WHERE customer_id = ?"
                + (openOnly ? " AND status = 'OPEN'" : ""), customerId);
    }

    /** Brings vehicles.status in line with today's date (advance bookings become active). */
    public void syncVehicleStatuses(Connection con, LocalDate today) throws SQLException {
        String sql = "UPDATE vehicles SET status = CASE WHEN EXISTS ("
                   + " SELECT 1 FROM rentals r WHERE r.vehicle_id = vehicles.id"
                   + " AND r.status = 'OPEN' AND r.start_date <= ?)"
                   + " THEN 'RENTED' ELSE 'AVAILABLE' END WHERE status <> 'MAINTENANCE'";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, today.toString());
            ps.executeUpdate();
        }
    }

    private int count(Connection con, String sql, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private List<Rental> read(PreparedStatement ps) throws SQLException {
        List<Rental> list = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Rental(rs.getInt("id"), rs.getInt("vehicle_id"), rs.getInt("customer_id"),
                        LocalDate.parse(rs.getString("start_date")), LocalDate.parse(rs.getString("end_date")),
                        rs.getInt("rental_days"), rs.getLong("daily_rate_paise"),
                        rs.getLong("estimated_paise"), rs.getString("status"),
                        rs.getString("vehicle_name"), rs.getString("customer_name")));
            }
        }
        return list;
    }
}
