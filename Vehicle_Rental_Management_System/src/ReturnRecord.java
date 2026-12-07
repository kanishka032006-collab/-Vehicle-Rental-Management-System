import java.time.LocalDate;

/** The saved result of returning a vehicle: the final charges. */
public class ReturnRecord {
    private final int id;
    private final int rentalId;
    private final LocalDate returnDate;
    private final int lateDays;
    private final long basePaise;
    private final long lateFeePaise;

    public ReturnRecord(int id, int rentalId, LocalDate returnDate, int lateDays,
                        long basePaise, long lateFeePaise) {
        if (lateDays < 0 || basePaise < 0 || lateFeePaise < 0) {
            throw new IllegalArgumentException("Rental charges cannot be negative.");
        }
        this.id = id;
        this.rentalId = rentalId;
        this.returnDate = returnDate;
        this.lateDays = lateDays;
        this.basePaise = basePaise;
        this.lateFeePaise = lateFeePaise;
    }

    public int getId() { return id; }
    public int getRentalId() { return rentalId; }
    public LocalDate getReturnDate() { return returnDate; }
    public int getLateDays() { return lateDays; }
    public long getBasePaise() { return basePaise; }
    public long getLateFeePaise() { return lateFeePaise; }
    public long getTotalPaise() { return basePaise + lateFeePaise; }
}
