package org.example;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Simple console Library Management System
 * Covers: user management & RBAC, catalogue, search, borrow/return,
 * renewals, reservations (hold queue), fines, reminders, reports,
 * configuration, date simulation, backup and audit log.
 * Data is kept in memory (no database).
 */
public class LibraryManagementSystem {

    enum Role { STUDENT, LIBRARIAN, ADMIN }

    // ===================== MODEL =====================

    static class User {
        final String name, email, passwordHash;
        Role role;
        double fines;
        final List<Loan> activeLoans = new ArrayList<>();
        final List<Loan> history = new ArrayList<>();
        final List<String> notifications = new ArrayList<>();

        User(String name, String email, String passwordHash, Role role) {
            this.name = name;
            this.email = email;
            this.passwordHash = passwordHash;
            this.role = role;
        }

        boolean isStaff() {
            return role == Role.LIBRARIAN || role == Role.ADMIN;
        }
    }

    static class Book {
        final String isbn;
        String title, author, category;
        int totalCopies, availableCopies;
        final Deque<User> holdQueue = new ArrayDeque<>();

        Book(String isbn, String title, String author, String category, int copies) {
            this.isbn = isbn;
            this.title = title;
            this.author = author;
            this.category = category;
            this.totalCopies = copies;
            this.availableCopies = copies;
        }

        String status() {
            if (availableCopies > 0) return "Available";
            return holdQueue.isEmpty() ? "Checked Out" : "Checked Out (on hold)";
        }

        @Override
        public String toString() {
            return String.format("%-14s %-30s %-18s %-12s %d/%d available  [%s]",
                    isbn, title, author, category, availableCopies, totalCopies, status());
        }
    }

    static class Loan {
        final Book book;
        final User member;
        final LocalDate borrowDate;
        LocalDate dueDate;
        LocalDate returnDate;
        int renewals;

        Loan(Book book, User member, LocalDate borrowDate, LocalDate dueDate) {
            this.book = book;
            this.member = member;
            this.borrowDate = borrowDate;
            this.dueDate = dueDate;
        }
    }

    // ===================== LIBRARY (business logic) =====================

    static class Library {
        // Policy values. The report leaves these open, so they are configurable defaults.
        int loanDays = 14;
        int borrowLimit = 3;
        int holdLimit = 2;
        int renewalLimit = 1;
        double dailyFine = 5.0;          // ETB per overdue day (report example)
        double fineBlockLimit = 100.0;   // borrowing blocked when unpaid fines exceed this

        LocalDate today = LocalDate.now();
        final Map<String, User> users = new LinkedHashMap<>();   // key: email
        final Map<String, Book> books = new LinkedHashMap<>();   // key: ISBN
        final List<Loan> activeLoans = new ArrayList<>();
        final List<String> auditLog = new ArrayList<>();
        double finesCollected = 0;
        User currentUser = null;

        Library() {
            users.put("admin@lib.et", new User("System Admin", "admin@lib.et", hash("admin123"), Role.ADMIN));
            users.put("librarian@lib.et", new User("Head Librarian", "librarian@lib.et", hash("lib123"), Role.LIBRARIAN));
            addBookInternal("9780131103627", "The C Programming Language", "Kernighan & Ritchie", "Programming", 2);
            addBookInternal("9780134685991", "Effective Java", "Joshua Bloch", "Programming", 1);
            addBookInternal("9780201633610", "Design Patterns", "Gamma et al.", "Software", 1);
        }

        // ---------- helpers ----------

