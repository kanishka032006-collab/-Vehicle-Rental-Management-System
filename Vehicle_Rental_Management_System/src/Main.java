import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Menu-driven console application. */
public class Main {

    /** One menu action that may touch the database. */
    private interface Action {
        void run() throws SQLException;
    }

    private final ConsoleUI ui = new ConsoleUI();
    private final RentalService service = new RentalService();
    private final VehicleDAO vehicleDAO = new VehicleDAO();
    private final CustomerDAO customerDAO = new CustomerDAO();
    private final RentalDAO rentalDAO = new RentalDAO();
    private final ReturnDAO returnDAO = new ReturnDAO();
    private final PaymentDAO paymentDAO = new PaymentDAO();

    public static void main(String[] args) {
        try {
            Class.forName("org.sqlite.JDBC");
            DatabaseConnection.initializeDatabase();
        } catch (ClassNotFoundException e) {
            System.out.println("[ERROR] SQLite JDBC driver not found. Run setup_jdbc.bat, then run.bat.");
            System.exit(1);
        } catch (SQLException e) {
            System.out.println("[ERROR] Could not open the database: " + e.getMessage());
            System.exit(1);
        }
        new Main().start();
    }

    private void start() {
        try {
            while (true) {
                int choice = ui.menu("VEHICLE RENTAL MANAGEMENT SYSTEM", "Exit",
                        "Vehicle Management", "Customer Management", "Rental Management",
                        "Return Management", "Payment Management", "Reports");
                switch (choice) {
                    case 1: vehicleMenu(); break;
                    case 2: customerMenu(); break;
                    case 3: rentalMenu(); break;
                    case 4: returnMenu(); break;
                    case 5: paymentMenu(); break;
                    case 6: reportMenu(); break;
                    default:
                        ui.line("Thank you. Goodbye!");
                        return;
                }
            }
        } catch (ConsoleUI.InputClosedException e) {
            ui.line("");
            ui.info("Input closed. Exiting.");
        }
    }

    /** Runs an action and turns every failure into a readable message. */
    private void perform(Action action) {
        try {
            service.refreshVehicleStatuses();
            action.run();
        } catch (ConsoleUI.CancelledException e) {
            ui.info("Operation cancelled.");
        } catch (ConsoleUI.InputClosedException e) {
            throw e;
        } catch (RentalService.RuleException e) {
            ui.error(e.getMessage());
        } catch (SQLException e) {
            ui.error("Database error, nothing was changed: " + e.getMessage());
        } catch (RuntimeException e) {
            ui.error("Unexpected error: " + e);
        }
    }

    private void formHint() {
        ui.line("(Type :q at any prompt to cancel.)");
    }

    // ================================================================ vehicles

    private void vehicleMenu() {
        while (true) {
            switch (ui.menu("VEHICLE MANAGEMENT", "Back", "Add Vehicle", "Display All Vehicles",
                    "Update Vehicle", "Delete Vehicle", "Search Vehicle (ID or Name)", "Manage Availability")) {
                case 1: perform(this::addVehicle); break;
                case 2: perform(() -> showVehicles(DatabaseConnection.query(vehicleDAO::findAll))); break;
                case 3: perform(this::updateVehicle); break;
                case 4: perform(this::deleteVehicle); break;
                case 5: perform(this::searchVehicle); break;
                case 6: perform(this::manageAvailability); break;
                default: return;
            }
        }
    }

    private static final String VEHICLE_NAME_HELP = "Enter 1-50 characters.";
    private static final String REG_REGEX = "[A-Za-z0-9][A-Za-z0-9 -]{3,14}";
    private static final String REG_HELP = "Enter 4-15 letters, digits, spaces or hyphens.";

    private void addVehicle() throws SQLException {
        formHint();
        String name = ui.readText("Vehicle name", 50);
        String type = ui.readText("Type (Car/Bike/Scooter/Van...)", 20);
        String reg = ui.readMatching("Registration number", null, REG_REGEX, REG_HELP).toUpperCase();
        long rate = ui.readMoney("Daily rate (Rs.)", null);
        int id = service.addVehicle(new Vehicle(0, name, type, reg, rate, Vehicle.AVAILABLE));
        ui.success("Vehicle added with ID " + id + ".");
    }

