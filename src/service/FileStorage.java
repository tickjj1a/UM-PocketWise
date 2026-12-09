package service;

import exception.InvalidAmountException;
import exception.InvalidDataFormatException;
import exception.StorageFullException;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import model.AdminUser;
import model.ExpenseTransaction;
import model.IncomeTransaction;
import model.RecurringExpense;
import model.StudentUser;
import model.Transaction;
import model.User;

/**
 * Handles all .txt File I/O persistence for UM PocketWise.
 * Saves and reloads users.txt and transactions.txt so state survives restarts.
 */
public class FileStorage {
    private final File dataDir;
    private final File usersFile;
    private final File transactionsFile;
    private final File reportFile;

    public FileStorage(String dataDirectoryPath) {
        this.dataDir = new File(dataDirectoryPath);
        this.usersFile = new File(dataDir, "users.txt");
        this.transactionsFile = new File(dataDir, "transactions.txt");
        this.reportFile = new File(dataDir, "campus_report.txt");
    }

    public File getUsersFile() { return usersFile; }
    public File getTransactionsFile() { return transactionsFile; }
    public File getReportFile() { return reportFile; }

    public void initializeAndLoad(BudgetManager manager)
            throws IOException, InvalidDataFormatException, InvalidAmountException, StorageFullException {
        if (!dataDir.exists()) {
            dataDir.mkdirs();
        }

        if (!usersFile.exists() && !transactionsFile.exists()) {
            seedDefaultData(manager);
            saveAll(manager);
            return;
        }

        if (usersFile.exists()) {
            loadUsers(manager);
        }
        if (manager.getUserCount() == 0) {
            seedDefaultUsers(manager);
            saveUsers(manager);
        }
        if (transactionsFile.exists()) {
            loadTransactions(manager);
        }
    }

    public void saveAll(BudgetManager manager) throws IOException {
        saveUsers(manager);
        saveTransactions(manager);
    }

