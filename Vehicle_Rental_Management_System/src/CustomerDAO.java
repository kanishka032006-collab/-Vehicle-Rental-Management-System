import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** SQL for the customers table. Deleted (inactive) customers are never returned. */
public class CustomerDAO {

    private static final String SELECT =
        "SELECT id, name, phone, email, license_no, address FROM customers WHERE active = 1";

    public int insert(Connection con, Customer c) throws SQLException {
        String sql = "INSERT INTO customers (name, phone, email, license_no, address) VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            bind(ps, c);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = con.prepareStatement("SELECT last_insert_rowid()");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    public List<Customer> findAll(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " ORDER BY id")) {
            return read(ps);
        }
    }

    /** Returns null when there is no such customer. */
    public Customer findById(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT + " AND id = ?")) {
            ps.setInt(1, id);
            List<Customer> list = read(ps);
            return list.isEmpty() ? null : list.get(0);
        }
    }

    public List<Customer> searchByName(Connection con, String text) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                SELECT + " AND instr(lower(name), lower(?)) > 0 ORDER BY id")) {
            ps.setString(1, text);
            return read(ps);
        }
    }

    public boolean phoneExists(Connection con, String phone, int excludeId) throws SQLException {
        return exists(con, "SELECT 1 FROM customers WHERE active = 1 AND phone = ? AND id <> ?", phone, excludeId);
    }

    public boolean licenseExists(Connection con, String license, int excludeId) throws SQLException {
        return exists(con, "SELECT 1 FROM customers WHERE active = 1 AND license_no = ? AND id <> ?",
                license, excludeId);
    }

    public void update(Connection con, Customer c) throws SQLException {
        String sql = "UPDATE customers SET name = ?, phone = ?, email = ?, license_no = ?, address = ? "
                   + "WHERE id = ? AND active = 1";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            bind(ps, c);
            ps.setInt(6, c.getId());
            ps.executeUpdate();
        }
    }

    public void deactivate(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("UPDATE customers SET active = 0 WHERE id = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    public void delete(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("DELETE FROM customers WHERE id = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    private void bind(PreparedStatement ps, Customer c) throws SQLException {
        ps.setString(1, c.getName());
        ps.setString(2, c.getPhone());
        ps.setString(3, c.getEmail());
        ps.setString(4, c.getLicenseNo());
        ps.setString(5, c.getAddress());
    }

    private boolean exists(Connection con, String sql, String value, int excludeId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, value);
            ps.setInt(2, excludeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private List<Customer> read(PreparedStatement ps) throws SQLException {
        List<Customer> list = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Customer(rs.getInt("id"), rs.getString("name"), rs.getString("phone"),
                        rs.getString("email"), rs.getString("license_no"), rs.getString("address")));
            }
        }
        return list;
    }
}
