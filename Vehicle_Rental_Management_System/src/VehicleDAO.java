import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** SQL for the vehicles table. Deleted (inactive) vehicles are never returned. */
public class VehicleDAO {

    private static final String SELECT =
        "SELECT id, name, type, registration_no, daily_rate_paise, status FROM vehicles WHERE active = 1";

    public int insert(Connection con, Vehicle v) throws SQLException {
        String sql = "INSERT INTO vehicles (name, type, registration_no, daily_rate_paise) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, v.getName());
            ps.setString(2, v.getType());
            ps.setString(3, v.getRegistrationNo());
            ps.setLong(4, v.getDailyRatePaise());
            ps.executeUpdate();
        }
        try (PreparedStatement ps = con.prepareStatement("SELECT last_insert_rowid()");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    public List<Vehicle> findAll(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " ORDER BY id")) {
            return read(ps);
        }
    }

    public List<Vehicle> findAvailable(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " AND status = ? ORDER BY id")) {
            ps.setString(1, Vehicle.AVAILABLE);
            return read(ps);
        }
    }

    /** Returns null when there is no such vehicle. */
    public Vehicle findById(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " AND id = ?")) {
            ps.setInt(1, id);
            List<Vehicle> list = read(ps);
            return list.isEmpty() ? null : list.get(0);
        }
    }

    public List<Vehicle> searchByName(Connection con, String text) throws SQLException {
        // instr() matches the text literally, so % and _ are not wildcards.
        try (PreparedStatement ps = con.prepareStatement(
                SELECT + " AND instr(lower(name), lower(?)) > 0 ORDER BY id")) {
            ps.setString(1, text);
            return read(ps);
        }
    }

    public boolean registrationExists(Connection con, String regNo, int excludeId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT 1 FROM vehicles WHERE active = 1 AND registration_no = ? AND id <> ?")) {
            ps.setString(1, regNo);
            ps.setInt(2, excludeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public void update(Connection con, Vehicle v) throws SQLException {
        String sql = "UPDATE vehicles SET name = ?, type = ?, registration_no = ?, daily_rate_paise = ? "
                   + "WHERE id = ? AND active = 1";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, v.getName());
            ps.setString(2, v.getType());
            ps.setString(3, v.getRegistrationNo());
            ps.setLong(4, v.getDailyRatePaise());
            ps.setInt(5, v.getId());
            ps.executeUpdate();
        }
    }

    public void updateStatus(Connection con, int id, String status) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("UPDATE vehicles SET status = ? WHERE id = ?")) {
            ps.setString(1, status);
            ps.setInt(2, id);
            ps.executeUpdate();
        }
    }

    /** Hides a vehicle that has rental history, so old bills stay complete. */
    public void deactivate(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("UPDATE vehicles SET active = 0 WHERE id = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    public void delete(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("DELETE FROM vehicles WHERE id = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    private List<Vehicle> read(PreparedStatement ps) throws SQLException {
        List<Vehicle> list = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Vehicle(rs.getInt("id"), rs.getString("name"), rs.getString("type"),
                        rs.getString("registration_no"), rs.getLong("daily_rate_paise"),
                        rs.getString("status")));
            }
        }
        return list;
    }
}
