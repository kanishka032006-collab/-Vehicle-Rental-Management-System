/** A vehicle in the fleet. Money is held in paise to avoid rounding errors. */
public class Vehicle {
    public static final String AVAILABLE = "AVAILABLE";
    public static final String RENTED = "RENTED";
    public static final String MAINTENANCE = "MAINTENANCE";

    private final int id;
    private String name;
    private String type;
    private String registrationNo;
    private long dailyRatePaise;
    private final String status;

    public Vehicle(int id, String name, String type, String registrationNo,
                   long dailyRatePaise, String status) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.registrationNo = registrationNo;
        this.dailyRatePaise = dailyRatePaise;
        this.status = status;
    }

    public int getId() { return id; }
    public String getName() { return name; }
    public String getType() { return type; }
    public String getRegistrationNo() { return registrationNo; }
    public long getDailyRatePaise() { return dailyRatePaise; }
    public String getStatus() { return status; }

    public void setName(String name) { this.name = name; }
    public void setType(String type) { this.type = type; }
    public void setRegistrationNo(String registrationNo) { this.registrationNo = registrationNo; }
    public void setDailyRatePaise(long dailyRatePaise) { this.dailyRatePaise = dailyRatePaise; }
}
