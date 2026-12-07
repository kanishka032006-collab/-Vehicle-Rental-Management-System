# Vehicle Rental Management System

A console application, written in Java with an SQLite database, for a small vehicle rental business.
It manages vehicles, customers, rentals, returns, payments and reports from Windows CMD or the
VS Code terminal. There is no GUI.

## Quick start (Windows)

1. Install **JDK 11 or newer** (check with `javac -version`).
2. Extract the ZIP.
3. Open CMD in the `Vehicle_Rental_Management_System` folder.
4. Run:

```bat
run.bat
```

The first run needs internet access to download the SQLite JDBC driver. It then compiles the code,
creates `vehicle_rental.db` and starts the menu.

## Features

| Area | What you can do |
|---|---|
| Vehicles | Add, list, update, delete, search by ID or name, mark available or under maintenance |
| Customers | Register, list, update, search by ID or name, delete |
| Rentals | Rent or book by date range, see duration and charges first, cancel a booking, no double booking |
| Returns | Return a vehicle, late charges, final total, availability updated, return saved |
| Payments | Rental bill, cash or UPI, part payments, payment history, pending dues |
| Reports | All rentals, currently rented, available vehicles, total income, history by customer ID |

## Technologies used

- Java (compiled for Java 11 and later)
- SQLite, through JDBC with `PreparedStatement`, foreign keys and transactions
- Xerial `sqlite-jdbc` 3.54.1.0

## Software requirements

- Windows 10 or 11 (the batch files use the built-in `curl`)
- JDK 11 or newer, with `javac` and `java` on `PATH`
- Internet access once, to download the driver (or download it by hand)

## Folder structure

```
Vehicle_Rental_Management_System\
|-- README.md
|-- setup_jdbc.bat          downloads the JDBC driver
|-- compile.bat             compiles into out\
|-- run.bat                 setup + compile if needed + start
|-- test.bat                runs the automated tests
|-- lib\
|   `-- README.txt          where the driver JAR goes
|-- src\
|   |-- Main.java               menus and screens
|   |-- DatabaseConnection.java connection, schema creation, transactions
|   |-- RentalService.java      business rules
|   |-- ConsoleUI.java          input validation and tables (helper)
|   |-- Vehicle.java      VehicleDAO.java
|   |-- Customer.java     CustomerDAO.java
|   |-- Rental.java       RentalDAO.java
|   |-- ReturnRecord.java ReturnDAO.java
|   `-- Payment.java      PaymentDAO.java
|-- sql\
|   `-- schema.sql          reference copy of the table definitions
|-- tests\
|   `-- SystemTest.java     automated tests
`-- docs\
    |-- sample_output.txt   full recorded console session
    `-- test_results.txt    test run output
```

## Database

`vehicle_rental.db` is created automatically in the project folder on first start. You do not need to
run `sql\schema.sql`. Money is stored as whole **paise** (150000 = Rs. 1500.00) to avoid rounding errors.
Dates are stored as `yyyy-mm-dd` text.

| Table | Columns | Notes |
|---|---|---|
| `vehicles` | id, name, type, registration_no, daily_rate_paise, status, active | status: AVAILABLE, RENTED, MAINTENANCE |
| `customers` | id, name, phone, email, license_no, address, active | phone and licence unique among active records |
| `rentals` | id, vehicle_id (FK), customer_id (FK), start_date, end_date, rental_days, daily_rate_paise, estimated_paise, status | status: OPEN, RETURNED, CANCELLED |
| `returns` | id, rental_id (FK, unique), return_date, late_days, base_paise, late_fee_paise, total_paise | one return per rental |
| `payments` | id, rental_id (FK), amount_paise, method, upi_reference (unique), paid_at | method: CASH, UPI |

`CHECK` constraints block negative charges and invalid statuses.

## JDBC setup

The driver JAR is **not inside the ZIP**. Use one of these:

- **Automatic:** run `setup_jdbc.bat` (`run.bat` calls it for you).
- **Manual:** download
  <https://repo1.maven.org/maven2/org/xerial/sqlite-jdbc/3.54.1.0/sqlite-jdbc-3.54.1.0.jar>
  and copy it into `lib\`.

SLF4J is optional for this driver version and is not required.

## Compilation instructions

```bat
compile.bat
```

or by hand, from the project folder:

```bat
if not exist out mkdir out
javac --release 11 -encoding UTF-8 -d out src\*.java
```

`run.bat` compiles only when `out\` has no build. **After editing any source file, run `compile.bat`.**

## Execution commands

```bat
run.bat
```

or by hand:

```bat
java -XX:+IgnoreUnrecognizedVMOptions --enable-native-access=ALL-UNNAMED -cp "out;lib\*" Main
```

The first two options only silence a warning on newer Java versions. In a PowerShell terminal
(the VS Code default), type `.\run.bat`.

## Running the tests

```bat
test.bat
```

It uses a temporary database, so your data is not touched. The last line should read
`Passed: 74   Failed: 0`.

## How to use the application

Choose menu items by number; `0` goes back. Type `:q` at a prompt inside a form to cancel it.
In update forms, press Enter to keep the current value.

A typical first run:

1. **Vehicle Management > Add Vehicle**
2. **Customer Management > Register Customer**
3. **Rental Management > Rent a Vehicle** (check the quote, then confirm)
4. **Return Management > Return a Vehicle**
5. **Payment Management > Record Payment**
6. **Reports**

### Business rules

- **Duration** counts both dates: 5th to 7th is 3 days. Charges = days x daily rate.
- **Late return:** each day after the end date costs 150% of the daily rate, added to the booked charges.
- **Early return:** the booked period is still charged in full.
- **Dates:** a start date may be up to 30 days in the past (to enter a rental late) or 365 days ahead.
  Maximum length is 365 days.
- **Double booking:** date ranges of one vehicle cannot overlap. An overdue vehicle cannot be booked
  until it is returned. A returned vehicle can be rented again the same day.
- **Rental status shown:** BOOKED (starts later), ACTIVE, OVERDUE, RETURNED, CANCELLED.
- **Cancel:** allowed for a booking starting today or later, or one blocked by an unreturned earlier rental.
- **Payments:** accepted after return, in full or in parts, never above the balance.
  UPI needs a transaction reference of 6-35 letters or digits.
- **Income** means money actually received. Billed and outstanding amounts are shown separately.
- **Delete:** blocked while a rental or booking is open (or a customer owes money). A record with past
  rentals is hidden instead of erased, so history and bills stay complete.

### Limitations

- UPI payments are only recorded; the program does not contact any bank or payment service or verify the reference.
- There is no user login.
- There is no separate "vehicle picked up" step: a booking becomes ACTIVE on its start date.
  If the previous customer is late, cancel or hold the next booking by hand.
- The return screen lists only vehicles that are out now; advance bookings are under Rental Management.

## Sample output

From a recorded run (the full session is in `docs\sample_output.txt`):

```
========================================================================
                    VEHICLE RENTAL MANAGEMENT SYSTEM
========================================================================
  1. Vehicle Management
  2. Customer Management
  3. Rental Management
  4. Return Management
  5. Payment Management
  6. Reports
  0. Exit
------------------------------------------------------------------------
...

  Vehicle           : Maruti Swift (MH12AB1234)
  Customer          : Asha Rao
  Period            : 2026-12-01 to 2026-12-03
  Duration          : 3 day(s)
  Rate per day      : Rs. 1500.00
  Rental charges    : Rs. 4500.00
------------------------------------------------------------------------
Confirm this rental? (y/n): y
[OK] Rental #1 saved (OVERDUE).

[ERROR] Vehicle not available: rental #2 covers 2026-12-05 to 2026-12-07.

...
  Due date          : 2026-12-03
  Return date       : 2026-12-05
  Rental charges    : Rs. 4500.00
  Late days         : 2
  Late charges      : Rs. 4500.00 (150% of daily rate per late day)
  TOTAL AMOUNT      : Rs. 9000.00
------------------------------------------------------------------------
Confirm return? (y/n): y

...
                             RENTAL INCOME
========================================================================
  Received by cash  : Rs. 4850.00
  Received by UPI   : Rs. 500.00
  TOTAL INCOME      : Rs. 5350.00
------------------------------------------------------------------------
  Total billed      : Rs. 10350.00
  Outstanding       : Rs. 5000.00
```

## Troubleshooting

| Problem | Fix |
|---|---|
| `javac not found` | Install a JDK (not only a JRE) and add its `bin` folder to `PATH` |
| `SQLite JDBC driver not found` | Run `setup_jdbc.bat`, or copy the JAR into `lib\` |
| Download fails | Download the JAR in a browser (see JDBC setup) |
| `database is locked` | Close other programs that have `vehicle_rental.db` open |
| Start again with empty data | Close the program and delete `vehicle_rental.db` |

## Testing status

Compiled with JDK 21 using `--release 11`. The 74 automated tests and the console session were run on
**Linux with a minimal test-only JDBC driver** over the system SQLite library, because the Xerial driver
could not be downloaded in the build environment. **The batch files and the Xerial driver have not been
run.** Run `test.bat` on your Windows machine to confirm the setup.