    private Vehicle askVehicle() throws SQLException {
        int id = ui.readId("Vehicle ID");
        Vehicle v = DatabaseConnection.query(con -> vehicleDAO.findById(con, id));
        if (v == null) {
            throw new RentalService.RuleException("No vehicle found with ID " + id + ".");
        }
        return v;
    }

    private void updateVehicle() throws SQLException {
        formHint();
        Vehicle v = askVehicle();
        ui.line("Press Enter to keep the value shown in [brackets].");
        v.setName(ui.readMatching("Vehicle name", v.getName(), ".{1,50}", VEHICLE_NAME_HELP));
        v.setType(ui.readMatching("Type", v.getType(), ".{1,20}", "Enter 1-20 characters."));
        v.setRegistrationNo(ui.readMatching("Registration number", v.getRegistrationNo(), REG_REGEX, REG_HELP)
                .toUpperCase());
        v.setDailyRatePaise(ui.readMoney("Daily rate (Rs.)", v.getDailyRatePaise()));
        service.updateVehicle(v);
        ui.success("Vehicle updated. Existing rentals keep the rate they were booked at.");
    }

    private void deleteVehicle() throws SQLException {
        formHint();
        Vehicle v = askVehicle();
        if (!ui.confirm("Delete " + v.getName() + " (" + v.getRegistrationNo() + ")?")) {
            ui.info("Nothing deleted.");
            return;
        }
        boolean removed = service.deleteVehicle(v.getId());
        ui.success(removed ? "Vehicle deleted." : "Vehicle deleted. Its past rental records are kept.");
    }

    private void searchVehicle() throws SQLException {
        formHint();
        String text = ui.readText("Enter vehicle ID or part of the name", 50);
        List<Vehicle> found = DatabaseConnection.query(con -> {
            if (text.matches("[0-9]{1,9}")) {
                Vehicle v = vehicleDAO.findById(con, Integer.parseInt(text));
                if (v != null) {
                    List<Vehicle> one = new ArrayList<>();
                    one.add(v);
                    return one;
                }
            }
            return vehicleDAO.searchByName(con, text);
        });
        showVehicles(found);
    }

    private void manageAvailability() throws SQLException {
        formHint();
        Vehicle v = askVehicle();
        ui.field("Current status", v.getStatus());
        ui.line("  1. Mark as AVAILABLE (back in service)");
        ui.line("  2. Mark as MAINTENANCE (not rentable)");
        String choice = ui.readMatching("Choose 1 or 2", null, "[12]", "Please type 1 or 2.");
        service.setMaintenance(v.getId(), choice.equals("2"));
        Vehicle after = DatabaseConnection.query(con -> vehicleDAO.findById(con, v.getId()));
        ui.success(after.getName() + " is now " + after.getStatus() + ".");
    }

    private void showVehicles(List<Vehicle> list) {
        List<String[]> rows = new ArrayList<>();
        for (Vehicle v : list) {
            rows.add(new String[] {String.valueOf(v.getId()), v.getName(), v.getType(), v.getRegistrationNo(),
                    ConsoleUI.money(v.getDailyRatePaise()), v.getStatus()});
        }
        ui.table(new String[] {"ID", "Name", "Type", "Reg. No", "Rate/Day", "Status"}, rows);
    }

    // ================================================================ customers

    private void customerMenu() {
        while (true) {
            switch (ui.menu("CUSTOMER MANAGEMENT", "Back", "Register Customer", "View All Customers",
                    "Update Customer", "Search Customer (ID or Name)", "Delete Customer")) {
                case 1: perform(this::registerCustomer); break;
                case 2: perform(() -> showCustomers(DatabaseConnection.query(customerDAO::findAll))); break;
                case 3: perform(this::updateCustomer); break;
                case 4: perform(this::searchCustomer); break;
                case 5: perform(this::deleteCustomer); break;
                default: return;
            }
        }
    }

