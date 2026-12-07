import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Business rules. Every change that touches more than one row or depends on a
 * check runs inside a single database transaction.
 */
public class RentalService {

    /** A request that breaks a business rule. The message is shown to the user. */
    public static class RuleException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public RuleException(String message) {
            super(message);
        }
    }

    /** Everything needed to print a bill. */
    public static class Bill {
        public Rental rental;
        public Customer customerOrNull;
        public ReturnRecord returnOrNull;
        public List<Payment> payments;
        public long totalPaise;
        public long paidPaise;
        public long duePaise;
    }

    /** Late days are charged at 150% of the daily rate. */
    public static final int LATE_FEE_PERCENT = 150;
    public static final int MAX_RENTAL_DAYS = 365;
    public static final int MAX_BACKDATE_DAYS = 30;
    public static final int MAX_ADVANCE_DAYS = 365;

    private final VehicleDAO vehicles = new VehicleDAO();
    private final CustomerDAO customers = new CustomerDAO();
    private final RentalDAO rentals = new RentalDAO();
    private final ReturnDAO returns = new ReturnDAO();
    private final PaymentDAO payments = new PaymentDAO();

    public LocalDate today() {
        return LocalDate.now();
    }

    public void refreshVehicleStatuses() throws SQLException {
        DatabaseConnection.transaction(con -> {
            rentals.syncVehicleStatuses(con, today());
            return null;
        });
    }

    // ---------------------------------------------------------------- vehicles

    public int addVehicle(Vehicle v) throws SQLException {
        return DatabaseConnection.transaction(con -> {
            checkVehicle(con, v);
            return vehicles.insert(con, v);
        });
    }

    public void updateVehicle(Vehicle v) throws SQLException {
        DatabaseConnection.transaction(con -> {
            requireVehicle(con, v.getId());
            checkVehicle(con, v);
            vehicles.update(con, v);
            return null;
        });
    }

    /** Returns true if removed completely, false if hidden to preserve history. */
    public boolean deleteVehicle(int id) throws SQLException {
        return DatabaseConnection.transaction(con -> {
            requireVehicle(con, id);
            if (rentals.countForVehicle(con, id, true) > 0) {
                throw new RuleException("Cannot delete: this vehicle has an open rental or booking.");
            }
            if (rentals.countForVehicle(con, id, false) > 0) {
                vehicles.deactivate(con, id);
                return false;
            }
            vehicles.delete(con, id);
            return true;
        });
    }

    /** Puts a vehicle into maintenance, or back into service. */
    public void setMaintenance(int id, boolean underMaintenance) throws SQLException {
        DatabaseConnection.transaction(con -> {
            requireVehicle(con, id);
            if (underMaintenance && rentals.countForVehicle(con, id, true) > 0) {
                throw new RuleException("This vehicle has an open rental or booking. "
                        + "Return or cancel it first.");
            }
            vehicles.updateStatus(con, id, underMaintenance ? Vehicle.MAINTENANCE : Vehicle.AVAILABLE);
            rentals.syncVehicleStatuses(con, today());
            return null;
        });
    }

    // ---------------------------------------------------------------- customers

    public int registerCustomer(Customer c) throws SQLException {
        return DatabaseConnection.transaction(con -> {
            checkCustomer(con, c);
            return customers.insert(con, c);
        });
    }

    public void updateCustomer(Customer c) throws SQLException {
        DatabaseConnection.transaction(con -> {
            requireCustomer(con, c.getId());
            checkCustomer(con, c);
            customers.update(con, c);
            return null;
        });
    }

    /** Returns true if removed completely, false if hidden to preserve history. */
    public boolean deleteCustomer(int id) throws SQLException {
        return DatabaseConnection.transaction(con -> {
            requireCustomer(con, id);
            if (rentals.countForCustomer(con, id, true) > 0) {
                throw new RuleException("Cannot delete: this customer has an open rental or booking.");
            }
            for (Rental r : rentals.findByCustomer(con, id)) {
                if (buildBill(con, r).duePaise > 0 && Rental.RETURNED.equals(r.getStatus())) {
                    throw new RuleException("Cannot delete: rental #" + r.getId() + " still has an unpaid amount.");
                }
            }
            if (rentals.countForCustomer(con, id, false) > 0) {
                customers.deactivate(con, id);
                return false;
            }
            customers.delete(con, id);
            return true;
        });
    }

    // ---------------------------------------------------------------- rentals

    /** Inclusive day count: renting from the 5th to the 5th is one day. */
    public int rentalDays(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) {
            throw new RuleException("End date cannot be before the start date.");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > MAX_RENTAL_DAYS) {
            throw new RuleException("A rental cannot be longer than " + MAX_RENTAL_DAYS + " days.");
        }
        return (int) days;
    }

    public void checkStartDate(LocalDate start) {
        if (start.isBefore(today().minusDays(MAX_BACKDATE_DAYS))) {
            throw new RuleException("Start date cannot be more than " + MAX_BACKDATE_DAYS + " days in the past.");
        }
        if (start.isAfter(today().plusDays(MAX_ADVANCE_DAYS))) {
            throw new RuleException("Bookings can be made at most " + MAX_ADVANCE_DAYS + " days ahead.");
        }
    }

    /** Throws if the vehicle cannot be rented for these dates; otherwise returns a quote. */
    public Rental quote(int vehicleId, int customerId, LocalDate start, LocalDate end) throws SQLException {
        return DatabaseConnection.query(con -> prepareRental(con, vehicleId, customerId, start, end));
    }

    public Rental rentVehicle(int vehicleId, int customerId, LocalDate start, LocalDate end)
            throws SQLException {
        return DatabaseConnection.transaction(con -> {
            // Checked again inside the transaction to prevent double booking.
            Rental draft = prepareRental(con, vehicleId, customerId, start, end);
            int id = rentals.insert(con, draft);
            rentals.syncVehicleStatuses(con, today());
            return rentals.findById(con, id);
        });
    }

    /** Cancels a booking that has not started, or one blocked by an unreturned earlier rental. */
    public void cancelBooking(int rentalId) throws SQLException {
        DatabaseConnection.transaction(con -> {
            Rental r = requireRental(con, rentalId);
            if (!Rental.OPEN.equals(r.getStatus())) {
                throw new RuleException("Rental #" + rentalId + " is already " + r.getStatus() + ".");
            }
            if (r.getStartDate().isBefore(today()) && rentals.findEarlierOpen(con, r) == null) {
                throw new RuleException("This rental has already started. Use Return Vehicle instead.");
            }
            rentals.updateStatus(con, rentalId, Rental.CANCELLED);
            rentals.syncVehicleStatuses(con, today());
            return null;
        });
    }

    // ---------------------------------------------------------------- returns

    /** Calculates the charges for a return without saving anything. */
    public ReturnRecord previewReturn(int rentalId, LocalDate returnDate) throws SQLException {
        return DatabaseConnection.query(con -> calculateReturn(con, rentalId, returnDate));
    }

    /** Saves the return, closes the rental and frees the vehicle in one transaction. */
    public ReturnRecord returnVehicle(int rentalId, LocalDate returnDate) throws SQLException {
        return DatabaseConnection.transaction(con -> {
            ReturnRecord record = calculateReturn(con, rentalId, returnDate);
            returns.insert(con, record);
            rentals.updateStatus(con, rentalId, Rental.RETURNED);
            rentals.syncVehicleStatuses(con, today());
            return returns.findByRentalId(con, rentalId);
        });
    }

    /** Checks that a rental can be returned today and gives it back. */
    public Rental requireReturnable(int rentalId) throws SQLException {
        return DatabaseConnection.query(con -> requireReturnable(con, rentalId));
    }

    // ---------------------------------------------------------------- payments

    public Bill generateBill(int rentalId) throws SQLException {
        return DatabaseConnection.query(con -> buildBill(con, requireRental(con, rentalId)));
    }

    public Payment recordPayment(int rentalId, long amountPaise, String method, String upiReference)
            throws SQLException {
        return DatabaseConnection.transaction(con -> {
            Bill bill = requirePayable(con, rentalId);
            if (amountPaise <= 0) {
                throw new RuleException("Payment amount must be greater than zero.");
            }
            if (amountPaise > bill.duePaise) {
                throw new RuleException("Amount is more than the balance due ("
                        + ConsoleUI.money(bill.duePaise) + ").");
            }
            if (!Payment.CASH.equals(method) && !Payment.UPI.equals(method)) {
                throw new RuleException("Payment method must be CASH or UPI.");
            }
            String reference = null;
            if (Payment.UPI.equals(method)) {
                if (upiReference == null || !upiReference.matches("[A-Za-z0-9]{6,35}")) {
                    throw new RuleException("UPI transaction reference must be 6-35 letters or digits.");
                }
                reference = upiReference.toUpperCase();
                if (payments.referenceExists(con, reference)) {
                    throw new RuleException("This UPI reference has already been recorded.");
                }
            }
            String now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            int id = payments.insert(con, new Payment(0, rentalId, amountPaise, method, reference, now));
            return new Payment(id, rentalId, amountPaise, method, reference, now);
        });
    }

    /** Bills of returned rentals that still have money due. */
    public List<Bill> pendingBills() throws SQLException {
        return DatabaseConnection.query(con -> {
            List<Bill> pending = new ArrayList<>();
            for (Rental r : rentals.findAll(con)) {
                if (Rental.RETURNED.equals(r.getStatus())) {
                    Bill bill = buildBill(con, r);
                    if (bill.duePaise > 0) {
                        pending.add(bill);
                    }
                }
            }
            return pending;
        });
    }

    // ---------------------------------------------------------------- helpers

    private void checkVehicle(Connection con, Vehicle v) throws SQLException {
        if (v.getName().trim().isEmpty() || v.getType().trim().isEmpty()
                || v.getRegistrationNo().trim().isEmpty()) {
            throw new RuleException("Vehicle name, type and registration number are required.");
        }
        if (v.getDailyRatePaise() <= 0) {
            throw new RuleException("Daily rate must be greater than zero.");
        }
        if (vehicles.registrationExists(con, v.getRegistrationNo(), v.getId())) {
            throw new RuleException("Another vehicle already has registration " + v.getRegistrationNo() + ".");
        }
    }

    private void checkCustomer(Connection con, Customer c) throws SQLException {
        if (c.getName().trim().isEmpty() || c.getAddress().trim().isEmpty()
                || c.getLicenseNo().trim().isEmpty()) {
            throw new RuleException("Name, driving licence and address are required.");
        }
        if (!c.getPhone().matches("[0-9]{10}")) {
            throw new RuleException("Phone number must be exactly 10 digits.");
        }
        if (customers.phoneExists(con, c.getPhone(), c.getId())) {
            throw new RuleException("Another customer already uses phone " + c.getPhone() + ".");
        }
        if (customers.licenseExists(con, c.getLicenseNo(), c.getId())) {
            throw new RuleException("Another customer already uses licence " + c.getLicenseNo() + ".");
        }
    }

    private Vehicle requireVehicle(Connection con, int id) throws SQLException {
        Vehicle v = vehicles.findById(con, id);
        if (v == null) {
            throw new RuleException("No vehicle found with ID " + id + ".");
        }
        return v;
    }

    private Customer requireCustomer(Connection con, int id) throws SQLException {
        Customer c = customers.findById(con, id);
        if (c == null) {
            throw new RuleException("No customer found with ID " + id + ".");
        }
        return c;
    }

    private Rental requireRental(Connection con, int id) throws SQLException {
        Rental r = rentals.findById(con, id);
        if (r == null) {
            throw new RuleException("No rental found with ID " + id + ".");
        }
        return r;
    }

    private Rental prepareRental(Connection con, int vehicleId, int customerId,
                                 LocalDate start, LocalDate end) throws SQLException {
        Vehicle v = requireVehicle(con, vehicleId);
        Customer c = requireCustomer(con, customerId);
        checkStartDate(start);
        int days = rentalDays(start, end);
        if (Vehicle.MAINTENANCE.equals(v.getStatus())) {
            throw new RuleException(v.getName() + " is under maintenance and cannot be rented.");
        }
        Rental clash = rentals.findConflict(con, vehicleId, start, end, today());
        if (clash != null) {
            throw new RuleException("Vehicle not available: rental #" + clash.getId() + " covers "
                    + clash.getStartDate() + " to " + clash.getEndDate()
                    + ("OVERDUE".equals(clash.displayStatus(today())) ? " and is overdue" : "") + ".");
        }
        long total = Math.multiplyExact(v.getDailyRatePaise(), (long) days);
        return new Rental(0, vehicleId, customerId, start, end, days, v.getDailyRatePaise(),
                total, Rental.OPEN, v.getName(), c.getName());
    }

    private Rental requireReturnable(Connection con, int rentalId) throws SQLException {
        Rental r = requireRental(con, rentalId);
        if (!Rental.OPEN.equals(r.getStatus())) {
            throw new RuleException("Rental #" + rentalId + " is already " + r.getStatus() + ".");
        }
        if (r.getStartDate().isAfter(today())) {
            throw new RuleException("Rental #" + rentalId + " has not started yet. Cancel the booking instead.");
        }
        Rental earlier = rentals.findEarlierOpen(con, r);
        if (earlier != null) {
            throw new RuleException("Rental #" + earlier.getId() + " of the same vehicle has not been returned.");
        }
        return r;
    }

    private ReturnRecord calculateReturn(Connection con, int rentalId, LocalDate returnDate)
            throws SQLException {
        Rental r = requireReturnable(con, rentalId);
        if (returnDate.isBefore(r.getStartDate())) {
            throw new RuleException("Return date cannot be before the start date " + r.getStartDate() + ".");
        }
        if (returnDate.isAfter(today())) {
            throw new RuleException("Return date cannot be in the future.");
        }
        // The booked period is charged in full, even if the vehicle comes back early.
        int lateDays = (int) Math.max(0, ChronoUnit.DAYS.between(r.getEndDate(), returnDate));
        long lateFee = Math.multiplyExact(r.getDailyRatePaise(), (long) lateDays * LATE_FEE_PERCENT) / 100;
        return new ReturnRecord(0, rentalId, returnDate, lateDays, r.getEstimatedPaise(), lateFee);
    }

    private Bill requirePayable(Connection con, int rentalId) throws SQLException {
        Bill bill = buildBill(con, requireRental(con, rentalId));
        if (!Rental.RETURNED.equals(bill.rental.getStatus())) {
            throw new RuleException("Payment can be recorded only after the vehicle is returned.");
        }
        if (bill.duePaise == 0) {
            throw new RuleException("Rental #" + rentalId + " is already fully paid.");
        }
        return bill;
    }

    /** Checks that money can be taken for this rental and gives back its bill. */
    public Bill requirePayable(int rentalId) throws SQLException {
        return DatabaseConnection.query(con -> requirePayable(con, rentalId));
    }

    private Bill buildBill(Connection con, Rental r) throws SQLException {
        Bill bill = new Bill();
        bill.rental = r;
        bill.customerOrNull = customers.findById(con, r.getCustomerId());
        bill.returnOrNull = returns.findByRentalId(con, r.getId());
        bill.payments = payments.findByRentalId(con, r.getId());
        bill.paidPaise = payments.paidForRentalPaise(con, r.getId());
        if (bill.returnOrNull != null) {
            bill.totalPaise = bill.returnOrNull.getTotalPaise();
        } else if (Rental.OPEN.equals(r.getStatus())) {
            bill.totalPaise = r.getEstimatedPaise();
        }
        bill.duePaise = Math.max(0, bill.totalPaise - bill.paidPaise);
        return bill;
    }
}
