import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** SQL for the returns table. */
public class ReturnDAO {

    private static final String SELECT =
        "SELECT id, rental_id, return_date, late_days, base_paise, late_fee_paise FROM returns";

    public int insert(Connection con, ReturnRecord r) throws SQLException {
        String sql = "INSERT INTO returns (rental_id, return_date, late_days, base_paise, late_fee_paise,"
                   + " total_paise) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, r.getRentalId());
            ps.setString(2, r.getReturnDate().toString());
            ps.setInt(3, r.getLateDays());
            ps.setLong(4, r.getBasePaise());
            ps.setLong(5, r.getLateFeePaise());
            ps.setLong(6, r.getTotalPaise());
            ps.executeUpdate();
        }
        try (PreparedStatement ps = con.prepareStatement("SELECT last_insert_rowid()");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /** Returns null when the rental has not been returned. */
    public ReturnRecord findByRentalId(Connection con, int rentalId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " WHERE rental_id = ?")) {
            ps.setInt(1, rentalId);
            List<ReturnRecord> list = read(ps);
            return list.isEmpty() ? null : list.get(0);
        }
    }

    public List<ReturnRecord> findAll(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " ORDER BY id")) {
            return read(ps);
        }
    }

    public long totalBilledPaise(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT COALESCE(SUM(total_paise), 0) FROM returns");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private List<ReturnRecord> read(PreparedStatement ps) throws SQLException {
        List<ReturnRecord> list = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new ReturnRecord(rs.getInt("id"), rs.getInt("rental_id"),
                        LocalDate.parse(rs.getString("return_date")), rs.getInt("late_days"),
                        rs.getLong("base_paise"), rs.getLong("late_fee_paise")));
            }
        }
        return list;
    }
}
