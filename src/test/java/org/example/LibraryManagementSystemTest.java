package org.example;

import org.example.LibraryManagementSystem.*;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import static org.example.LibraryManagementSystem.*;
import static org.junit.jupiter.api.Assertions.*;

public class LibraryManagementSystemTest {

    private static final String EJ = "9780134685991", DP = "9780201633610", C_BOOK = "9780131103627";
    private static final String EXTRA = "9780000000002";
    private static final LocalDate START = LocalDate.of(2027, 1, 1);

    private static Library newLib() { Library l = new Library(); l.today = START; return l; }
    private static User user(Library l, String email) { return l.users.get(email); }
    private static void regLogin(Library l, String email) { l.register("Test " + email, email, "pw"); l.login(email, "pw"); }
    private static void loginLib(Library l) { l.login("librarian@lib.et", "lib123"); }
    private static void loginAdmin(Library l) { l.login("admin@lib.et", "admin123"); }
    private static void assertClose(double e, double a) { assertEquals(e, a, 0.001); }

    private static void deleteBackups(LocalDate d) {
        new File("backup_books_" + d + ".csv").delete();
        new File("backup_users_" + d + ".csv").delete();
    }

    private static void runMain(boolean wrap, String... lines) throws Exception {
        InputStream oldIn = System.in; PrintStream oldOut = System.out;
        try {
            System.setIn(new ByteArrayInputStream((String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8)));
            System.setOut(new PrintStream(OutputStream.nullOutputStream()));
            if (wrap) Main.main(new String[]{}); else LibraryManagementSystem.main(new String[]{});
        } finally { System.setIn(oldIn); System.setOut(oldOut); }
    }

    @Test
    void testHashingCsvAndHelpers() {
        String h = Library.hash("abc");
        assertAll(
            () -> assertEquals(64, h.length()), () -> assertEquals(h, Library.hash("abc")),
            () -> assertNotEquals(h, Library.hash("abd")),
            () -> assertEquals("\"A \"\"quote\"\"\"", Library.csv("A \"quote\"")),
            () -> assertEquals(42, toInt("42", -1)), () -> assertEquals(7, toInt("x", 7)),
            () -> assertEquals(3, toInt("  3 ", 0)),
            () -> assertClose(2.5, toDouble("2.5", 0)), () -> assertClose(1.5, toDouble("bad", 1.5)),
            () -> assertEquals(Role.ADMIN, parseRole("admin")), () -> assertNull(parseRole("nope")));
    }

    @Test
    void testAuthAndRegistration() {
        Library lib = newLib();
        lib.logout(); assertNull(lib.currentUser);
        lib.register("Ann", "ann@x.et", "pw1");
        assertEquals(Role.STUDENT, user(lib, "ann@x.et").role);
        lib.login("ann@x.et", "pw1");
        assertEquals("ann@x.et", lib.currentUser.email);
        lib.logout();
        lib.register("A", "not-an-email", "pw");
        lib.register("", "blank@x.et", "pw");
        lib.register("Imposter", "admin@lib.et", "pw");
        lib.login("admin@lib.et", "wrong"); lib.login("nobody@x.et", "admin123");
        assertAll(
            () -> assertNull(lib.currentUser),
            () -> assertFalse(lib.users.containsKey("not-an-email")),
            () -> assertFalse(lib.users.containsKey("blank@x.et")),
            () -> assertEquals("System Admin", user(lib, "admin@lib.et").name),
            () -> assertEquals(Role.ADMIN, user(lib, "admin@lib.et").role));
    }

    @Test
    void testAccessControl() {
        Library lib = newLib();
        lib.borrow(EJ); lib.payFine(5);
        assertTrue(lib.activeLoans.isEmpty() && lib.finesCollected == 0);

        regLogin(lib, "stu@x.et");
        int before = lib.books.size();
        lib.addBook("9780000000001", "Sneaky", "S", "M", 1);
        lib.editBook(EJ, "Hacked", "", "", ""); lib.deleteBook(EJ);
        lib.changeRole("stu@x.et", Role.ADMIN);
        lib.advanceDate(5); lib.configure(1, 1, 1, 1); lib.sendReminders();
        assertAll(
            () -> assertEquals(before, lib.books.size()),
            () -> assertEquals("Effective Java", lib.books.get(EJ).title),
            () -> assertEquals(Role.STUDENT, user(lib, "stu@x.et").role),
            () -> assertEquals(START, lib.today), () -> assertEquals(14, lib.loanDays),
            () -> assertTrue(user(lib, "stu@x.et").notifications.isEmpty()));
        lib.logout(); loginLib(lib); lib.backup();
        assertFalse(new File("backup_books_" + START + ".csv").exists());
    }