    private static final String PHONE_REGEX = "[0-9]{10}";
    private static final String PHONE_HELP = "Phone number must be exactly 10 digits.";
    private static final String EMAIL_REGEX = "|-|[^@\\s]+@[^@\\s]+\\.[^@\\s]+";
    private static final String EMAIL_HELP = "Enter a valid email such as name@example.com.";
    private static final String LICENSE_REGEX = "[A-Za-z0-9][A-Za-z0-9 -]{4,19}";
    private static final String LICENSE_HELP = "Enter 5-20 letters, digits, spaces or hyphens.";

    private void registerCustomer() throws SQLException {
        formHint();
        String name = ui.readMatching("Full name", null, "[\\p{L}][\\p{L}\\p{M} .'-]{0,49}",
                "Name must start with a letter and contain letters, spaces, . ' or - only.");
        String phone = ui.readMatching("Phone (10 digits)", null, PHONE_REGEX, PHONE_HELP);
        String email = ui.readMatching("Email (Enter to skip)", null, EMAIL_REGEX, EMAIL_HELP);
        String license = ui.readMatching("Driving licence no", null, LICENSE_REGEX, LICENSE_HELP).toUpperCase();
        String address = ui.readText("Address", 100);
        int id = service.registerCustomer(
                new Customer(0, name, phone, email.equals("-") ? "" : email, license, address));
        ui.success("Customer registered with ID " + id + ".");
    }

    private Customer askCustomer() throws SQLException {
        int id = ui.readId("Customer ID");
        Customer c = DatabaseConnection.query(con -> customerDAO.findById(con, id));
        if (c == null) {
            throw new RentalService.RuleException("No customer found with ID " + id + ".");
        }
        return c;
    }

    private void updateCustomer() throws SQLException {
        formHint();
        Customer c = askCustomer();
        ui.line("Press Enter to keep the value shown in [brackets].");
        c.setName(ui.readMatching("Full name", c.getName(), "[\\p{L}][\\p{L}\\p{M} .'-]{0,49}",
                "Name must start with a letter and contain letters, spaces, . ' or - only."));
        c.setPhone(ui.readMatching("Phone", c.getPhone(), PHONE_REGEX, PHONE_HELP));
        String email = ui.readMatching("Email (- to remove)", c.getEmail(), EMAIL_REGEX, EMAIL_HELP);
        c.setEmail(email.equals("-") ? "" : email);
        c.setLicenseNo(ui.readMatching("Driving licence no", c.getLicenseNo(), LICENSE_REGEX, LICENSE_HELP)
                .toUpperCase());
        c.setAddress(ui.readMatching("Address", c.getAddress(), ".{1,100}", "Enter 1-100 characters."));
        service.updateCustomer(c);
        ui.success("Customer updated.");
    }

    private void searchCustomer() throws SQLException {
        formHint();
        String text = ui.readText("Enter customer ID or part of the name", 50);
        List<Customer> found = DatabaseConnection.query(con -> {
            if (text.matches("[0-9]{1,9}")) {
                Customer c = customerDAO.findById(con, Integer.parseInt(text));
                if (c != null) {
                    List<Customer> one = new ArrayList<>();
                    one.add(c);
                    return one;
                }
            }
            return customerDAO.searchByName(con, text);
        });
        showCustomers(found);
    }

    private void deleteCustomer() throws SQLException {
        formHint();
        Customer c = askCustomer();
        if (!ui.confirm("Delete customer " + c.getName() + "?")) {
            ui.info("Nothing deleted.");
            return;
        }
        boolean removed = service.deleteCustomer(c.getId());
        ui.success(removed ? "Customer deleted." : "Customer deleted. Past rental records are kept.");
    }

    private void showCustomers(List<Customer> list) {
        List<String[]> rows = new ArrayList<>();
        for (Customer c : list) {
            rows.add(new String[] {String.valueOf(c.getId()), c.getName(), c.getPhone(),
                    c.getEmail().isEmpty() ? "-" : c.getEmail(), c.getLicenseNo(), c.getAddress()});
        }
        ui.table(new String[] {"ID", "Name", "Phone", "Email", "Licence No", "Address"}, rows);
    }

