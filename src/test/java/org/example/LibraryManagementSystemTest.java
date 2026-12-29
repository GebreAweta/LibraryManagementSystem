package org.example;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.OutputStream;
import java.io.PrintStream;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;

/**
 * Unit tests for LibraryManagementSystem.
 * JUnit 5 tests for Maven Surefire.
 *
 * Compile and run:
 *   javac LibraryManagementSystem.java LibraryManagementSystemTest.java
 *   java LibraryManagementSystemTest
 *
 * Each test builds a fresh library with a fixed "today" date so due dates and
 * fines are predictable.
 */
public class LibraryManagementSystemTest {

    private static final PrintStream REAL_OUT = System.out;

    // Seed books created by the Library constructor
    private static final String EFFECTIVE_JAVA = "9780134685991";   // 1 copy
    private static final String DESIGN_PATTERNS = "9780201633610";  // 1 copy
    private static final String C_BOOK = "9780131103627";           // 2 copies

    // Extra books added by individual tests
    private static final String EXTRA = "9780000000002";
    private static final String EXTRA2 = "9780000000003";

    private static final LocalDate START = LocalDate.of(2027, 1, 1);

    private static int passed = 0;
    private static int failed = 0;
    private static int failuresInTest = 0;

    // =====================================================================
    // Tiny test framework
    // =====================================================================

    static void check(String what, boolean condition) {
        if (!condition) {
            throw new AssertionError(what);
        }
    }

    static boolean approx(double a, double b) {
        return Math.abs(a - b) < 0.001;
    }

    /** Runs one test, hides the library's console output, and reports PASS/FAIL. */
    static void run(String name, Runnable test) {
        failuresInTest = 0;
        System.setOut(new PrintStream(new OutputStream() {
            @Override
            public void write(int b) {
                // discard
            }
        }));
        try {
            test.run();
        } catch (Throwable t) {
            failuresInTest++;
            REAL_OUT.println("      exception: " + t);
        } finally {
            System.setOut(REAL_OUT);
        }
        if (failuresInTest == 0) {
            passed++;
            REAL_OUT.println("PASS  " + name);
        } else {
            failed++;
            REAL_OUT.println("FAIL  " + name);
        }
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    static LibraryManagementSystem.Library newLibrary() {
        LibraryManagementSystem.Library lib = new LibraryManagementSystem.Library();
        lib.today = START;
        return lib;
    }

    static LibraryManagementSystem.User user(LibraryManagementSystem.Library lib, String email) {
        return lib.users.get(email);
    }

    /** Registers a new student (password "pw") and logs them in. */
    static void registerAndLogin(LibraryManagementSystem.Library lib, String email) {
        lib.register("Test " + email, email, "pw");
        lib.login(email, "pw");
    }

    static void loginAsLibrarian(LibraryManagementSystem.Library lib) {
        lib.login("librarian@lib.et", "lib123");
    }

    static void loginAsAdmin(LibraryManagementSystem.Library lib) {
        lib.login("admin@lib.et", "admin123");
    }

    // =====================================================================
    // Tests: security and user management (FR-13, FR-14)
    // =====================================================================

    @Test
    void testHashing() {
        String h = LibraryManagementSystem.Library.hash("abc");
        check("SHA-256 hex digest is 64 characters", h.length() == 64);
        check("hash is deterministic", h.equals(LibraryManagementSystem.Library.hash("abc")));
        check("different input gives different hash",
                !h.equals(LibraryManagementSystem.Library.hash("abd")));
    }

    @Test
    void testRegisterAndLogin() {
        LibraryManagementSystem.Library lib = newLibrary();
        lib.register("Ann", "ann@x.et", "pw1");
        check("new member is registered", lib.users.containsKey("ann@x.et"));
        check("new member gets STUDENT role",
                user(lib, "ann@x.et").role == LibraryManagementSystem.Role.STUDENT);

        lib.login("ann@x.et", "pw1");
        check("login sets the current user",
                lib.currentUser != null && lib.currentUser.email.equals("ann@x.et"));

        lib.logout();
        check("logout clears the current user", lib.currentUser == null);
    }

    @Test
    void testRegisterRejectsInvalidAndDuplicate() {
        LibraryManagementSystem.Library lib = newLibrary();
        lib.register("A", "not-an-email", "pw");
        lib.register("", "blank@x.et", "pw");
        lib.register("Imposter", "admin@lib.et", "pw");

        check("invalid email rejected", !lib.users.containsKey("not-an-email"));
        check("blank name rejected", !lib.users.containsKey("blank@x.et"));
        check("duplicate email does not overwrite existing account",
                user(lib, "admin@lib.et").name.equals("System Admin")
                        && user(lib, "admin@lib.et").role == LibraryManagementSystem.Role.ADMIN);
    }

    @Test
    void testWrongPasswordRejected() {
        LibraryManagementSystem.Library lib = newLibrary();
        lib.login("admin@lib.et", "wrong-password");
        check("wrong password does not log in", lib.currentUser == null);
        lib.login("nobody@x.et", "admin123");
        check("unknown email does not log in", lib.currentUser == null);
    }

    @Test
    void testStudentCannotAddBook() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        int before = lib.books.size();
        lib.addBook("9780000000001", "Sneaky Book", "Someone", "Misc", 1);
        check("student is denied adding a book", lib.books.size() == before);
    }