    @Test
    void testAdminRolesPolicyAndDate() {
        Library lib = newLib();
        loginAdmin(lib);
        lib.changeRole("missing@x.et", Role.LIBRARIAN);
        lib.advanceDate(0); lib.advanceDate(-5);
        lib.configure(-1, 1, 1, 1); lib.configure(1, 0, 1, 1);
        lib.configure(1, 1, -1, 1); lib.configure(1, 1, 1, -1);
        assertAll(() -> assertEquals(2, lib.users.size()), () -> assertEquals(START, lib.today), () -> assertEquals(14, lib.loanDays));

        lib.logout(); regLogin(lib, "stu@x.et"); loginAdmin(lib);
        lib.changeRole("stu@x.et", Role.LIBRARIAN);
        lib.configure(21, 4, 2.5, 50.0); lib.configure(0, 4, 2.5, 50.0);
        lib.advanceDate(10);
        assertAll(
            () -> assertEquals(Role.LIBRARIAN, user(lib, "stu@x.et").role),
            () -> assertEquals(21, lib.loanDays), () -> assertEquals(4, lib.borrowLimit),
            () -> assertClose(2.5, lib.dailyFine), () -> assertClose(50.0, lib.fineBlockLimit),
            () -> assertEquals(START.plusDays(10), lib.today));
    }

    @Test
    void testCatalogueAndSearch() {
        Library lib = newLib();
        assertAll(
            () -> assertEquals(1, lib.search("java").size()), () -> assertEquals(1, lib.search("gamma").size()),
            () -> assertEquals(1, lib.search(C_BOOK).size()), () -> assertEquals(2, lib.search("programming").size()),
            () -> assertEquals(1, lib.search("EFFECTIVE").size()), () -> assertTrue(lib.search("zzzz-no-such-book").isEmpty()),
            () -> assertEquals(3, lib.availableBooks().size()));
        lib.viewAvailableBooks();

        loginLib(lib);
        lib.addBook("12345", "Short", "A", "C", 1);
        lib.addBook("9780000000001", "", "A", "C", 1);
        lib.addBook("9780000000001", "New Book", "Author", "Misc", 0);
        assertFalse(lib.books.containsKey("12345") || lib.books.containsKey("9780000000001"));
        lib.addBook("9780000000001", "New Book", "Author", "Misc", 2);
        lib.addBook("9780000000001", "Other", "Other", "Other", 9);
        lib.editBook("9999999999999", "X", "Y", "Z", "1"); lib.deleteBook("9999999999999");
        assertEquals(2, lib.books.get("9780000000001").totalCopies);
        assertEquals(4, lib.books.size());
        lib.logout(); regLogin(lib, "stu@x.et");
        lib.borrow(EJ); lib.borrow(DP);
        lib.logout(); loginLib(lib);
        lib.editBook(EJ, "", "", "", "0");
        assertEquals(1, lib.books.get(EJ).totalCopies);
        lib.editBook(EJ, "Effective Java, 3rd Ed", "", "", "3");
        Book ej = lib.books.get(EJ);
        lib.deleteBook(DP);
        assertAll(
            () -> assertEquals("Effective Java, 3rd Ed", ej.title), () -> assertEquals("Joshua Bloch", ej.author),
            () -> assertEquals(3, ej.totalCopies), () -> assertEquals(2, ej.availableCopies),
            () -> assertTrue(lib.books.containsKey(DP)));
        lib.returnBook(user(lib, "stu@x.et"), DP); lib.deleteBook(DP);
        assertFalse(lib.books.containsKey(DP));
    }

