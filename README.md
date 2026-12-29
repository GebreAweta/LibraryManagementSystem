# Library Management System (LMS)

A console-based Library Management System implemented in Java, based on the **Woldia University – Software Testing and Quality Assurance** project specification (`LMS.pdf`).

The project models the core workflows of a university library: user management, role-based access control, book catalogue management, search, borrowing/returning, renewals, reservations (hold queue), fine management, reminders, reporting, audit logging, and backup.

## Project Context

- **Project title:** Library Management System
- **Course:** Software Testing and Quality Assurance
- **Department:** Software Engineering (3rd Year), School of Computing, Institute of Technology, Woldia University
- **Submission date (per document):** 20/02/2019 E.C.
- **Submitted to:** Zeleke C.

### Group 3 Members

| No. | Name         | ID     |
|-----|--------------|--------|
| 1   | Ahmed        | 160089 |
| 2   | Grbremikail  | 160578 |
| 3   | Mahder       | 160803 |
| 4   | Mikael       | 160938 |
| 5   | Elnatan      | 161397 |

## Overview

The LMS specification (`LMS.pdf`) proposes an automated system to replace manual library operations (paper records/spreadsheets) and to improve efficiency, data accuracy, and user experience. This repository contains a working Java implementation of the main LMS requirements as a menu-driven console application.

### Implemented Features

#### 1. User Management & Authentication
- Register new users (student/patron role by default)
- Login / logout
- Passwords stored as SHA-256 hashes (not plain text)
- Role-based access control (RBAC): `STUDENT`, `LIBRARIAN`, `ADMIN`

#### 2. Book Catalogue Management (Staff)
- Add a book (ISBN-10/ISBN-13 validation, required fields, copy count)
- Edit book details (title/author/category/total copies)
- Delete a book (blocked when copies are on loan or reserved)
- Track total and available copies with status display

#### 3. Search & Discovery
- Search by title, author, ISBN, or category (case-insensitive keyword match)
- View availability/status (`Available`, `Checked Out`, `Checked Out (on hold)`)

#### 4. Circulation (Borrow / Return / Renew / Reserve)
- Borrow books with policy checks:
  - login required
  - borrowing blocked when unpaid fines exceed the configured limit
  - borrowing limit enforced (default: 3 active loans)
  - prevents borrowing the same book twice by the same member
  - respects reservation queue (book held for the front-of-queue member)
- Return books:
  - on-time returns complete with no fine
  - overdue returns automatically calculate fines
  - next member in hold queue is notified when a copy becomes available
- Renew loans:
  - renewal limit enforced (default: 1 renewal)
  - overdue books cannot be renewed
  - renewal blocked when another member is waiting
- Reserve unavailable books:
  - hold queue per book
  - hold limit enforced (default: 2 active holds)
  - duplicate/self-loan reservations prevented

#### 5. Fine Management
- Automatic overdue fine calculation (`days late × daily fine rate`)
- Fine payment with validation
- Staff can waive fines
- Tracks unpaid balances and total fines collected

#### 6. Notifications & Reminders
- Due-soon reminders (within 2 days)
- Overdue notices with accumulated fine amount
- Duplicate reminder suppression (same message not resent)
- Reservation-availability notifications

#### 7. Reports & Administration
- Inventory report
- Overdue items report
- Circulation summary (total loans, active loans)
- User summary
- Fine summary (outstanding/collected)
- Audit log (who did what, and when)
- Configurable policy settings (loan days, borrow limit, daily fine, fine block limit)
- System date simulation (for testing due dates/fines)
- CSV backup export for books and users

## Default Policy (Configurable by Admin)

| Setting | Default | Description |
|---|---:|---|
| Loan period | 14 days | Due date = borrow date + loan period |
| Borrow limit | 3 | Max active loans per member |
| Hold limit | 2 | Max active reservations per member |
| Renewal limit | 1 | Max renewals per loan |
| Daily fine | 5.00 ETB | Fine per overdue day |
| Fine block limit | 100.00 ETB | Borrowing blocked when unpaid fines exceed this |

## Demo Accounts

The system seeds demo accounts and sample books on startup:

| Role | Email | Password |
|---|---|---|
| Admin | `admin@lib.et` | `admin123` |
| Librarian | `librarian@lib.et` | `lib123` |

Sample seeded books:
- `9780131103627` — *The C Programming Language* (Kernighan & Ritchie), 2 copies
- `9780134685991` — *Effective Java* (Joshua Bloch), 1 copy
- `9780201633610` — *Design Patterns* (Gamma et al.), 1 copy