    // ================================================================ rentals

    private void rentalMenu() {
        while (true) {
            switch (ui.menu("RENTAL MANAGEMENT", "Back", "Rent a Vehicle", "View Open Rentals and Bookings",
                    "Cancel a Booking")) {
                case 1: perform(this::rentVehicle); break;
                case 2: perform(() -> showRentals(DatabaseConnection.query(rentalDAO::findOpen))); break;
                case 3: perform(this::cancelBooking); break;
                default: return;
            }
        }
    }

    private void rentVehicle() throws SQLException {
        formHint();
        showVehicles(DatabaseConnection.query(vehicleDAO::findAll));
        ui.line("A RENTED vehicle can still be booked for dates that are free.");
        Vehicle v = askVehicle();
        Customer c = askCustomer();
        LocalDate start = ui.readDate("Start date", service.today());
        service.checkStartDate(start);
        LocalDate end = ui.readDate("End date", null);
        Rental quote = service.quote(v.getId(), c.getId(), start, end);
        ui.separator();
        ui.field("Vehicle", v.getName() + " (" + v.getRegistrationNo() + ")");
        ui.field("Customer", c.getName());
        ui.field("Period", start + " to " + end);
        ui.field("Duration", quote.getDays() + " day(s)");
        ui.field("Rate per day", ConsoleUI.money(quote.getDailyRatePaise()));
        ui.field("Rental charges", ConsoleUI.money(quote.getEstimatedPaise()));
        ui.separator();
        if (!ui.confirm("Confirm this rental?")) {
            ui.info("Rental not saved.");
            return;
        }
        Rental saved = service.rentVehicle(v.getId(), c.getId(), start, end);
        ui.success("Rental #" + saved.getId() + " saved (" + saved.displayStatus(service.today()) + ").");
    }

    private void cancelBooking() throws SQLException {
        formHint();
        showRentals(DatabaseConnection.query(rentalDAO::findOpen));
        int id = ui.readId("Rental ID to cancel");
        if (!ui.confirm("Cancel booking #" + id + "?")) {
            ui.info("Booking kept.");
            return;
        }
        service.cancelBooking(id);
        ui.success("Booking #" + id + " cancelled.");
    }

    private void showRentals(List<Rental> list) {
        List<String[]> rows = new ArrayList<>();
        for (Rental r : list) {
            rows.add(new String[] {String.valueOf(r.getId()), r.getVehicleName(), r.getCustomerName(),
                    r.getStartDate().toString(), r.getEndDate().toString(), String.valueOf(r.getDays()),
                    ConsoleUI.money(r.getEstimatedPaise()), r.displayStatus(service.today())});
        }
        ui.table(new String[] {"ID", "Vehicle", "Customer", "Start", "End", "Days", "Charges", "Status"}, rows);
    }

    // ================================================================ returns

    private void returnMenu() {
        while (true) {
            switch (ui.menu("RETURN MANAGEMENT", "Back", "Return a Vehicle", "View Return Records")) {
                case 1: perform(this::returnVehicle); break;
                case 2: perform(this::showReturns); break;
                default: return;
            }
        }
    }

    private void returnVehicle() throws SQLException {
        formHint();
        List<Rental> out = DatabaseConnection.query(con -> rentalDAO.findCurrentlyRented(con, service.today()));
        showRentals(out);
        if (out.isEmpty()) {
            return;
        }
        int id = ui.readId("Rental ID to return");
        Rental rental = service.requireReturnable(id);
        LocalDate date = ui.readDate("Return date", service.today());
        ReturnRecord preview = service.previewReturn(id, date);
        ui.separator();
        ui.field("Vehicle", rental.getVehicleName());
        ui.field("Customer", rental.getCustomerName());
        ui.field("Due date", rental.getEndDate());
        ui.field("Return date", date);
        ui.field("Rental charges", ConsoleUI.money(preview.getBasePaise()));
        ui.field("Late days", preview.getLateDays());
        ui.field("Late charges", ConsoleUI.money(preview.getLateFeePaise())
                + " (" + RentalService.LATE_FEE_PERCENT + "% of daily rate per late day)");
        ui.field("TOTAL AMOUNT", ConsoleUI.money(preview.getTotalPaise()));
        ui.separator();
        if (!ui.confirm("Confirm return?")) {
            ui.info("Return not saved.");
            return;
        }
        service.returnVehicle(id, date);
        ui.success("Vehicle returned. Record the payment under Payment Management.");
    }