    @Test
    void testBorrowReturnAndFines() {
        Library lib = newLib();
        lib.addBookInternal(EXTRA, "Extra", "Author", "Misc", 1);
        regLogin(lib, "stu@x.et");
        User stu = user(lib, "stu@x.et");
        lib.borrow("9999999999999"); lib.returnBook(stu, EJ);
        assertTrue(stu.activeLoans.isEmpty() && stu.history.isEmpty());

        lib.borrow(EJ);
        assertEquals(START.plusDays(14), stu.activeLoans.get(0).dueDate);
        assertEquals(0, lib.books.get(EJ).availableCopies);
        lib.returnBook(stu, EJ);
        assertClose(0.0, stu.fines);
        assertEquals(START, stu.history.get(0).returnDate);

        lib.borrow(EJ); lib.today = LocalDate.of(2027, 1, 20); lib.returnBook(stu, EJ);
        assertClose(25.0, stu.fines);

        stu.fines = 100.0; lib.borrow(EJ);
        stu.fines = 100.5; lib.borrow(DP);
        assertEquals(1, stu.activeLoans.size());
        stu.fines = 0; lib.borrow(C_BOOK); lib.borrow(C_BOOK); lib.borrow(DP); lib.borrow(EXTRA);
        assertAll(
            () -> assertEquals(3, stu.activeLoans.size()),
            () -> assertEquals(1, lib.books.get(C_BOOK).availableCopies),
            () -> assertEquals(1, lib.books.get(EXTRA).availableCopies));
        lib.logout(); regLogin(lib, "b@x.et"); lib.borrow(EJ);
        assertTrue(user(lib, "b@x.et").activeLoans.isEmpty());
    }

    @Test
    void testHoldsRenewalsAndReserveLimits() {
        Library lib = newLib();
        lib.addBookInternal(EXTRA, "Extra", "Author", "Misc", 1);
        assertEquals(-1, lib.queuePosition(lib.books.get(EJ), user(lib, "admin@lib.et")));

        regLogin(lib, "a@x.et");
        lib.renew(EJ); lib.reserve("9999999999999"); lib.reserve(C_BOOK); lib.reserve(EJ);
        lib.borrow(EJ); lib.reserve(EJ);
        assertEquals(0, lib.holdsOf(user(lib, "a@x.et")));
        Loan loan = user(lib, "a@x.et").activeLoans.get(0);
        lib.renew(EJ); lib.renew(EJ);
        assertEquals(1, loan.renewals); assertEquals(START.plusDays(28), loan.dueDate);
        lib.borrow(C_BOOK); lib.logout();

        regLogin(lib, "b@x.et");
        lib.reserve(EJ); lib.reserve(EJ); lib.borrow(C_BOOK);
        User b = user(lib, "b@x.et");
        assertEquals(1, lib.books.get(EJ).holdQueue.size()); lib.logout();

        lib.login("a@x.et", "pw"); lib.borrow(DP); lib.logout();
        regLogin(lib, "x@x.et"); lib.borrow(EXTRA); lib.logout();
        regLogin(lib, "c@x.et");
        lib.borrow(EJ); lib.reserve(C_BOOK); lib.reserve(DP); lib.reserve(EXTRA);
        assertTrue(user(lib, "c@x.et").activeLoans.isEmpty());
        assertEquals(2, lib.holdsOf(user(lib, "c@x.et")));
        assertTrue(lib.books.get(EXTRA).holdQueue.isEmpty()); lib.logout();

        lib.login("a@x.et", "pw"); lib.renew(DP);
        assertEquals(0, user(lib, "a@x.et").activeLoans.get(2).renewals);
        lib.today = START.plusDays(20); lib.login("x@x.et", "pw"); lib.renew(EXTRA);
        assertEquals(0, user(lib, "x@x.et").activeLoans.get(0).renewals); lib.logout();

        lib.returnBook(user(lib, "a@x.et"), EJ); lib.returnBook(user(lib, "a@x.et"), C_BOOK);
        assertTrue(b.notifications.stream().anyMatch(m -> m.contains("now available")));
        assertTrue(lib.availableBooks().isEmpty()); lib.viewAvailableBooks();
        loginLib(lib); lib.deleteBook(EJ); assertTrue(lib.books.containsKey(EJ)); lib.logout();

        regLogin(lib, "d@x.et"); lib.borrow(EJ); lib.borrow(C_BOOK);
        assertTrue(user(lib, "d@x.et").activeLoans.isEmpty()); lib.logout();
        lib.login("b@x.et", "pw"); assertEquals(1, lib.availableBooks().size()); lib.borrow(EJ);
        assertTrue(lib.books.get(EJ).holdQueue.isEmpty()); lib.logout();
        lib.login("c@x.et", "pw"); lib.borrow(C_BOOK);
        assertEquals(1, user(lib, "c@x.et").activeLoans.size());
    }

