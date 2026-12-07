import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** SQL for the payments table. */
public class PaymentDAO {

    private static final String SELECT =
        "SELECT id, rental_id, amount_paise, method, upi_reference, paid_at FROM payments";

    public int insert(Connection con, Payment p) throws SQLException {
        String sql = "INSERT INTO payments (rental_id, amount_paise, method, upi_reference, paid_at)"
                   + " VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, p.getRentalId());
            ps.setLong(2, p.getAmountPaise());
            ps.setString(3, p.getMethod());
            ps.setString(4, p.getUpiReference());
            ps.setString(5, p.getPaidAt());
            ps.executeUpdate();
        }
        try (PreparedStatement ps = con.prepareStatement("SELECT last_insert_rowid()");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    public List<Payment> findAll(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " ORDER BY id")) {
            return read(ps);
        }
    }

    public List<Payment> findByRentalId(Connection con, int rentalId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " WHERE rental_id = ? ORDER BY id")) {
            ps.setInt(1, rentalId);
            return read(ps);
        }
    }

    public long paidForRentalPaise(Connection con, int rentalId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT COALESCE(SUM(amount_paise), 0) FROM payments WHERE rental_id = ?")) {
            ps.setInt(1, rentalId);
            return single(ps);
        }
    }

    public long totalByMethodPaise(Connection con, String method) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT COALESCE(SUM(amount_paise), 0) FROM payments WHERE method = ?")) {
            ps.setString(1, method);
            return single(ps);
        }
    }

    public boolean referenceExists(Connection con, String reference) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT 1 FROM payments WHERE upi_reference = ?")) {
            ps.setString(1, reference);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private long single(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private List<Payment> read(PreparedStatement ps) throws SQLException {
        List<Payment> list = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Payment(rs.getInt("id"), rs.getInt("rental_id"), rs.getLong("amount_paise"),
                        rs.getString("method"), rs.getString("upi_reference"), rs.getString("paid_at")));
            }
        }
        return list;
    }
}
