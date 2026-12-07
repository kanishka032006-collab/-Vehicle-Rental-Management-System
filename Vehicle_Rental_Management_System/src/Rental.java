import java.time.LocalDate;

/** One rental or advance booking. */
public class Rental {
    public static final String OPEN = "OPEN";
    public static final String RETURNED = "RETURNED";
    public static final String CANCELLED = "CANCELLED";

    private final int id;
    private final int vehicleId;
    private final int customerId;
    private final LocalDate startDate;
    private final LocalDate endDate;
    private final int days;
    private final long dailyRatePaise;
    private final long estimatedPaise;
    private final String status;
    private final String vehicleName;
    private final String customerName;

    public Rental(int id, int vehicleId, int customerId, LocalDate startDate, LocalDate endDate,
                  int days, long dailyRatePaise, long estimatedPaise, String status,
                  String vehicleName, String customerName) {
        this.id = id;
        this.vehicleId = vehicleId;
        this.customerId = customerId;
        this.startDate = startDate;
        this.endDate = endDate;
        this.days = days;
        this.dailyRatePaise = dailyRatePaise;
        this.estimatedPaise = estimatedPaise;
        this.status = status;
        this.vehicleName = vehicleName;
        this.customerName = customerName;
    }

    public int getId() { return id; }
    public int getVehicleId() { return vehicleId; }
    public int getCustomerId() { return customerId; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public int getDays() { return days; }
    public long getDailyRatePaise() { return dailyRatePaise; }
    public long getEstimatedPaise() { return estimatedPaise; }
    public String getStatus() { return status; }
    public String getVehicleName() { return vehicleName; }
    public String getCustomerName() { return customerName; }

    /** Status as shown to the user: an OPEN rental is BOOKED, ACTIVE or OVERDUE. */
    public String displayStatus(LocalDate today) {
        if (!OPEN.equals(status)) {
            return status;
        }
        if (startDate.isAfter(today)) {
            return "BOOKED";
        }
        return endDate.isBefore(today) ? "OVERDUE" : "ACTIVE";
    }
}
