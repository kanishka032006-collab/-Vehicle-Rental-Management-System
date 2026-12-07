/** A registered customer. */
public class Customer {
    private final int id;
    private String name;
    private String phone;
    private String email;
    private String licenseNo;
    private String address;

    public Customer(int id, String name, String phone, String email, String licenseNo, String address) {
        this.id = id;
        this.name = name;
        this.phone = phone;
        this.email = email;
        this.licenseNo = licenseNo;
        this.address = address;
    }

    public int getId() { return id; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getLicenseNo() { return licenseNo; }
    public String getAddress() { return address; }

    public void setName(String name) { this.name = name; }
    public void setPhone(String phone) { this.phone = phone; }
    public void setEmail(String email) { this.email = email; }
    public void setLicenseNo(String licenseNo) { this.licenseNo = licenseNo; }
    public void setAddress(String address) { this.address = address; }
}