    @Test
    void testRequiresLoginForCirculation() {
        LibraryManagementSystem.Library lib = newLibrary();
        lib.borrow(EFFECTIVE_JAVA);
        check("guest cannot borrow", lib.activeLoans.isEmpty());
        lib.payFine(5);
        check("guest cannot pay fines", lib.finesCollected == 0);
    }

    @Test
    void testAccessControlForAdminFeatures() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.changeRole("stu@x.et", LibraryManagementSystem.Role.ADMIN);
        check("student cannot change roles",
                user(lib, "stu@x.et").role == LibraryManagementSystem.Role.STUDENT);

        lib.advanceDate(5);
        check("student cannot advance the system date", lib.today.equals(START));

        lib.configure(1, 1, 1, 1);
        check("student cannot change policy", lib.loanDays == 14);
    }

    @Test
    void testAdminCanManageRolesAndPolicy() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        loginAsAdmin(lib);

        lib.changeRole("stu@x.et", LibraryManagementSystem.Role.LIBRARIAN);
        check("admin can change a role",
                user(lib, "stu@x.et").role == LibraryManagementSystem.Role.LIBRARIAN);

        lib.configure(21, 4, 2.5, 50.0);
        check("admin can set loan days", lib.loanDays == 21);
        check("admin can set borrow limit", lib.borrowLimit == 4);
        check("admin can set daily fine", approx(lib.dailyFine, 2.5));
        check("admin can set fine block limit", approx(lib.fineBlockLimit, 50.0));

        lib.configure(0, 4, 2.5, 50.0);
        check("invalid policy values are rejected", lib.loanDays == 21);

        lib.advanceDate(10);
        check("admin can advance the system date", lib.today.equals(START.plusDays(10)));
    }

    // =====================================================================
    // Tests: catalogue management (FR-1)
    // =====================================================================

    @Test
    void testAddBookRules() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsLibrarian(lib);

        lib.addBook("12345", "Short ISBN", "A", "C", 1);
        check("ISBN with wrong length is rejected", !lib.books.containsKey("12345"));

        lib.addBook("9780000000001", "", "A", "C", 1);
        check("blank title is rejected", !lib.books.containsKey("9780000000001"));

        lib.addBook("9780000000001", "New Book", "Author", "Misc", 0);
        check("zero copies is rejected", !lib.books.containsKey("9780000000001"));

        lib.addBook("9780000000001", "New Book", "Author", "Misc", 2);
        LibraryManagementSystem.Book b = lib.books.get("9780000000001");
        check("valid book is added with its copies",
                b != null && b.totalCopies == 2 && b.availableCopies == 2);

        lib.addBook("9780000000001", "Other", "Other", "Other", 9);
        check("duplicate ISBN is rejected", lib.books.get("9780000000001").totalCopies == 2);
    }

    @Test
    void testEditBookRespectsCopiesOnLoan() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        lib.logout();

        loginAsLibrarian(lib);
        lib.editBook(EFFECTIVE_JAVA, "", "", "", "0");
        check("total cannot drop below copies on loan",
                lib.books.get(EFFECTIVE_JAVA).totalCopies == 1);

        lib.editBook(EFFECTIVE_JAVA, "Effective Java, 3rd Ed", "", "", "3");
        LibraryManagementSystem.Book b = lib.books.get(EFFECTIVE_JAVA);
        check("title is updated", b.title.equals("Effective Java, 3rd Ed"));
        check("blank fields keep their old value", b.author.equals("Joshua Bloch"));
        check("copies increase and availability reflects the loan",
                b.totalCopies == 3 && b.availableCopies == 2);
    }

    @Test
    void testDeleteBookBlockedWhileOnLoan() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(DESIGN_PATTERNS);
        lib.logout();

        loginAsLibrarian(lib);
        lib.deleteBook(DESIGN_PATTERNS);
        check("book on loan cannot be deleted", lib.books.containsKey(DESIGN_PATTERNS));

        lib.returnBook(user(lib, "stu@x.et"), DESIGN_PATTERNS);
        lib.deleteBook(DESIGN_PATTERNS);
        check("book can be deleted once all copies are back",
                !lib.books.containsKey(DESIGN_PATTERNS));
    }

    // =====================================================================
    // Tests: search (FR-2, FR-3)
    // =====================================================================

    @Test
    void testSearch() {
        LibraryManagementSystem.Library lib = newLibrary();
        check("search by title word", lib.search("java").size() == 1);
        check("search by author", lib.search("gamma").size() == 1);
        check("search by ISBN", lib.search("9780131103627").size() == 1);
        check("search by category returns all matches", lib.search("programming").size() == 2);
        check("search is case-insensitive", lib.search("EFFECTIVE").size() == 1);
        check("no match returns empty list", lib.search("zzzz-no-such-book").isEmpty());
    }

    // =====================================================================
    // Tests: borrowing, limits and fines (FR-5, FR-7, FR-10)
    // =====================================================================

    @Test
    void testBorrowSetsDueDateAndCopies() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(EFFECTIVE_JAVA);

        LibraryManagementSystem.User stu = user(lib, "stu@x.et");
        check("loan is recorded for the member", stu.activeLoans.size() == 1);
        check("loan is recorded in history", stu.history.size() == 1);
        check("due date is 14 days after borrowing",
                stu.activeLoans.get(0).dueDate.equals(START.plusDays(14)));
        check("available copies decrease", lib.books.get(EFFECTIVE_JAVA).availableCopies == 0);
    }

    @Test
    void testBorrowLimitEnforced() {
        LibraryManagementSystem.Library lib = newLibrary();
        lib.addBookInternal(EXTRA, "Extra One", "Author", "Misc", 1);
        lib.addBookInternal(EXTRA2, "Extra Two", "Author", "Misc", 1);
        registerAndLogin(lib, "stu@x.et");

        lib.borrow(EFFECTIVE_JAVA);
        lib.borrow(DESIGN_PATTERNS);
        lib.borrow(C_BOOK);
        check("member can borrow up to the limit of 3", user(lib, "stu@x.et").activeLoans.size() == 3);

        lib.borrow(EXTRA);
        check("fourth book is refused", user(lib, "stu@x.et").activeLoans.size() == 3);
        check("refused book stays on the shelf", lib.books.get(EXTRA).availableCopies == 1);
    }

    @Test
    void testCannotBorrowSameBookTwice() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(C_BOOK);
        lib.borrow(C_BOOK);
        check("same book cannot be borrowed twice by one member",
                user(lib, "stu@x.et").activeLoans.size() == 1);
        check("only one copy is taken", lib.books.get(C_BOOK).availableCopies == 1);
    }

    @Test
    void testNoCopiesAvailable() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "a@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        lib.logout();

        registerAndLogin(lib, "b@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        check("member cannot borrow when no copies are free",
                user(lib, "b@x.et").activeLoans.isEmpty());
    }

    @Test
    void testFineAboveLimitBlocksBorrowing() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        LibraryManagementSystem.User stu = user(lib, "stu@x.et");

        stu.fines = 100.0;   // exactly at the limit: still allowed
        lib.borrow(EFFECTIVE_JAVA);
        check("fines equal to the limit do not block borrowing", stu.activeLoans.size() == 1);

        stu.fines = 100.5;   // above the limit: blocked
        lib.borrow(DESIGN_PATTERNS);
        check("fines above the limit block borrowing", stu.activeLoans.size() == 1);
    }

    @Test
    void testOnTimeReturnHasNoFine() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        LibraryManagementSystem.User stu = user(lib, "stu@x.et");

        lib.returnBook(stu, EFFECTIVE_JAVA);
        check("on-time return adds no fine", approx(stu.fines, 0.0));
        check("book becomes available again", lib.books.get(EFFECTIVE_JAVA).availableCopies == 1);
        check("loan is removed from the active list", stu.activeLoans.isEmpty());
        check("returned loan is kept in history", stu.history.size() == 1
                && stu.history.get(0).returnDate.equals(START));
    }

    @Test
    void testLateReturnFineIsDaysTimesRate() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(EFFECTIVE_JAVA);          // due 2027-01-15
        lib.today = LocalDate.of(2027, 1, 20); // 5 days late

        LibraryManagementSystem.User stu = user(lib, "stu@x.et");
        lib.returnBook(stu, EFFECTIVE_JAVA);
        check("fine is 5 days x ETB 5 = ETB 25", approx(stu.fines, 25.0));
    }

    // =====================================================================
    // Tests: reservations / hold queue (FR-9)
    // =====================================================================

    @Test
    void testHoldQueueAndNotification() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "a@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        lib.logout();

        registerAndLogin(lib, "b@x.et");
        lib.reserve(EFFECTIVE_JAVA);
        LibraryManagementSystem.User b = user(lib, "b@x.et");
        check("reservation joins the hold queue",
                lib.books.get(EFFECTIVE_JAVA).holdQueue.contains(b));
        lib.logout();

        lib.returnBook(user(lib, "a@x.et"), EFFECTIVE_JAVA);
        check("next member in queue is notified",
                b.notifications.stream().anyMatch(m -> m.contains("now available")));

        registerAndLogin(lib, "c@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        check("book held for another member cannot be borrowed",
                user(lib, "c@x.et").activeLoans.isEmpty());
        lib.logout();

        lib.login("b@x.et", "pw");
        lib.borrow(EFFECTIVE_JAVA);
        check("member at the front of the queue can borrow",
                b.activeLoans.size() == 1);
        check("queue is empty after the held book is collected",
                lib.books.get(EFFECTIVE_JAVA).holdQueue.isEmpty());
    }

    @Test
    void testReserveRules() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");

        lib.reserve(C_BOOK);
        check("cannot reserve a book that has copies free",
                lib.books.get(C_BOOK).holdQueue.isEmpty());

        lib.borrow(EFFECTIVE_JAVA);
        lib.reserve(EFFECTIVE_JAVA);
        check("cannot reserve a book you already have on loan",
                lib.books.get(EFFECTIVE_JAVA).holdQueue.isEmpty());
    }

    @Test
    void testHoldLimitEnforced() {
        LibraryManagementSystem.Library lib = newLibrary();
        lib.addBookInternal(EXTRA, "Extra One", "Author", "Misc", 1);

        registerAndLogin(lib, "a@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        lib.borrow(DESIGN_PATTERNS);
        lib.borrow(EXTRA);
        lib.logout();

        registerAndLogin(lib, "b@x.et");
        lib.reserve(EFFECTIVE_JAVA);
        lib.reserve(DESIGN_PATTERNS);
        lib.reserve(EXTRA);

        check("member can hold up to 2 books",
                lib.holdsOf(user(lib, "b@x.et")) == 2);
        check("third hold is refused", lib.books.get(EXTRA).holdQueue.isEmpty());
    }

    // =====================================================================
    // Tests: renewals (FR-8)
    // =====================================================================

    @Test
    void testRenewOnlyOnce() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        LibraryManagementSystem.Loan loan = user(lib, "stu@x.et").activeLoans.get(0);

        lib.renew(EFFECTIVE_JAVA);
        check("first renewal extends due date by 14 days",
                loan.dueDate.equals(START.plusDays(28)));
        check("renewal count is 1", loan.renewals == 1);

        lib.renew(EFFECTIVE_JAVA);
        check("second renewal is refused", loan.renewals == 1
                && loan.dueDate.equals(START.plusDays(28)));
    }

    @Test
    void testRenewRefusedWhenOverdue() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        LibraryManagementSystem.Loan loan = user(lib, "stu@x.et").activeLoans.get(0);

        lib.today = START.plusDays(20);   // past the due date
        lib.renew(EFFECTIVE_JAVA);
        check("overdue book cannot be renewed", loan.renewals == 0);
    }

    @Test
    void testRenewRefusedWhenAnotherMemberWaits() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "a@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        lib.logout();

        registerAndLogin(lib, "b@x.et");
        lib.reserve(EFFECTIVE_JAVA);
        lib.logout();

        lib.login("a@x.et", "pw");
        lib.renew(EFFECTIVE_JAVA);
        check("renewal refused while another member holds the book",
                user(lib, "a@x.et").activeLoans.get(0).renewals == 0);
    }

    // =====================================================================
    // Tests: payments and waivers (FR-10)
    // =====================================================================

    @Test
    void testPayFineValidationAndBalance() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        LibraryManagementSystem.User stu = user(lib, "stu@x.et");
        stu.fines = 20.0;

        lib.payFine(0);
        check("zero payment is rejected", approx(stu.fines, 20.0));

        lib.payFine(25);
        check("payment above balance is rejected", approx(stu.fines, 20.0));

        lib.payFine(5);
        check("valid payment reduces the balance", approx(stu.fines, 15.0));
        check("collected fines are tracked", approx(lib.finesCollected, 5.0));
    }

    @Test
    void testWaiveFineIsStaffOnly() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        LibraryManagementSystem.User stu = user(lib, "stu@x.et");
        stu.fines = 20.0;
        lib.logout();

        loginAsLibrarian(lib);
        lib.waiveFine("stu@x.et", 10);
        check("staff can waive part of a fine", approx(stu.fines, 10.0));
        lib.logout();

        registerAndLogin(lib, "other@x.et");
        lib.waiveFine("stu@x.et", 5);
        check("student cannot waive a fine", approx(stu.fines, 10.0));
    }

    // =====================================================================
    // Tests: notifications (FR-11)
    // =====================================================================

    @Test
    void testRemindersAreNotDuplicated() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(EFFECTIVE_JAVA);             // due 2027-01-15
        lib.logout();

        loginAsLibrarian(lib);
        lib.today = LocalDate.of(2027, 1, 14);  // due in 1 day
        lib.sendReminders();
        lib.sendReminders();

        LibraryManagementSystem.User stu = user(lib, "stu@x.et");
        check("the same due-soon reminder is sent only once", stu.notifications.size() == 1);

        lib.today = LocalDate.of(2027, 1, 20);  // now overdue: a new message
        lib.sendReminders();
        check("an overdue notice is sent as a new message", stu.notifications.size() == 2);
    }

    // =====================================================================
    // Tests: reports, audit log, backup (FR-12, NFR-5)
    // =====================================================================

    @Test
    void testAuditLogRecordsActions() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        int before = lib.auditLog.size();
        lib.borrow(EFFECTIVE_JAVA);
        check("audit log grows on each action", lib.auditLog.size() > before);
        check("audit log entry names the action",
                lib.auditLog.get(lib.auditLog.size() - 1).contains("borrowed"));
    }

    @Test
    void testReportsRunWithOverdueItems() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        lib.logout();

        lib.today = START.plusDays(30);   // make the loan overdue
        loginAsLibrarian(lib);
        lib.reports();
        check("overdue loan is still listed as active", lib.activeLoans.size() == 1);
    }

    @Test
    void testBackupWritesCsvFiles() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsAdmin(lib);
        lib.backup();

        File booksFile = new File("backup_books_" + START + ".csv");
        File usersFile = new File("backup_users_" + START + ".csv");
        try {
            check("books backup file is created", booksFile.exists());
            check("users backup file is created", usersFile.exists());
            if (booksFile.exists()) {
                String content = new String(java.nio.file.Files.readAllBytes(booksFile.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
                check("books backup contains seeded ISBN", content.contains(EFFECTIVE_JAVA));
            }
        } catch (java.io.IOException e) {
            check("backup files readable: " + e.getMessage(), false);
        } finally {
            booksFile.delete();
            usersFile.delete();
        }
    }

    // =====================================================================
    // Additional tests for coverage
    // =====================================================================

    @Test
    void testLogoutWhenNotLoggedIn() {
        LibraryManagementSystem.Library lib = newLibrary();
        lib.logout(); // should not throw
        check("still no current user", lib.currentUser == null);
    }

    @Test
    void testBorrowBookNotFound() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow("9999999999999");
        check("no loan created", user(lib, "stu@x.et").activeLoans.isEmpty());
    }

    @Test
    void testReserveBookNotFound() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.reserve("9999999999999");
        check("no holds", lib.holdsOf(user(lib, "stu@x.et")) == 0);
    }

    @Test
    void testReturnBookNoActiveLoan() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        LibraryManagementSystem.User stu = user(lib, "stu@x.et");
        lib.returnBook(stu, EFFECTIVE_JAVA);
        check("history unchanged", stu.history.isEmpty());
    }

    @Test
    void testRenewNoLoan() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.renew(EFFECTIVE_JAVA);
        check("no loans", user(lib, "stu@x.et").activeLoans.isEmpty());
    }

    @Test
    void testReserveWhenCopiesAvailable() {
        // already covered but ensure explicit
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.reserve(EFFECTIVE_JAVA);
        check("no hold when available", lib.books.get(EFFECTIVE_JAVA).holdQueue.isEmpty());
    }

    @Test
    void testReserveAlreadyOnHold() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "a@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        lib.logout();
        registerAndLogin(lib, "b@x.et");
        lib.reserve(EFFECTIVE_JAVA);
        lib.reserve(EFFECTIVE_JAVA); // duplicate
        check("only one queue entry", lib.books.get(EFFECTIVE_JAVA).holdQueue.size() == 1);
    }

    @Test
    void testCannotReserveOwnLoan() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "a@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        // make unavailable to others by being sole copy borrowed
        lib.reserve(EFFECTIVE_JAVA);
        check("cannot reserve own loan", lib.books.get(EFFECTIVE_JAVA).holdQueue.isEmpty());
    }

    @Test
    void testEditBookNotFound() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsLibrarian(lib);
        lib.editBook("9999999999999", "X", "Y", "Z", "1");
        check("books unchanged", lib.books.size() == 3);
    }

    @Test
    void testDeleteBookNotFound() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsLibrarian(lib);
        lib.deleteBook("9999999999999");
        check("books unchanged", lib.books.size() == 3);
    }

    @Test
    void testDeleteBookWithHoldQueue() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "a@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        lib.logout();
        registerAndLogin(lib, "b@x.et");
        lib.reserve(EFFECTIVE_JAVA);
        lib.logout();
        // return so copies are back but hold queue remains
        lib.returnBook(user(lib, "a@x.et"), EFFECTIVE_JAVA);
        loginAsLibrarian(lib);
        lib.deleteBook(EFFECTIVE_JAVA);
        check("cannot delete while hold queue exists", lib.books.containsKey(EFFECTIVE_JAVA));
    }

    @Test
    void testWaiveFineInvalid() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsLibrarian(lib);
        lib.waiveFine("nobody@x.et", 5);
        registerAndLogin(lib, "stu@x.et");
        user(lib, "stu@x.et").fines = 10.0;
        lib.logout();
        loginAsLibrarian(lib);
        lib.waiveFine("stu@x.et", 0);
        lib.waiveFine("stu@x.et", 50);
        check("invalid waiver amounts rejected", approx(user(lib, "stu@x.et").fines, 10.0));
    }

    @Test
    void testChangeRoleNoSuchUser() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsAdmin(lib);
        lib.changeRole("missing@x.et", LibraryManagementSystem.Role.LIBRARIAN);
        check("no crash", lib.users.size() == 2);
    }

    @Test
    void testAdvanceDateInvalid() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsAdmin(lib);
        lib.advanceDate(0);
        lib.advanceDate(-5);
        check("date unchanged", lib.today.equals(START));
    }

    @Test
    void testConfigureInvalid() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsAdmin(lib);
        lib.configure(-1, 1, 1, 1);
        lib.configure(1, 0, 1, 1);
        lib.configure(1, 1, -1, 1);
        lib.configure(1, 1, 1, -1);
        check("defaults preserved", lib.loanDays == 14);
    }

    @Test
    void testViewAccount() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        // create a hold situation
        lib.logout();
        registerAndLogin(lib, "a@x.et");
        lib.borrow(DESIGN_PATTERNS);
        lib.logout();
        lib.login("stu@x.et", "pw");
        // reserve a held-out book
        lib.reserve(DESIGN_PATTERNS);
        lib.viewAccount(); // should not throw and should show loan + hold
        check("has loan and hold", user(lib, "stu@x.et").activeLoans.size() == 1
                && lib.holdsOf(user(lib, "stu@x.et")) == 1);
    }

    @Test
    void testShowAuditLog() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsAdmin(lib);
        lib.showAuditLog(); // empty
        lib.register("X","x@x.et","pw");
        lib.showAuditLog(); // non-empty
        check("log has entries", lib.auditLog.size() > 0);
    }

    @Test
    void testReportsWithActiveMembers() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        lib.logout();
        loginAsLibrarian(lib);
        lib.reports();
        check("active loans counted", lib.activeLoans.size() == 1);
    }

    @Test
    void testSendRemindersNotStaff() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.sendReminders();
        check("no reminders sent", user(lib, "stu@x.et").notifications.isEmpty());
    }

    @Test
    void testBackupNotAdmin() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsLibrarian(lib);
        lib.backup();
        File booksFile = new File("backup_books_" + START + ".csv");
        check("librarian cannot backup", !booksFile.exists());
    }

    @Test
    void testQueuePositionNotFound() {
        LibraryManagementSystem.Library lib = newLibrary();
        LibraryManagementSystem.User u = user(lib, "admin@lib.et");
        LibraryManagementSystem.Book b = lib.books.get(EFFECTIVE_JAVA);
        check("not in queue returns -1", lib.queuePosition(b, u) == -1);
    }

    @Test
    void testCsvEscaping() {
        String v = LibraryManagementSystem.Library.csv("A \"quote\"");
        check("csv quotes escaped", v.equals("\"A \"\"quote\"\"\""));
    }

    @Test
    void testStaticHelpers() {
        check("toInt valid", LibraryManagementSystem.toInt("42", -1) == 42);
        check("toInt invalid", LibraryManagementSystem.toInt("x", 7) == 7);
        check("toInt trim", LibraryManagementSystem.toInt("  3 ", 0) == 3);
        check("toDouble valid", approx(LibraryManagementSystem.toDouble("2.5", 0), 2.5));
        check("toDouble invalid", approx(LibraryManagementSystem.toDouble("bad", 1.5), 1.5));
        check("parseRole valid", LibraryManagementSystem.parseRole("admin") == LibraryManagementSystem.Role.ADMIN);
        check("parseRole invalid", LibraryManagementSystem.parseRole("nope") == null);
    }

    @Test
    void testReportsEmptyOverdueNone() {
        LibraryManagementSystem.Library lib = newLibrary();
        loginAsLibrarian(lib);
        lib.reports();
        check("no active loans", lib.activeLoans.isEmpty());
    }

    @Test
    void testAddBookNotStaff() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.addBook("9780000000099", "X", "Y", "Z", 1);
        check("not added", !lib.books.containsKey("9780000000099"));
    }

    @Test
    void testEditBookNotStaff() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.editBook(EFFECTIVE_JAVA, "Hacked", "", "", "");
        check("unchanged", lib.books.get(EFFECTIVE_JAVA).title.equals("Effective Java"));
    }

    @Test
    void testDeleteBookNotStaff() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "stu@x.et");
        lib.deleteBook(EFFECTIVE_JAVA);
        check("still exists", lib.books.containsKey(EFFECTIVE_JAVA));
    }

    @Test
    void testBorrowWhenHoldQueueFrontIsDifferent() {
        LibraryManagementSystem.Library lib = newLibrary();
        registerAndLogin(lib, "a@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        lib.logout();
        registerAndLogin(lib, "b@x.et");
        lib.reserve(EFFECTIVE_JAVA);
        lib.logout();
        // c tries to borrow while b is at front of queue and no copies
        registerAndLogin(lib, "c@x.et");
        lib.borrow(EFFECTIVE_JAVA);
        check("c cannot borrow", user(lib, "c@x.et").activeLoans.isEmpty());
    }

    @Test
    void testBorrowBlockedMessageWhenReservedForOthers() {
        LibraryManagementSystem.Library lib = newLibrary();
        // make a book with 2 copies, one borrowed by a, one reserved situation
        registerAndLogin(lib, "a@x.et");
        lib.borrow(C_BOOK); // 2 copies total
        lib.logout();
        registerAndLogin(lib, "b@x.et");
        lib.borrow(C_BOOK); // takes last copy
        lib.logout();
        registerAndLogin(lib, "c@x.et");
        lib.reserve(C_BOOK);
        lib.logout();
        // return one copy - now available but queue has c
        lib.returnBook(user(lib, "a@x.et"), C_BOOK);
        // d tries to borrow - should be blocked (reserved for c)
        registerAndLogin(lib, "d@x.et");
        lib.borrow(C_BOOK);
        check("d blocked by hold queue", user(lib, "d@x.et").activeLoans.isEmpty());
        lib.logout();
        // c can borrow
        lib.login("c@x.et","pw");
        lib.borrow(C_BOOK);
        check("c got it", user(lib, "c@x.et").activeLoans.size() == 1);
    }

    @Test
    void testSearchEmptyResult() {
        LibraryManagementSystem.Library lib = newLibrary();
        check("empty", lib.search("nonexistent").isEmpty());
    }

    @Test
    void testMainEntryPoint() throws Exception {
        String input = "0\n";
        java.io.InputStream oldIn = System.in;
        PrintStream oldOut = System.out;
        try {
            System.setIn(new java.io.ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
            System.setOut(new PrintStream(new OutputStream() { public void write(int b) {} }));
            Main.main(new String[]{});
        } finally {
            System.setIn(oldIn);
            System.setOut(oldOut);
        }
        check("main entry point completed", true);
    }

    @Test
    void testMainConsoleFlow() throws Exception {
        // Drive the console main with scripted input then exit.
        String input = String.join("\n",
                "4", "java",          // search
                "1", "Test User", "test@x.et", "pw", // register
                "2", "test@x.et", "pw", // login
                "9",                   // my account
                "5", EFFECTIVE_JAVA,   // borrow
                "7", EFFECTIVE_JAVA,   // renew
                "10", "0",             // pay fine invalid amount
                "3",                   // logout
                "2", "admin@lib.et", "admin123", // login admin
                "16",                  // reports
                "21",                  // audit log
                "18", "14", "3", "5.0", "100.0", // configure
                "19", "1",             // advance date
                "17", "test@x.et", "LIBRARIAN", // change role
                "11", "9780000000099", "New", "Auth", "Cat", "1", // add book
                "12", "9780000000099", "New2", "", "", "2", // edit
                "15", "test@x.et", "0", // waive invalid
                "14",                  // reminders
                "4", "",               // search empty
                "99",                  // invalid option
                "0"                    // exit
        ) + "\n";
        java.io.InputStream oldIn = System.in;
        PrintStream oldOut = System.out;
        try {
            System.setIn(new java.io.ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
            System.setOut(new PrintStream(new OutputStream() { public void write(int b) {} }));
            LibraryManagementSystem.main(new String[]{});
        } finally {
            System.setIn(oldIn);
            System.setOut(oldOut);
        }
        check("main completed", true);
    }

    @Test
    void testMainMenuMoreBranches() throws Exception {
        // Cover more menu branches: return as staff, reserve, delete, backup, invalid role, bad member on return
        String input = String.join("\n",
                "2", "librarian@lib.et", "lib123", // login librarian
                "11", "9780000000098", "Temp", "A", "C", "1", // add
                "13", "9780000000098", // delete
                "6", "nosuch@x.et", "9780134685991", // return as staff, bad member
                "3", // logout
                "1", "B", "b@x.et", "pw",
                "2", "b@x.et", "pw",
                "5", EFFECTIVE_JAVA, // borrow
                "8", DESIGN_PATTERNS, // reserve (available) -> message
                "6", EFFECTIVE_JAVA, // return (self)
                "3",
                "2", "admin@lib.et", "admin123",
                "17", "b@x.et", "BADROLE", // invalid role
                "20", // backup
                "0"
        ) + "\n";
        java.io.InputStream oldIn = System.in;
        PrintStream oldOut = System.out;
        try {
            System.setIn(new java.io.ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
            System.setOut(new PrintStream(new OutputStream() { public void write(int b) {} }));
            LibraryManagementSystem.main(new String[]{});
        } finally {
            System.setIn(oldIn);
            System.setOut(oldOut);
        }
        // cleanup backup files that may be created
        File f1 = new File("backup_books_" + LocalDate.now() + ".csv");
        File f2 = new File("backup_users_" + LocalDate.now() + ".csv");
        if (f1.exists()) f1.delete();
        if (f2.exists()) f2.delete();
        check("main completed", true);
    }

    // =====================================================================
    // Runner
    // =====================================================================

    public static void main(String[] args) {
        LibraryManagementSystemTest tests = new LibraryManagementSystemTest();
        run("SHA-256 hashing is deterministic", tests::testHashing);
        run("register and log in", tests::testRegisterAndLogin);
        run("register rejects invalid and duplicate emails",
                tests::testRegisterRejectsInvalidAndDuplicate);
        run("wrong password and unknown email are rejected",
                tests::testWrongPasswordRejected);
        run("student cannot add books", tests::testStudentCannotAddBook);
        run("circulation requires login", tests::testRequiresLoginForCirculation);
        run("admin-only features are protected", tests::testAccessControlForAdminFeatures);
        run("admin manages roles and policy", tests::testAdminCanManageRolesAndPolicy);

        run("add book validation rules", tests::testAddBookRules);
        run("editing a book respects copies on loan",
                tests::testEditBookRespectsCopiesOnLoan);
        run("cannot delete a book on loan", tests::testDeleteBookBlockedWhileOnLoan);
        run("search by title, author, ISBN and category", tests::testSearch);

        run("borrow sets due date and copies", tests::testBorrowSetsDueDateAndCopies);
        run("borrow limit is enforced", tests::testBorrowLimitEnforced);
        run("same book cannot be borrowed twice", tests::testCannotBorrowSameBookTwice);
        run("no borrowing when no copies are free", tests::testNoCopiesAvailable);
        run("fines above the limit block borrowing",
                tests::testFineAboveLimitBlocksBorrowing);
        run("on-time return has no fine", tests::testOnTimeReturnHasNoFine);
        run("late return fine is days x daily rate", tests::testLateReturnFineIsDaysTimesRate);

        run("hold queue and notification flow", tests::testHoldQueueAndNotification);
        run("reservation rules", tests::testReserveRules);
        run("hold limit is enforced", tests::testHoldLimitEnforced);

        run("renew only once", tests::testRenewOnlyOnce);
        run("overdue book cannot be renewed", tests::testRenewRefusedWhenOverdue);
        run("renewal refused when another member waits",
                tests::testRenewRefusedWhenAnotherMemberWaits);

        run("pay fine validation and balance", tests::testPayFineValidationAndBalance);
        run("only staff can waive fines", tests::testWaiveFineIsStaffOnly);
        run("reminders are not duplicated", tests::testRemindersAreNotDuplicated);

        run("audit log records actions", tests::testAuditLogRecordsActions);
        run("reports run with overdue items", tests::testReportsRunWithOverdueItems);
        run("backup writes CSV files", tests::testBackupWritesCsvFiles);

        REAL_OUT.println();
        REAL_OUT.println("Results: " + passed + " passed, " + failed + " failed, "
                + (passed + failed) + " total");
        if (failed > 0) {
            System.exit(1);
        }
    }
}