    private void showReturns() throws SQLException {
        List<String[]> rows = new ArrayList<>();
        for (ReturnRecord r : DatabaseConnection.query(returnDAO::findAll)) {
            rows.add(new String[] {String.valueOf(r.getId()), String.valueOf(r.getRentalId()),
                    r.getReturnDate().toString(), String.valueOf(r.getLateDays()),
                    ConsoleUI.money(r.getBasePaise()), ConsoleUI.money(r.getLateFeePaise()),
                    ConsoleUI.money(r.getTotalPaise())});
        }
        ui.table(new String[] {"ID", "Rental", "Returned On", "Late Days", "Rental Amt", "Late Fee", "Total"}, rows);
    }

    // ================================================================ payments

    private void paymentMenu() {
        while (true) {
            switch (ui.menu("PAYMENT MANAGEMENT", "Back", "Generate Rental Bill", "Record Payment",
                    "Payment History", "Pending Dues")) {
                case 1: perform(this::generateBill); break;
                case 2: perform(this::recordPayment); break;
                case 3: perform(this::showPayments); break;
                case 4: perform(this::showPending); break;
                default: return;
            }
        }
    }

    private void generateBill() throws SQLException {
        formHint();
        printBill(service.generateBill(ui.readId("Rental ID")));
    }

    private void printBill(RentalService.Bill b) {
        Rental r = b.rental;
        ui.heading("RENTAL BILL - Rental #" + r.getId());
        ui.field("Customer", r.getCustomerName() + " (ID " + r.getCustomerId() + ")");
        if (b.customerOrNull != null) {
            ui.field("Phone", b.customerOrNull.getPhone());
        }
        ui.field("Vehicle", r.getVehicleName() + " (ID " + r.getVehicleId() + ")");
        ui.field("Period", r.getStartDate() + " to " + r.getEndDate() + " (" + r.getDays() + " day(s))");
        ui.field("Rate per day", ConsoleUI.money(r.getDailyRatePaise()));
        ui.field("Status", r.displayStatus(service.today()));
        ui.separator();
        if (Rental.CANCELLED.equals(r.getStatus())) {
            ui.info("This booking was cancelled. Nothing is payable.");
            return;
        }
        if (b.returnOrNull == null) {
            ui.field("Estimated amount", ConsoleUI.money(b.totalPaise));
            ui.info("Estimate only. The final bill is created when the vehicle is returned.");
            return;
        }
        ui.field("Returned on", b.returnOrNull.getReturnDate());
        ui.field("Rental charges", ConsoleUI.money(b.returnOrNull.getBasePaise()));
        ui.field("Late charges", ConsoleUI.money(b.returnOrNull.getLateFeePaise())
                + " (" + b.returnOrNull.getLateDays() + " late day(s))");
        ui.field("TOTAL AMOUNT", ConsoleUI.money(b.totalPaise));
        ui.field("Amount paid", ConsoleUI.money(b.paidPaise));
        ui.field("BALANCE DUE", ConsoleUI.money(b.duePaise));
        ui.field("Payment status", b.duePaise == 0 ? "PAID" : b.paidPaise == 0 ? "UNPAID" : "PARTLY PAID");
        ui.separator();
    }