    public void saveUsers(BudgetManager manager) throws IOException {
        if (!dataDir.exists()) {
            dataDir.mkdirs();
        }
        User[] users = manager.getAllUsersCopy();
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(usersFile), StandardCharsets.UTF_8))) {
            writer.write("# ROLE|USER_ID|NAME|EXTRA_FIELDS");
            writer.newLine();
            for (int i = 0; i < users.length; i++) {
                writer.write(users[i].toFileLine());
                writer.newLine();
            }
        }
    }

    public void saveTransactions(BudgetManager manager) throws IOException {
        if (!dataDir.exists()) {
            dataDir.mkdirs();
        }
        Transaction[] list = manager.getAllTransactionsCopy();
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(transactionsFile), StandardCharsets.UTF_8))) {
            writer.write("# TYPE|ID|USER_ID|DATE|AMOUNT|CATEGORY|DESCRIPTION|EXTRA");
            writer.newLine();
            for (int i = 0; i < list.length; i++) {
                writer.write(list[i].toFileLine());
                writer.newLine();
            }
        }
    }

    public void loadUsers(BudgetManager manager)
            throws IOException, InvalidDataFormatException, StorageFullException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(usersFile), StandardCharsets.UTF_8))) {
            String line;
            int lineNo = 0;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                String[] parts = trimmed.split("\\|", -1);
                if (parts.length < 4) {
                    throw new InvalidDataFormatException(
                            "Corrupted line " + lineNo + " in users.txt: " + trimmed);
                }
                String role = parts[0].trim().toUpperCase();
                if ("STUDENT".equals(role)) {
                    double budget = parseDoubleStrict(parts[3], "users.txt line " + lineNo);
                    boolean strict = parts.length >= 5 && Boolean.parseBoolean(parts[4].trim());
                    String pwd = (parts.length >= 6 && !parts[5].trim().isEmpty()) ? parts[5].trim() : "1234";
                    manager.addUser(new StudentUser(parts[1].trim(), parts[2].trim(), budget, strict, pwd));
                } else if ("ADMIN".equals(role)) {
                    String pwd = (parts.length >= 5 && !parts[4].trim().isEmpty()) ? parts[4].trim() : "admin123";
                    manager.addUser(new AdminUser(parts[1].trim(), parts[2].trim(), parts[3].trim(), pwd));
                } else {
                    throw new InvalidDataFormatException(
                            "Unknown user role '" + role + "' at users.txt line " + lineNo);
                }
            }
        }
    }

    public void loadTransactions(BudgetManager manager)
            throws IOException, InvalidDataFormatException, InvalidAmountException, StorageFullException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(transactionsFile), StandardCharsets.UTF_8))) {
            String line;
            int lineNo = 0;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                String[] parts = trimmed.split("\\|", -1);
                if (parts.length < 8) {
                    throw new InvalidDataFormatException(
                            "Corrupted line " + lineNo + " in transactions.txt: " + trimmed);
                }
                String type = parts[0].trim().toUpperCase();
                String id = parts[1].trim();
                String userId = parts[2].trim();
                String date = parts[3].trim();
                double amount = parseDoubleStrict(parts[4], "transactions.txt line " + lineNo);
                String category = parts[5].trim();
                String description = parts[6].trim();
                String extra = parts[7].trim();

                Transaction parsed;
                if ("INCOME".equals(type)) {
                    parsed = new IncomeTransaction(id, userId, date, amount, category, description, extra);
                } else if ("EXPENSE".equals(type)) {
                    String[] ex = extra.split(":", -1);
                    String method = ex.length >= 1 ? ex[0] : "QRPay";
                    boolean essential = ex.length >= 2 && Boolean.parseBoolean(ex[1]);
                    parsed = new ExpenseTransaction(id, userId, date, amount, category, description, method, essential);
                } else if ("RECURRING".equals(type)) {
                    String[] ex = extra.split(":", -1);
                    String method = ex.length >= 1 ? ex[0] : "Auto-Debit";
                    boolean essential = ex.length >= 2 && Boolean.parseBoolean(ex[1]);
                    String cycle = ex.length >= 3 ? ex[2] : "MONTHLY";
                    parsed = new RecurringExpense(id, userId, date, amount, category, description, method, essential, cycle);
                } else {
                    throw new InvalidDataFormatException(
                            "Unknown transaction type '" + type + "' at transactions.txt line " + lineNo);
                }
                manager.loadTransactionDirect(parsed);
            }
        }
    }

    public String exportAdminCampusReport(BudgetManager manager) throws IOException {
        if (!dataDir.exists()) {
            dataDir.mkdirs();
        }
        StringBuilder sb = new StringBuilder();
        sb.append("======================================================\n");
        sb.append("      UM POCKETWISE - CAMPUS BUDGET SUMMARY REPORT    \n");
        sb.append("======================================================\n");
        User[] users = manager.getAllUsersCopy();
        double campusIncome = 0.0;
        double campusExpense = 0.0;
        int studentCount = 0;

        for (int i = 0; i < users.length; i++) {
            if (users[i] instanceof StudentUser) {
                StudentUser s = (StudentUser) users[i];
                studentCount++;
                double inc = manager.calculateTotalIncome(s.getUserId());
                double exp = manager.calculateTotalExpense(s.getUserId());
                double bal = manager.calculateBalance(s.getUserId());
                campusIncome += inc;
                campusExpense += exp;
                sb.append("Student: ").append(s.getName()).append(" (").append(s.getUserId()).append(")\n");
                sb.append("  Monthly Budget : RM ").append(Transaction.formatMoney(s.getMonthlyBudget())).append("\n");
                sb.append("  Total Income   : RM ").append(Transaction.formatMoney(inc)).append("\n");
                sb.append("  Total Expenses : RM ").append(Transaction.formatMoney(exp)).append("\n");
                sb.append("  Net Balance    : RM ").append(Transaction.formatMoney(bal)).append("\n\n");
            }
        }

        sb.append("------------------------------------------------------\n");
        sb.append("Total Students Tracked : ").append(studentCount).append("\n");
        sb.append("Total Transactions     : ").append(manager.getTransactionCount()).append("\n");
        sb.append("Campus Total Income    : RM ").append(Transaction.formatMoney(campusIncome)).append("\n");
        sb.append("Campus Total Expenses  : RM ").append(Transaction.formatMoney(campusExpense)).append("\n");
        sb.append("------------------------------------------------------\n");
        sb.append("Top Campus Spending Categories:\n");
        BudgetManager.CategorySummary summary = manager.computeExpenseCategorySummary(null);
        for (int i = 0; i < summary.length; i++) {
            sb.append("  - ").append(summary.categories[i])
              .append(": RM ").append(Transaction.formatMoney(summary.totals[i]))
              .append(" (").append(summary.counts[i]).append(" items)\n");
        }

        String content = sb.toString();
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(reportFile), StandardCharsets.UTF_8))) {
            writer.write(content);
        }
        return content;
    }

    private void seedDefaultUsers(BudgetManager manager)
            throws StorageFullException, InvalidDataFormatException {
        manager.addUser(new StudentUser("U001", "Aina Farhana (CSN Year 1)", 1000.00, true));
        manager.addUser(new StudentUser("U002", "Daniel Lim (CSN Year 1)", 850.00, false));
        manager.addUser(new AdminUser("A001", "Dr. Hafiz (FSKTM Admin)", "FSKTM"));
    }

    private void seedDefaultData(BudgetManager manager)
            throws StorageFullException, InvalidDataFormatException, InvalidAmountException {
        seedDefaultUsers(manager);

        manager.loadTransactionDirect(new IncomeTransaction(
                "T001", "U001", "2026-12-01", 1200.00, "Allowance",
                "Monthly PTPTN & Family Allowance", "Bank Transfer"));
        manager.loadTransactionDirect(new ExpenseTransaction(
                "T002", "U001", "2026-12-01", 9.50, "Food",
                "Nasi Lemak & Teh Ais at KK12 Cafe", "QRPay", true));
        manager.loadTransactionDirect(new ExpenseTransaction(
                "T003", "U001", "2026-12-02", 11.00, "Food",
                "Chicken Rice at FSKTM Cafeteria", "QRPay", true));
        manager.loadTransactionDirect(new ExpenseTransaction(
                "T004", "U001", "2026-12-02", 14.00, "Transport",
                "RapidKL My50 / Campus Shuttle Top-up", "TnG eWallet", true));
        manager.loadTransactionDirect(new RecurringExpense(
                "T005", "U001", "2026-12-02", 45.00, "Utilities",
                "Prepaid Mobile Data Plan (Unlimited)", "Auto-Debit", true, "MONTHLY"));
        manager.loadTransactionDirect(new RecurringExpense(
                "T006", "U001", "2026-12-02", 29.90, "Entertainment",
                "Streaming & Music Bundle Subscription", "Debit Card", false, "MONTHLY"));
        manager.loadTransactionDirect(new ExpenseTransaction(
                "T007", "U001", "2026-12-03", 145.00, "Food",
                "Group Steamboat Dinner at Mid Valley", "QRPay", false));
        manager.loadTransactionDirect(new ExpenseTransaction(
                "T008", "U001", "2026-12-03", 38.00, "Study",
                "FOP Java Reference Notes & Lab Printing", "Cash", true));

        manager.loadTransactionDirect(new IncomeTransaction(
                "T009", "U002", "2026-12-01", 950.00, "Allowance",
                "Monthly Scholarship Stipend", "Bank Transfer"));
        manager.loadTransactionDirect(new ExpenseTransaction(
                "T010", "U002", "2026-12-02", 24.50, "Food",
                "Lunch & Coffee near UM Central", "QRPay", true));
    }

    private double parseDoubleStrict(String raw, String context) throws InvalidDataFormatException {
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ex) {
            throw new InvalidDataFormatException("Invalid number '" + raw + "' at " + context);
        }
    }
}