    @Test
    void testPaymentsWaiversRemindersReportsAndBackup() throws IOException {
        Library lib = newLib();
        loginAdmin(lib); lib.showAuditLog(); lib.reports(); lib.backup();
        File bf = new File("backup_books_" + START + ".csv"), uf = new File("backup_users_" + START + ".csv");
        try {
            assertTrue(bf.exists() && uf.exists());
            assertTrue(Files.readString(bf.toPath(), StandardCharsets.UTF_8).contains(EJ));
        } finally { deleteBackups(START); }
        lib.logout(); regLogin(lib, "stu@x.et");
        User stu = user(lib, "stu@x.et");
        int before = lib.auditLog.size(); lib.borrow(EJ);
        assertTrue(lib.auditLog.size() > before && lib.auditLog.get(lib.auditLog.size() - 1).contains("borrowed"));
        stu.fines = 20.0; lib.payFine(0); lib.payFine(25); lib.payFine(5);
        assertClose(15.0, stu.fines); assertClose(5.0, lib.finesCollected);
        lib.logout(); regLogin(lib, "a@x.et"); lib.borrow(DP);
        lib.logout(); lib.login("stu@x.et", "pw"); lib.reserve(DP); lib.viewAccount();
        assertEquals(1, lib.holdsOf(stu)); lib.logout();

        loginLib(lib);
        lib.waiveFine("nobody@x.et", 5); lib.waiveFine("stu@x.et", 0); lib.waiveFine("stu@x.et", 50);
        lib.waiveFine("stu@x.et", 10); assertClose(5.0, stu.fines);
        lib.reports(); lib.today = LocalDate.of(2027, 1, 14);
        int nBefore = stu.notifications.size();
        lib.sendReminders(); lib.sendReminders(); assertEquals(nBefore + 1, stu.notifications.size());
        lib.today = LocalDate.of(2027, 1, 20); lib.sendReminders();
        assertEquals(nBefore + 2, stu.notifications.size());
        lib.reports(); lib.showAuditLog(); lib.logout();

        regLogin(lib, "other@x.et"); lib.waiveFine("stu@x.et", 5);
        assertClose(5.0, stu.fines);
    }

    @Test
    void testMainEntryAndConsoleFlows() throws Exception {
        runMain(true, "0");
        runMain(false, "22", "4", "java", "1", "Test User", "test@x.et", "pw", "2", "test@x.et", "pw",
            "9", "5", EJ, "7", EJ, "10", "0", "3", "2", "admin@lib.et", "admin123", "16", "21",
            "18", "14", "3", "5.0", "100.0", "19", "1", "17", "test@x.et", "LIBRARIAN",
            "11", "9780000000099", "New", "Auth", "Cat", "1", "12", "9780000000099", "New2", "", "", "2",
            "15", "test@x.et", "0", "14", "4", "", "99", "0");
        try {
            runMain(false, "2", "librarian@lib.et", "lib123", "11", "9780000000098", "Temp", "A", "C", "1",
                "13", "9780000000098", "6", "nosuch@x.et", EJ, "3", "1", "B", "b@x.et", "pw",
                "2", "b@x.et", "pw", "5", EJ, "8", DP, "6", EJ, "3",
                "2", "admin@lib.et", "admin123", "17", "b@x.et", "BADROLE", "20", "0");
        } finally { deleteBackups(LocalDate.now()); }
    }
}