## Technology Stack

- **Language:** Java (source/target configured for Java 25 in `pom.xml`)
- **Build tool:** Maven
- **Testing:** JUnit Jupiter 5.11.4
- **Coverage:** JaCoCo 0.8.14
- **Storage:** In-memory (no external database required)
- **Interface:** Console/menu-driven (CLI)

## Project Structure

```text
LibraryManagementSystem/
├── LMS.pdf                                  # Project specification/document
├── pom.xml                                  # Maven build configuration
├── README.md                                # Project documentation
├── src/
│   ├── main/java/org/example/
│   │   ├── LibraryManagementSystem.java     # Core domain model + business logic + console UI
│   │   └── Main.java                        # Convenience entry point
│   └── test/java/org/example/
│       └── LibraryManagementSystemTest.java # JUnit 5 test suite
└── target/                                  # Build/test outputs (generated)
```

### Main Classes

- `LibraryManagementSystem` — outer class containing the console menu (`main`) and input helpers
- `LibraryManagementSystem.Library` — core business logic/service layer
- `LibraryManagementSystem.User` — user model (role, fines, loans, notifications)
- `LibraryManagementSystem.Book` — book model (catalogue + copies + hold queue)
- `LibraryManagementSystem.Loan` — loan transaction model
- `LibraryManagementSystem.Role` — role enum (`STUDENT`, `LIBRARIAN`, `ADMIN`)
- `Main` — delegates to `LibraryManagementSystem.main(...)`

## Prerequisites

- **JDK 25** (or update `maven.compiler.release` in `pom.xml` to match your installed JDK)
- **Maven 3.9+**

Verify:

```bash
java -version
mvn -version
```

## Build

Compile the project:

```bash
mvn clean compile
```

Package (runs tests):

```bash
mvn clean package
```

## Run

### Option 1: Run compiled classes (recommended)

```bash
mvn -q -DskipTests compile
java -cp target/classes org.example.Main
```

### Option 2: Run the main LMS class directly

```bash
java -cp target/classes org.example.LibraryManagementSystem
```

### Option 3: Run via Maven exec

```bash
mvn -q -DskipTests exec:exec -Dexec.executable=java -Dexec.args="-cp target/classes org.example.Main"
```

## Test

Run the unit tests:

```bash
mvn test
```

Run tests and generate the JaCoCo coverage report:

```bash
mvn verify
```

Coverage report output:

- HTML report: `target/site/jacoco/index.html`
- Exec data: `target/jacoco.exec`

## Test Coverage

The test suite covers the main LMS business rules and edge cases, including:

- password hashing and authentication
- registration validation and duplicate-email protection
- role-based access control (student/librarian/admin restrictions)
- catalogue validation (ISBN, required fields, copy counts)
- edit/delete constraints (copies on loan / hold queue)
- search by title/author/ISBN/category
- borrowing rules (limits, duplicate borrow, unavailable copies, fine block, hold priority)
- return flow (on-time vs overdue fine calculation)
- renewals (limit, overdue, hold-queue block)
- reservations (availability checks, duplicate holds, hold limit)
- fine payment validation and staff waiver
- reminder generation and duplicate suppression
- reports, audit log, and backup export
- console menu flow (scripted input smoke test)

Latest local coverage (JaCoCo, `mvn verify`):

- **Instruction coverage:** 97%
- **Branch coverage:** 90%

> Coverage numbers may vary slightly depending on JDK/Maven/JaCoCo versions.

## Example Console Workflow

1. Start the app
2. Login as librarian (`librarian@lib.et` / `lib123`) to manage books or send reminders
3. Register/login as a student
4. Search for a book
5. Borrow a book (due date is set automatically)
6. (Admin) advance system date to simulate overdue
7. Return the book to see fine calculation
8. Pay fine / view account / generate reports

## Notes & Limitations

- This is an **in-memory** console application (data resets when the program exits), except for CSV backups created by the admin backup action.
- The `LMS.pdf` describes a broader web-based/system-design vision; this implementation focuses on the core functional requirements and testable business logic.
- The console menu is intended for demonstration/manual interaction; automated tests focus primarily on the business logic.

## Future Improvements

- Persist data to a database (e.g., PostgreSQL/MySQL) instead of in-memory storage
- Add a web/UI layer (REST API + frontend)
- Add stronger input validation and user management features (profile update, deactivate user)
- Add exportable report formats and richer analytics
- Package an executable JAR with a configured `Main-Class` manifest
