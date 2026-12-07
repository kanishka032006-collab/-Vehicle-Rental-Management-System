import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;

/** Automated tests of the business rules and database. Uses a temporary database file. */
public class SystemTest {

    private interface Op {
        void run() throws Exception;
    }

    private static int passed;
    private static int failed;

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
    }

    private static void rejected(String name, Op op) {
        try {
            op.run();
            check(name, false);
        } catch (RentalService.RuleException e) {
            check(name, true);
        } catch (Exception e) {
            System.out.println("      unexpected " + e);
            check(name, false);
        }
    }

    private static void databaseRejects(String name, String sql) {
        try {
            DatabaseConnection.transaction(con -> {
                try (PreparedStatement ps = con.prepareStatement(sql)) {
                    ps.executeUpdate();
                }
                return null;
            });
            check(name, false);
        } catch (SQLException e) {
            check(name, true);
        }
    }

    public static void main(String[] args) throws Exception {
        Path db = Files.createTempFile("vrms_test", ".db");
        System.setProperty("vrms.db", db.toString());
        Class.forName("org.sqlite.JDBC");
        DatabaseConnection.initializeDatabase();
        DatabaseConnection.initializeDatabase();
        check("database initialises, and can be initialised again", Files.size(db) > 0);

        RentalService s = new RentalService();
        VehicleDAO vd = new VehicleDAO();
        CustomerDAO cd = new CustomerDAO();
        RentalDAO rd = new RentalDAO();
        PaymentDAO pd = new PaymentDAO();
        LocalDate t = s.today();

        // Vehicles
        int car = s.addVehicle(new Vehicle(0, "Maruti Swift", "Car", "MH12AB1234", 150000, Vehicle.AVAILABLE));
        int bike = s.addVehicle(new Vehicle(0, "Honda Activa", "Scooter", "MH12CD5678", 40000, Vehicle.AVAILABLE));
        int spare = s.addVehicle(new Vehicle(0, "Spare Van", "Van", "MH12EF9999", 200000, Vehicle.AVAILABLE));
        check("add and list vehicles", DatabaseConnection.query(vd::findAll).size() == 3);
        check("find vehicle by ID", DatabaseConnection.query(c -> vd.findById(c, car)).getName().equals("Maruti Swift"));
        check("search vehicle by name, any case", DatabaseConnection.query(c -> vd.searchByName(c, "swift")).size() == 1);
        check("search treats % literally", DatabaseConnection.query(c -> vd.searchByName(c, "%")).isEmpty());
        rejected("duplicate registration", () ->
                s.addVehicle(new Vehicle(0, "Copy", "Car", "MH12AB1234", 100, Vehicle.AVAILABLE)));
        rejected("zero daily rate", () ->
                s.addVehicle(new Vehicle(0, "Free", "Car", "MH00ZZ0000", 0, Vehicle.AVAILABLE)));
        Vehicle v = DatabaseConnection.query(c -> vd.findById(c, bike));
        v.setDailyRatePaise(50000);
        s.updateVehicle(v);
        check("update vehicle", DatabaseConnection.query(c -> vd.findById(c, bike)).getDailyRatePaise() == 50000);
        check("delete unused vehicle removes it", s.deleteVehicle(spare));
        rejected("delete unknown vehicle ID", () -> s.deleteVehicle(999));

        // Customers
        int asha = s.registerCustomer(new Customer(0, "Asha Rao", "9876543210", "asha@example.com", "MH1220200001", "Pune"));
        int ravi = s.registerCustomer(new Customer(0, "Ravi O'Neil", "9123456780", "", "MH1220200002", "Mumbai"));
        int temp = s.registerCustomer(new Customer(0, "Temp User", "9000000000", "", "MH1220200003", "Nashik"));
        check("register and list customers", DatabaseConnection.query(cd::findAll).size() == 3);
        check("search customer by name with apostrophe",
                DatabaseConnection.query(c -> cd.searchByName(c, "o'neil")).size() == 1);
        check("find customer by ID", DatabaseConnection.query(c -> cd.findById(c, asha)).getName().equals("Asha Rao"));
        rejected("duplicate phone", () ->
                s.registerCustomer(new Customer(0, "X", "9876543210", "", "NEWLIC001", "Pune")));
        rejected("invalid phone", () -> s.registerCustomer(new Customer(0, "X", "12", "", "NEWLIC002", "Pune")));
        Customer cu = DatabaseConnection.query(c -> cd.findById(c, ravi));
        cu.setAddress("Thane");
        s.updateCustomer(cu);
        check("update customer", DatabaseConnection.query(c -> cd.findById(c, ravi)).getAddress().equals("Thane"));
        check("delete unused customer removes it", s.deleteCustomer(temp));

        // Rentals and double booking
        check("same-day rental is 1 day", s.rentalDays(t, t) == 1);
        check("inclusive day count", s.rentalDays(t, t.plusDays(2)) == 3);
        rejected("end before start", () -> s.rentVehicle(car, asha, t, t.minusDays(1)));
        rejected("start too far in the past", () -> s.rentVehicle(car, asha, t.minusDays(31), t));
        rejected("unknown vehicle ID", () -> s.rentVehicle(999, asha, t, t));
        rejected("unknown customer ID", () -> s.rentVehicle(car, 999, t, t));

        Rental r1 = s.rentVehicle(car, asha, t.minusDays(5), t.minusDays(3));
        check("rental charge = days x rate", r1.getDays() == 3 && r1.getEstimatedPaise() == 450000);
        check("vehicle becomes RENTED",
                DatabaseConnection.query(c -> vd.findById(c, car)).getStatus().equals(Vehicle.RENTED));
        rejected("overdue vehicle cannot be booked", () -> s.rentVehicle(car, ravi, t.plusDays(30), t.plusDays(31)));

        Rental r2 = s.rentVehicle(bike, ravi, t.plusDays(5), t.plusDays(7));
        check("advance booking leaves vehicle AVAILABLE",
                DatabaseConnection.query(c -> vd.findById(c, bike)).getStatus().equals(Vehicle.AVAILABLE));
        rejected("double booking: same dates", () -> s.rentVehicle(bike, asha, t.plusDays(5), t.plusDays(7)));
        rejected("double booking: overlaps start", () -> s.rentVehicle(bike, asha, t.plusDays(3), t.plusDays(5)));
        rejected("double booking: overlaps end", () -> s.rentVehicle(bike, asha, t.plusDays(7), t.plusDays(9)));
        rejected("double booking: surrounds", () -> s.rentVehicle(bike, asha, t.plusDays(4), t.plusDays(9)));
        Rental r3 = s.rentVehicle(bike, asha, t, t.plusDays(4));
        check("non-overlapping dates are accepted", r3.getId() > 0);
        rejected("delete vehicle with open rental", () -> s.deleteVehicle(car));
        rejected("delete customer with open rental", () -> s.deleteCustomer(asha));
        rejected("maintenance while rented", () -> s.setMaintenance(car, true));
        check("currently rented excludes future bookings",
                DatabaseConnection.query(c -> rd.findCurrentlyRented(c, t)).size() == 2);

        // Returns
        rejected("return unknown rental", () -> s.returnVehicle(999, t));
        rejected("return a booking that has not started", () -> s.returnVehicle(r2.getId(), t));
        rejected("return date before start", () -> s.returnVehicle(r1.getId(), t.minusDays(6)));
        rejected("return date in the future", () -> s.returnVehicle(r1.getId(), t.plusDays(1)));
        rejected("payment before return", () -> s.recordPayment(r1.getId(), 100, Payment.CASH, null));

        ReturnRecord rr = s.returnVehicle(r1.getId(), t);
        check("3 late days charged at 150%", rr.getLateDays() == 3 && rr.getLateFeePaise() == 675000);
        check("total = rental + late fee", rr.getTotalPaise() == 1125000);
        check("vehicle AVAILABLE after return",
                DatabaseConnection.query(c -> vd.findById(c, car)).getStatus().equals(Vehicle.AVAILABLE));
        rejected("return the same rental twice", () -> s.returnVehicle(r1.getId(), t));
        ReturnRecord early = s.returnVehicle(r3.getId(), t);
        check("early return charges the booked period, no late fee",
                early.getLateFeePaise() == 0 && early.getTotalPaise() == 250000);
        check("vehicle can be rented again on its return day",
                s.rentVehicle(car, ravi, t, t).getId() > 0);

        // Payments
        rejected("negative payment", () -> s.recordPayment(r1.getId(), -5, Payment.CASH, null));
        rejected("overpayment", () -> s.recordPayment(r1.getId(), 1125001, Payment.CASH, null));
        rejected("unsupported method", () -> s.recordPayment(r1.getId(), 100, "CARD", null));
        rejected("UPI without reference", () -> s.recordPayment(r1.getId(), 100, Payment.UPI, null));
        rejected("delete customer with unpaid bill", () -> s.deleteCustomer(asha));
        s.recordPayment(r1.getId(), 500000, Payment.CASH, null);
        check("partial payment leaves a balance", s.generateBill(r1.getId()).duePaise == 625000);
        s.recordPayment(r1.getId(), 625000, Payment.UPI, "UPI123456789");
        check("bill fully paid", s.generateBill(r1.getId()).duePaise == 0);
        rejected("pay a settled bill", () -> s.recordPayment(r1.getId(), 1, Payment.CASH, null));
        rejected("reuse a UPI reference", () -> s.recordPayment(r3.getId(), 100, Payment.UPI, "upi123456789"));
        s.recordPayment(r3.getId(), 250000, Payment.CASH, null);
        check("payment history", DatabaseConnection.query(pd::findAll).size() == 3);
        check("income by cash", DatabaseConnection.query(c -> pd.totalByMethodPaise(c, Payment.CASH)) == 750000);
        check("income by UPI", DatabaseConnection.query(c -> pd.totalByMethodPaise(c, Payment.UPI)) == 625000);
        check("no pending bills", s.pendingBills().isEmpty());

        // Cancel, maintenance, history, soft delete
        s.cancelBooking(r2.getId());
        check("cancel booking", s.generateBill(r2.getId()).rental.getStatus().equals(Rental.CANCELLED));
        rejected("cancel twice", () -> s.cancelBooking(r2.getId()));
        s.setMaintenance(bike, true);
        rejected("rent a vehicle under maintenance", () -> s.rentVehicle(bike, asha, t, t));
        check("maintenance vehicle not listed as available",
                DatabaseConnection.query(vd::findAvailable).stream().noneMatch(x -> x.getId() == bike));
        s.setMaintenance(bike, false);
        check("back in service",
                DatabaseConnection.query(c -> vd.findById(c, bike)).getStatus().equals(Vehicle.AVAILABLE));
        check("history by customer ID", DatabaseConnection.query(c -> rd.findByCustomer(c, asha)).size() == 2);
        check("delete customer with history hides the record", !s.deleteCustomer(asha));
        check("history kept after deletion", DatabaseConnection.query(c -> rd.findByCustomer(c, asha)).size() == 2);
        check("delete vehicle with history hides the record", !s.deleteVehicle(bike));
        check("registration can be reused after deletion",
                s.addVehicle(new Vehicle(0, "New Activa", "Scooter", "MH12CD5678", 45000, Vehicle.AVAILABLE)) > 0);
        check("all rental records report", DatabaseConnection.query(rd::findAll).size() == 4);

        // Database-level protection
        databaseRejects("foreign key blocks an orphan rental",
                "INSERT INTO rentals (vehicle_id, customer_id, start_date, end_date, rental_days,"
                + " daily_rate_paise, estimated_paise) VALUES (999, 999, '2030-01-01', '2030-01-01', 1, 1, 1)");
        databaseRejects("check constraint blocks negative charges",
                "UPDATE returns SET total_paise = -1");
        try {
            DatabaseConnection.transaction(con -> {
                vd.insert(con, new Vehicle(0, "Rollback", "Car", "ROLL0001", 100, Vehicle.AVAILABLE));
                throw new SQLException("simulated failure");
            });
        } catch (SQLException expected) {
            // the insert above must have been undone
        }
        check("failed transaction is rolled back",
                DatabaseConnection.query(c -> vd.searchByName(c, "Rollback")).isEmpty());

        Files.deleteIfExists(db);
        System.out.println();
        System.out.println("Passed: " + passed + "   Failed: " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }
}