        static String hash(String text) {
            try {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] d = md.digest(text.getBytes(StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                for (byte b : d) sb.append(String.format("%02x", b));
                return sb.toString();
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        static boolean blank(String s) {
            return s == null || s.trim().isEmpty();
        }

        static double round2(double v) {
            return Math.round(v * 100) / 100.0;
        }

        static String csv(String s) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }

        void addBookInternal(String isbn, String title, String author, String category, int copies) {
            books.put(isbn, new Book(isbn, title, author, category, copies));
        }

        void log(String action) {
            String who = currentUser == null ? "guest" : currentUser.email;
            auditLog.add(today + " " + who + " " + action);
        }

        void notifyUser(User u, String message) {
            u.notifications.add(message);
            System.out.println("  [notification -> " + u.email + "] " + message);
        }

        Loan findLoan(User u, String isbn) {
            for (Loan l : u.activeLoans) {
                if (l.book.isbn.equals(isbn)) return l;
            }
            return null;
        }

        int holdsOf(User u) {
            int n = 0;
            for (Book b : books.values()) {
                if (b.holdQueue.contains(u)) n++;
            }
            return n;
        }

        boolean requireLogin() {
            if (currentUser == null) {
                System.out.println("Please log in first.");
                return false;
            }
            return true;
        }

        boolean requireStaff() {
            if (!requireLogin()) return false;
            if (!currentUser.isStaff()) {
                System.out.println("Access denied: staff only.");
                return false;
            }
            return true;
        }

        boolean requireAdmin() {
            if (!requireLogin()) return false;
            if (currentUser.role != Role.ADMIN) {
                System.out.println("Access denied: administrators only.");
                return false;
            }
            return true;
        }

        // ---------- User management (FR-13, FR-14) ----------

        void register(String name, String email, String password) {
            if (blank(name) || blank(email) || blank(password) || !email.contains("@")) {
                System.out.println("Name, a valid email and a password are required.");
                return;
            }
            if (users.containsKey(email)) {
                System.out.println("This email is already registered.");
                return;
            }
            users.put(email, new User(name, email, hash(password), Role.STUDENT));
            log("registered " + email);
            System.out.println("Registration successful. You can now log in.");
        }

        void login(String email, String password) {
            User u = users.get(email);
            if (u == null || !u.passwordHash.equals(hash(password))) {
                System.out.println("Invalid email or password.");
                return;
            }
            currentUser = u;
            log("login");
            System.out.println("Welcome, " + u.name + " (" + u.role + ").");
        }

        void logout() {
            if (currentUser == null) {
                System.out.println("You are not logged in.");
                return;
            }
            log("logout");
            System.out.println("Goodbye, " + currentUser.name + ".");
            currentUser = null;
        }

        void changeRole(String email, Role role) {
            if (!requireAdmin()) return;
            User u = users.get(email);
            if (u == null) {
                System.out.println("No such user.");
                return;
            }
            u.role = role;
            log("changed role of " + email + " to " + role);
            System.out.println("Role updated.");
        }

        // ---------- Catalogue management (FR-1) ----------

        void addBook(String isbn, String title, String author, String category, int copies) {
            if (!requireStaff()) return;
            if (!isbn.matches("\\d{10}|\\d{13}")) {
                System.out.println("ISBN must be 10 or 13 digits.");
                return;
            }
            if (books.containsKey(isbn)) {
                System.out.println("A book with this ISBN already exists.");
                return;
            }
            if (blank(title) || blank(author) || blank(category) || copies < 1) {
                System.out.println("Title, author, category and at least one copy are required.");
                return;
            }
            addBookInternal(isbn, title, author, category, copies);
            log("added book " + isbn);
            System.out.println("Book added.");
        }

        void editBook(String isbn, String title, String author, String category, String copiesText) {
            if (!requireStaff()) return;
            Book b = books.get(isbn);
            if (b == null) {
                System.out.println("Book not found.");
                return;
            }
            if (!blank(title)) b.title = title;
            if (!blank(author)) b.author = author;
            if (!blank(category)) b.category = category;
            if (!blank(copiesText)) {
                int newTotal = toInt(copiesText, -1);
                int checkedOut = b.totalCopies - b.availableCopies;
                if (newTotal < checkedOut) {
                    System.out.println("Total cannot be below the " + checkedOut + " copies currently on loan.");
                    return;
                }
                b.totalCopies = newTotal;
                b.availableCopies = newTotal - checkedOut;
            }
            log("edited book " + isbn);
            System.out.println("Book updated.");
        }

        void deleteBook(String isbn) {
            if (!requireStaff()) return;
            Book b = books.get(isbn);
            if (b == null) {
                System.out.println("Book not found.");
                return;
            }
            if (b.availableCopies != b.totalCopies || !b.holdQueue.isEmpty()) {
                System.out.println("Cannot delete: copies are still on loan or on hold.");
                return;
            }
            books.remove(isbn);
            log("deleted book " + isbn);
            System.out.println("Book removed from catalogue.");
        }

        // ---------- Search (FR-2, FR-3) ----------

        List<Book> search(String keyword) {
            List<Book> result = new ArrayList<>();
            String k = keyword.toLowerCase();
            for (Book b : books.values()) {
                if (b.title.toLowerCase().contains(k) || b.author.toLowerCase().contains(k)
                        || b.isbn.contains(k) || b.category.toLowerCase().contains(k)) {
                    result.add(b);
                }
            }
            return result;
        }

        List<Book> availableBooks() {
            List<Book> result = new ArrayList<>();
            for (Book b : books.values()) {
                if (b.availableCopies > 0
                        && (b.holdQueue.isEmpty() || b.holdQueue.peek() == currentUser)) {
                    result.add(b);
                }
            }
            return result;
        }

        void viewAvailableBooks() {
            List<Book> available = availableBooks();
            if (available.isEmpty()) {
                System.out.println("No books are currently available.");
                return;
            }
            System.out.println("--- Available books (" + available.size() + ") ---");
            for (Book b : available) {
                System.out.println(b);
            }
        }

        // ---------- Circulation (FR-5 to FR-9) ----------

        void borrow(String isbn) {
            if (!requireLogin()) return;
            Book b = books.get(isbn);
            if (b == null) {
                System.out.println("Book not found.");
                return;
            }
            if (currentUser.fines > fineBlockLimit) {
                System.out.printf("Borrowing blocked: unpaid fines ETB %.2f exceed the limit of ETB %.2f.%n",
                        currentUser.fines, fineBlockLimit);
                return;
            }
            if (currentUser.activeLoans.size() >= borrowLimit) {
                System.out.println("Borrowing limit of " + borrowLimit + " reached. Return a book first.");
                return;
            }
            if (findLoan(currentUser, isbn) != null) {
                System.out.println("You already have this book on loan.");
                return;
            }
            if (!b.holdQueue.isEmpty() && b.holdQueue.peek() != currentUser) {
                System.out.println("This book is reserved for other members. You can reserve it instead.");
                return;
            }
            if (b.availableCopies == 0) {
                System.out.println("No copies available. You can reserve it instead.");
                return;
            }
            if (!b.holdQueue.isEmpty()) b.holdQueue.poll();   // this member was first in the hold queue

            LocalDate due = today.plusDays(loanDays);
            Loan loan = new Loan(b, currentUser, today, due);
            b.availableCopies--;
            activeLoans.add(loan);
            currentUser.activeLoans.add(loan);
            currentUser.history.add(loan);
            log("borrowed " + isbn);
            System.out.println("Borrowed '" + b.title + "'. Due date: " + due);
        }

        void returnBook(User member, String isbn) {
            Loan loan = findLoan(member, isbn);
            if (loan == null) {
                System.out.println("No active loan of this book for " + member.email + ".");
                return;
            }
            Book b = loan.book;
            long lateDays = Math.max(0, ChronoUnit.DAYS.between(loan.dueDate, today));
            double fine = round2(lateDays * dailyFine);
            loan.returnDate = today;
            activeLoans.remove(loan);
            member.activeLoans.remove(loan);
            b.availableCopies++;
            log("returned " + isbn + " from " + member.email);

            if (lateDays > 0) {
                System.out.println("Returned '" + b.title + "'. Late by " + lateDays + " day(s).");
                member.fines = round2(member.fines + fine);
                notifyUser(member, String.format("Overdue fine of ETB %.2f for '%s' (%d day(s) late).",
                        fine, b.title, lateDays));
            } else {
                System.out.println("Returned '" + b.title + "'. On time, no fine.");
            }
            if (!b.holdQueue.isEmpty()) {
                notifyUser(b.holdQueue.peek(), "'" + b.title + "' is now available. Please borrow it soon.");
            }
        }

        void renew(String isbn) {
            if (!requireLogin()) return;
            Loan loan = findLoan(currentUser, isbn);
            if (loan == null) {
                System.out.println("You do not have this book on loan.");
                return;
            }
            if (loan.renewals >= renewalLimit) {
                System.out.println("Renewal limit reached for this book.");
                return;
            }
            if (today.isAfter(loan.dueDate)) {
                System.out.println("Overdue books cannot be renewed. Return it and pay any fine.");
                return;
            }
            if (!loan.book.holdQueue.isEmpty()) {
                System.out.println("Cannot renew: other members are waiting for this book.");
                return;
            }
            loan.dueDate = loan.dueDate.plusDays(loanDays);
            loan.renewals++;
            log("renewed " + isbn);
            System.out.println("Renewed. New due date: " + loan.dueDate);
        }

        void reserve(String isbn) {
            if (!requireLogin()) return;
            Book b = books.get(isbn);
            if (b == null) {
                System.out.println("Book not found.");
                return;
            }
            if (b.availableCopies > 0) {
                System.out.println("Copies are available. Please borrow it instead.");
                return;
            }
            if (findLoan(currentUser, isbn) != null) {
                System.out.println("You already have this book on loan.");
                return;
            }
            if (b.holdQueue.contains(currentUser)) {
                System.out.println("You are already on the hold list for this book.");
                return;
            }
            if (holdsOf(currentUser) >= holdLimit) {
                System.out.println("Hold limit of " + holdLimit + " reached. Cancel another hold first.");
                return;
            }
            b.holdQueue.add(currentUser);
            log("reserved " + isbn);
            System.out.println("Reserved '" + b.title + "'. Your position in the queue: " + b.holdQueue.size());
        }

        // ---------- Fines (FR-10) ----------

        void payFine(double amount) {
            if (!requireLogin()) return;
            if (amount <= 0 || amount > currentUser.fines) {
                System.out.printf("Enter an amount between 0 and ETB %.2f.%n", currentUser.fines);
                return;
            }
            currentUser.fines = round2(currentUser.fines - amount);
            finesCollected = round2(finesCollected + amount);
            log("paid fine ETB " + amount);
            System.out.printf("Paid ETB %.2f. Remaining balance: ETB %.2f%n", amount, currentUser.fines);
        }

        void waiveFine(String email, double amount) {
            if (!requireStaff()) return;
            User u = users.get(email);
            if (u == null || amount <= 0 || amount > u.fines) {
                System.out.println("Invalid member or amount.");
                return;
            }
            u.fines = round2(u.fines - amount);
            log("waived ETB " + amount + " for " + email);
            notifyUser(u, String.format("A fine of ETB %.2f was waived by staff.", amount));
        }

        // ---------- Notifications (FR-11) ----------

        void sendReminders() {
            if (!requireStaff()) return;
            int sent = 0;
            for (Loan loan : activeLoans) {
                long daysLeft = ChronoUnit.DAYS.between(today, loan.dueDate);
                String msg = null;
                if (daysLeft < 0) {
                    msg = String.format("OVERDUE: '%s' was due %s. Fine so far ETB %.2f.",
                            loan.book.title, loan.dueDate, -daysLeft * dailyFine);
                } else if (daysLeft <= 2) {
                    msg = "REMINDER: '" + loan.book.title + "' is due on " + loan.dueDate + ".";
                }
                // duplicate suppression: do not resend an identical message
                if (msg != null && !loan.member.notifications.contains(msg)) {
                    notifyUser(loan.member, msg);
                    sent++;
                }
            }
            log("sent " + sent + " reminder(s)");
            System.out.println(sent + " reminder(s) sent.");
        }

        // ---------- Account view ----------

        void viewAccount() {
            if (!requireLogin()) return;
            User u = currentUser;
            System.out.println("Name: " + u.name + " | Email: " + u.email + " | Role: " + u.role);
            System.out.printf("Unpaid fines: ETB %.2f%n", u.fines);
            System.out.println("Current loans:");
            if (u.activeLoans.isEmpty()) System.out.println("  none");
            for (Loan l : u.activeLoans) {
                System.out.println("  " + l.book.title + " | due " + l.dueDate
                        + (l.renewals > 0 ? " (renewed)" : ""));
            }
            System.out.println("Holds:");
            boolean any = false;
            for (Book b : books.values()) {
                if (b.holdQueue.contains(u)) {
                    any = true;
                    System.out.println("  " + b.title + " (queue position " + queuePosition(b, u) + ")");
                }
            }
            if (!any) System.out.println("  none");
            System.out.println("Borrowing history: " + u.history.size() + " item(s)");
            System.out.println("Recent notifications:");
            int start = Math.max(0, u.notifications.size() - 5);
            if (u.notifications.isEmpty()) System.out.println("  none");
            for (int i = start; i < u.notifications.size(); i++) {
                System.out.println("  - " + u.notifications.get(i));
            }
        }

        int queuePosition(Book b, User u) {
            int pos = 1;
            for (User x : b.holdQueue) {
                if (x == u) return pos;
                pos++;
            }
            return -1;
        }

        // ---------- Reports (FR-12) ----------

        void reports() {
            if (!requireStaff()) return;
            System.out.println("\n--- Inventory ---");
            for (Book b : books.values()) System.out.println(b);

            System.out.println("\n--- Overdue items ---");
            boolean any = false;
            double outstanding = 0;
            for (Loan l : activeLoans) {
                long late = ChronoUnit.DAYS.between(l.dueDate, today);
                if (late > 0) {
                    any = true;
                    System.out.printf("%s | %s | %d day(s) late | fine ETB %.2f%n",
                            l.member.name, l.book.title, late, late * dailyFine);
                }
            }
            if (!any) System.out.println("None");

            int totalLoans = 0;
            int membersWithLoans = 0;
            double unpaid = 0;
            for (User u : users.values()) {
                totalLoans += u.history.size();
                if (!u.activeLoans.isEmpty()) membersWithLoans++;
                unpaid += u.fines;
            }
            System.out.println("\n--- Circulation ---");
            System.out.println("Total loans ever: " + totalLoans + " | Currently on loan: " + activeLoans.size());
            System.out.println("\n--- Users ---");
            System.out.println("Registered: " + users.size() + " | With active loans: " + membersWithLoans);
            System.out.println("\n--- Fines ---");
            System.out.printf("Outstanding: ETB %.2f | Collected: ETB %.2f%n", unpaid, finesCollected);
        }

        // ---------- Administration (FR-14, NFR-8, backup, logs) ----------

        void configure(int newLoanDays, int newBorrowLimit, double newDailyFine, double newFineBlockLimit) {
            if (!requireAdmin()) return;
            if (newLoanDays < 1 || newBorrowLimit < 1 || newDailyFine < 0 || newFineBlockLimit < 0) {
                System.out.println("Invalid setting values.");
                return;
            }
            loanDays = newLoanDays;
            borrowLimit = newBorrowLimit;
            dailyFine = newDailyFine;
            fineBlockLimit = newFineBlockLimit;
            log("changed policy settings");
            System.out.println("Settings updated.");
        }

        void advanceDate(int days) {
            if (!requireAdmin()) return;
            if (days < 1) {
                System.out.println("Enter a positive number of days.");
                return;
            }
            today = today.plusDays(days);
            log("advanced system date by " + days + " day(s)");
            System.out.println("System date is now " + today + " (used for due dates and fines).");
        }

        void backup() {
            if (!requireAdmin()) return;
            StringBuilder bookCsv = new StringBuilder("isbn,title,author,category,total,available\n");
            for (Book b : books.values()) {
                bookCsv.append(b.isbn).append(',').append(csv(b.title)).append(',').append(csv(b.author))
                        .append(',').append(csv(b.category)).append(',').append(b.totalCopies)
                        .append(',').append(b.availableCopies).append('\n');
            }
            StringBuilder userCsv = new StringBuilder("email,name,role,fines\n");
            for (User u : users.values()) {
                userCsv.append(csv(u.email)).append(',').append(csv(u.name)).append(',')
                        .append(u.role).append(',').append(u.fines).append('\n');
            }
            try {
                Files.write(Paths.get("backup_books_" + today + ".csv"),
                        bookCsv.toString().getBytes(StandardCharsets.UTF_8));
                Files.write(Paths.get("backup_users_" + today + ".csv"),
                        userCsv.toString().getBytes(StandardCharsets.UTF_8));
                log("created backup");
                System.out.println("Backup saved: backup_books_" + today + ".csv and backup_users_" + today + ".csv");
            } catch (IOException e) {
                System.out.println("Backup failed: " + e.getMessage());
            }
        }

        void showAuditLog() {
            if (!requireAdmin()) return;
            System.out.println("--- Audit log ---");
            if (auditLog.isEmpty()) System.out.println("(empty)");
            for (String entry : auditLog) System.out.println(entry);
        }
    }

    // ===================== CONSOLE UI =====================

    static String ask(Scanner sc, String prompt) {
        System.out.print(prompt);
        return sc.nextLine().trim();
    }

    static int toInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    static double toDouble(String s, double def) {
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    static Role parseRole(String s) {
        try {
            return Role.valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static void printMenu(Library lib) {
        System.out.println("\n========================================");
        System.out.println("Logged in : " + (lib.currentUser == null
                ? "nobody (guest)"
                : lib.currentUser.name + " [" + lib.currentUser.role + "]"));
        System.out.println("System date: " + lib.today);
        System.out.println("----------------------------------------");
        System.out.println(" 1  Register              2  Login");
        System.out.println(" 3  Logout                4  Search books");
        System.out.println(" 5  Borrow book           6  Return book");
        System.out.println(" 7  Renew book            8  Reserve book");
        System.out.println(" 9  My account           10  Pay fine");
        System.out.println("22  View available books");
        System.out.println("--- Staff (librarian/admin) ---");
        System.out.println("11  Add book             12  Edit book");
        System.out.println("13  Delete book          14  Send reminders");
        System.out.println("15  Waive fine           16  Reports");
        System.out.println("--- Admin only ---");
        System.out.println("17  Change user role     18  Configure policy");
        System.out.println("19  Advance system date  20  Backup data");
        System.out.println("21  View audit log");
        System.out.println(" 0  Exit");
        System.out.println("----------------------------------------");
    }

    public static void main(String[] args) {
        Library lib = new Library();
        Scanner sc = new Scanner(System.in);
        System.out.println("=== Library Management System (Woldia University) ===");
        System.out.println("Demo accounts: admin@lib.et / admin123   librarian@lib.et / lib123");

        boolean running = true;
        while (running) {
            printMenu(lib);
            String choice = ask(sc, "Choose option: ");
            switch (choice) {
                case "1":
                    lib.register(ask(sc, "Name: "), ask(sc, "Email: "), ask(sc, "Password: "));
                    break;
                case "2":
                    lib.login(ask(sc, "Email: "), ask(sc, "Password: "));
                    break;
                case "3":
                    lib.logout();
                    break;
                case "4": {
                    String kw = ask(sc, "Search (title / author / ISBN / category): ");
                    if (kw.isEmpty()) {
                        System.out.println("Enter a search term.");
                        break;
                    }
                    List<Book> found = lib.search(kw);
                    if (found.isEmpty()) System.out.println("No results found.");
                    for (Book b : found) System.out.println(b);
                    break;
                }
                case "5":
                    lib.borrow(ask(sc, "ISBN: "));
                    break;
                case "6": {
                    if (!lib.requireLogin()) break;
                    User member = lib.currentUser;
                    if (member.isStaff()) {
                        member = lib.users.get(ask(sc, "Member email: "));
                        if (member == null) {
                            System.out.println("No such member.");
                            break;
                        }
                    }
                    lib.returnBook(member, ask(sc, "ISBN: "));
                    break;
                }
                case "7":
                    lib.renew(ask(sc, "ISBN: "));
                    break;
                case "8":
                    lib.reserve(ask(sc, "ISBN: "));
                    break;
                case "9":
                    lib.viewAccount();
                    break;
                case "10":
                    lib.payFine(toDouble(ask(sc, "Amount (ETB): "), 0));
                    break;
                case "11":
                    lib.addBook(ask(sc, "ISBN (10 or 13 digits): "), ask(sc, "Title: "),
                            ask(sc, "Author: "), ask(sc, "Category: "),
                            toInt(ask(sc, "Number of copies: "), 0));
                    break;
                case "12":
                    lib.editBook(ask(sc, "ISBN: "), ask(sc, "New title (blank = keep): "),
                            ask(sc, "New author (blank = keep): "), ask(sc, "New category (blank = keep): "),
                            ask(sc, "New total copies (blank = keep): "));
                    break;
                case "13":
                    lib.deleteBook(ask(sc, "ISBN: "));
                    break;
                case "14":
                    lib.sendReminders();
                    break;
                case "15":
                    lib.waiveFine(ask(sc, "Member email: "), toDouble(ask(sc, "Amount (ETB): "), 0));
                    break;
                case "16":
                    lib.reports();
                    break;
                case "17": {
                    String email = ask(sc, "User email: ");
                    Role role = parseRole(ask(sc, "New role (STUDENT / LIBRARIAN / ADMIN): "));
                    if (role == null) System.out.println("Unknown role.");
                    else lib.changeRole(email, role);
                    break;
                }
                case "18": {
                    if (!lib.requireAdmin()) break;
                    int d = toInt(ask(sc, "Loan days [" + lib.loanDays + "]: "), lib.loanDays);
                    int b = toInt(ask(sc, "Borrow limit [" + lib.borrowLimit + "]: "), lib.borrowLimit);
                    double f = toDouble(ask(sc, "Fine per day ETB [" + lib.dailyFine + "]: "), lib.dailyFine);
                    double lim = toDouble(ask(sc, "Borrowing blocked above fines ETB [" + lib.fineBlockLimit + "]: "),
                            lib.fineBlockLimit);
                    lib.configure(d, b, f, lim);
                    break;
                }
                case "19":
                    lib.advanceDate(toInt(ask(sc, "Days to advance: "), 0));
                    break;
                case "20":
                    lib.backup();
                    break;
                case "21":
                    lib.showAuditLog();
                    break;
                case "22":
                    lib.viewAvailableBooks();
                    break;
                case "0":
                    running = false;
                    break;
                default:
                    System.out.println("Invalid option.");
            }
        }
        System.out.println("Goodbye.");
        sc.close();
    }
}