    private void recordPayment() throws SQLException {
        formHint();
        showPending();
        if (service.pendingBills().isEmpty()) {
            return;
        }
        int id = ui.readId("Rental ID");
        RentalService.Bill bill = service.requirePayable(id);
        ui.field("Balance due", ConsoleUI.money(bill.duePaise));
        long amount = ui.readMoney("Amount received (Enter = full balance)", bill.duePaise);
        while (amount > bill.duePaise) {
            ui.error("Amount is more than the balance due (" + ConsoleUI.money(bill.duePaise) + ").");
            amount = ui.readMoney("Amount received (Enter = full balance)", bill.duePaise);
        }
        ui.line("  1. Cash");
        ui.line("  2. UPI");
        boolean upi = ui.readMatching("Payment method", null, "[12]", "Please type 1 or 2.").equals("2");
        String reference = upi ? ui.readMatching("UPI transaction reference", null, "[A-Za-z0-9]{6,35}",
                "Reference must be 6-35 letters or digits.") : null;
        Payment p = service.recordPayment(id, amount, upi ? Payment.UPI : Payment.CASH, reference);
        ui.success("Payment #" + p.getId() + " of " + ConsoleUI.money(p.getAmountPaise()) + " recorded.");
        printBill(service.generateBill(id));
    }

    private void showPayments() throws SQLException {
        List<String[]> rows = new ArrayList<>();
        for (Payment p : DatabaseConnection.query(paymentDAO::findAll)) {
            rows.add(new String[] {String.valueOf(p.getId()), String.valueOf(p.getRentalId()),
                    ConsoleUI.money(p.getAmountPaise()), p.getMethod(),
                    p.getUpiReference() == null ? "-" : p.getUpiReference(), p.getPaidAt()});
        }
        ui.table(new String[] {"ID", "Rental", "Amount", "Method", "UPI Reference", "Paid At"}, rows);
    }

    private void showPending() throws SQLException {
        List<String[]> rows = new ArrayList<>();
        for (RentalService.Bill b : service.pendingBills()) {
            rows.add(new String[] {String.valueOf(b.rental.getId()), b.rental.getCustomerName(),
                    ConsoleUI.money(b.totalPaise), ConsoleUI.money(b.paidPaise), ConsoleUI.money(b.duePaise)});
        }
        ui.line("Pending dues:");
        ui.table(new String[] {"Rental", "Customer", "Total", "Paid", "Due"}, rows);
    }

    // ================================================================ reports

    private void reportMenu() {
        while (true) {
            switch (ui.menu("REPORTS", "Back", "All Rental Records", "Currently Rented Vehicles",
                    "Available Vehicles", "Total Rental Income", "Rental History by Customer ID")) {
                case 1: perform(() -> showRentals(DatabaseConnection.query(rentalDAO::findAll))); break;
                case 2: perform(() -> showRentals(DatabaseConnection.query(
                        con -> rentalDAO.findCurrentlyRented(con, service.today())))); break;
                case 3: perform(() -> showVehicles(DatabaseConnection.query(vehicleDAO::findAvailable))); break;
                case 4: perform(this::showIncome); break;
                case 5: perform(this::customerHistory); break;
                default: return;
            }
        }
    }

    private void showIncome() throws SQLException {
        long cash = DatabaseConnection.query(con -> paymentDAO.totalByMethodPaise(con, Payment.CASH));
        long upi = DatabaseConnection.query(con -> paymentDAO.totalByMethodPaise(con, Payment.UPI));
        long billed = DatabaseConnection.query(returnDAO::totalBilledPaise);
        ui.heading("RENTAL INCOME");
        ui.field("Received by cash", ConsoleUI.money(cash));
        ui.field("Received by UPI", ConsoleUI.money(upi));
        ui.field("TOTAL INCOME", ConsoleUI.money(cash + upi));
        ui.separator();
        ui.field("Total billed", ConsoleUI.money(billed));
        ui.field("Outstanding", ConsoleUI.money(billed - cash - upi));
    }

    private void customerHistory() throws SQLException {
        formHint();
        // Deleted customers can still be looked up, because their history is kept.
        int id = ui.readId("Customer ID");
        List<Rental> history = DatabaseConnection.query(con -> rentalDAO.findByCustomer(con, id));
        if (history.isEmpty()) {
            if (DatabaseConnection.query(con -> customerDAO.findById(con, id)) == null) {
                ui.error("No customer found with ID " + id + ".");
            } else {
                ui.info("This customer has no rentals yet.");
            }
            return;
        }
        ui.line("Rental history of " + history.get(0).getCustomerName() + " (ID " + id + "):");
        showRentals(history);
    }
}
