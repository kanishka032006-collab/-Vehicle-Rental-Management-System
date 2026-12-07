/** A payment received against a returned rental. */
public class Payment {
    public static final String CASH = "CASH";
    public static final String UPI = "UPI";

    private final int id;
    private final int rentalId;
    private final long amountPaise;
    private final String method;
    private final String upiReference;   // null for cash
    private final String paidAt;

    public Payment(int id, int rentalId, long amountPaise, String method, String upiReference, String paidAt) {
        this.id = id;
        this.rentalId = rentalId;
        this.amountPaise = amountPaise;
        this.method = method;
        this.upiReference = upiReference;
        this.paidAt = paidAt;
    }

    public int getId() { return id; }
    public int getRentalId() { return rentalId; }
    public long getAmountPaise() { return amountPaise; }
    public String getMethod() { return method; }
    public String getUpiReference() { return upiReference; }
    public String getPaidAt() { return paidAt; }
}
