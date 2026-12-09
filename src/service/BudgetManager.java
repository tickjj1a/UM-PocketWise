package service;

import exception.BudgetExceededException;
import exception.InvalidAmountException;
import exception.InvalidDataFormatException;
import exception.StorageFullException;
import exception.TransactionNotFoundException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import model.ExpenseTransaction;
import model.RecurringExpense;
import model.StudentUser;
import model.Transaction;
import model.User;

/**
 * Core backend manager using ONLY plain Java arrays and integer counters.
 * Strictly avoids java.util.* Collections (no ArrayList, LinkedList, HashMap).
 */
public class BudgetManager {
    public static final int MAX_TRANSACTIONS = 200;
    public static final int MAX_USERS = 50;
    public static final int MAX_CATEGORIES = 30;

    private final Transaction[] transactions;
    private int transactionCount;

    private final User[] users;
    private int userCount;

    private int nextTransactionNumber;

    public BudgetManager() {
        this.transactions = new Transaction[MAX_TRANSACTIONS];
        this.transactionCount = 0;
        this.users = new User[MAX_USERS];
        this.userCount = 0;
        this.nextTransactionNumber = 1;
    }

    public void addUser(User user) throws StorageFullException, InvalidDataFormatException {
        if (user == null || user.getUserId() == null || user.getUserId().trim().isEmpty()) {
            throw new InvalidDataFormatException("User ID cannot be empty.");
        }
        if (userCount >= MAX_USERS) {
            throw new StorageFullException("User array is full (max " + MAX_USERS + ").", MAX_USERS);
        }
        users[userCount] = user;
        userCount++;
    }

    public String generateNextStudentId() {
        int nextNum = 1;
        for (int i = 0; i < userCount; i++) {
            String uid = users[i].getUserId();
            if (uid != null && uid.startsWith("U") && uid.length() > 1) {
                try {
                    int n = Integer.parseInt(uid.substring(1));
                    if (n >= nextNum) {
                        nextNum = n + 1;
                    }
                } catch (NumberFormatException ignored) {
                    // Skip non-numeric IDs
                }
            }
        }
        if (nextNum < 10) return "U00" + nextNum;
        if (nextNum < 100) return "U0" + nextNum;
        return "U" + nextNum;
    }

    public StudentUser registerStudent(String name, double monthlyBudget, boolean strictBudgetMode)
            throws InvalidDataFormatException, InvalidAmountException, StorageFullException {
        return registerStudent(name, monthlyBudget, strictBudgetMode, "1234");
    }

    public StudentUser registerStudent(String name, double monthlyBudget, boolean strictBudgetMode, String password)
            throws InvalidDataFormatException, InvalidAmountException, StorageFullException {
        if (name == null || name.trim().isEmpty()) {
            throw new InvalidDataFormatException("Student name cannot be blank.");
        }
        if (password == null || password.trim().length() < 4) {
            throw new InvalidDataFormatException("Password must be at least 4 characters long.");
        }
        if (findUserByLogin(name.trim()) != null) {
            throw new InvalidDataFormatException("An account with this name already exists. Please sign in or choose another name.");
        }
        if (Double.isNaN(monthlyBudget) || Double.isInfinite(monthlyBudget)
                || monthlyBudget <= 0.0 || monthlyBudget > 100000.0) {
            throw new InvalidAmountException(
                    "Monthly budget must be between RM 0.01 and RM 100,000.00.", monthlyBudget);
        }
        String newId = generateNextStudentId();
        StudentUser created = new StudentUser(newId, name.trim(), monthlyBudget, strictBudgetMode, password.trim());
        addUser(created);
        return created;
    }

    public User findUserByLogin(String identifier) {
        if (identifier == null || identifier.trim().isEmpty()) {
            return null;
        }
        String q = identifier.trim();
        for (int i = 0; i < userCount; i++) {
            if (users[i].getUserId().equalsIgnoreCase(q) || users[i].getName().equalsIgnoreCase(q)) {
                return users[i];
            }
        }
        return null;
    }

    public Transaction findTransactionById(String id) {
        int idx = findTransactionIndexById(id);
        return idx == -1 ? null : transactions[idx];
    }

    public User findUserById(String userId) {
        if (userId == null) {
            return null;
        }
        for (int i = 0; i < userCount; i++) {
            if (users[i].getUserId().equals(userId)) {
                return users[i];
            }
        }
        return null;
    }

    public User[] getAllUsersCopy() {
        User[] copy = new User[userCount];
        for (int i = 0; i < userCount; i++) {
            copy[i] = users[i];
        }
        return copy;
    }

    public int getUserCount() {
        return userCount;
    }

    public String generateNextTransactionId() {
        String id;
        do {
            int n = nextTransactionNumber++;
            if (n < 10) {
                id = "T00" + n;
            } else if (n < 100) {
                id = "T0" + n;
            } else {
                id = "T" + n;
            }
        } while (findTransactionIndexById(id) != -1);
        return id;
    }

    /**
     * Loads an existing transaction from FileStorage without triggering Strict Budget Mode blocking.
     */
    public void loadTransactionDirect(Transaction t)
            throws StorageFullException, InvalidAmountException, InvalidDataFormatException {
        validateBasicTransaction(t);
        if (transactionCount >= MAX_TRANSACTIONS) {
            throw new StorageFullException(
                    "Transaction storage capacity reached (" + MAX_TRANSACTIONS + ").", MAX_TRANSACTIONS);
        }
        transactions[transactionCount] = t;
        transactionCount++;
        syncNextIdCounter(t.getId());
    }

    /**
     * Adds a new transaction while enforcing all FOP business rules and custom exceptions.
     */
    public void addTransaction(Transaction t)
            throws InvalidAmountException, InvalidDataFormatException,
                   BudgetExceededException, StorageFullException {
        validateBasicTransaction(t);

        if (transactionCount >= MAX_TRANSACTIONS) {
            throw new StorageFullException(
                    "Transaction storage is full (max " + MAX_TRANSACTIONS + " records).", MAX_TRANSACTIONS);
        }

        // Enforce Strict Budget Mode for expenses (ExpenseTransaction & RecurringExpense)
        if (t instanceof ExpenseTransaction) {
            User owner = findUserById(t.getUserId());
            if (owner instanceof StudentUser) {
                StudentUser student = (StudentUser) owner;
                double currentExpense = calculateTotalExpense(student.getUserId());
                double projectedExpense = currentExpense + t.getAmount();
                if (student.isStrictBudgetMode() && projectedExpense > student.getMonthlyBudget()) {
                    throw new BudgetExceededException(
                            "Strict Budget Mode blocked this expense: RM "
                                    + Transaction.formatMoney(projectedExpense)
                                    + " exceeds your RM "
                                    + Transaction.formatMoney(student.getMonthlyBudget())
                                    + " monthly budget cap.",
                            projectedExpense,
                            student.getMonthlyBudget());
                }
            }
        }

        transactions[transactionCount] = t;
        transactionCount++;
        syncNextIdCounter(t.getId());
    }

    /**
     * Deletes a transaction by ID using plain array left-shifting (no ArrayList.remove).
     */
    public Transaction deleteTransaction(String id) throws TransactionNotFoundException {
        int index = findTransactionIndexById(id);
        if (index == -1) {
            throw new TransactionNotFoundException(
                    "Transaction ID '" + (id == null ? "" : id) + "' was not found in storage.", id);
        }

        Transaction removed = transactions[index];
        for (int i = index; i < transactionCount - 1; i++) {
            transactions[i] = transactions[i + 1];
        }
        transactions[transactionCount - 1] = null;
        transactionCount--;
        return removed;
    }

    public void updateStudentBudget(String userId, double newBudget, boolean strictBudgetMode)
            throws InvalidAmountException, InvalidDataFormatException {
        if (Double.isNaN(newBudget) || newBudget <= 0.0 || newBudget > 100000.0) {
            throw new InvalidAmountException(
                    "Monthly budget must be between RM 0.01 and RM 100,000.00.", newBudget);
        }
        User u = findUserById(userId);
        if (!(u instanceof StudentUser)) {
            throw new InvalidDataFormatException("Student account not found: " + userId);
        }
        StudentUser student = (StudentUser) u;
        student.setMonthlyBudget(newBudget);
        student.setStrictBudgetMode(strictBudgetMode);
    }

    public Transaction[] getAllTransactionsCopy() {
        Transaction[] copy = new Transaction[transactionCount];
        for (int i = 0; i < transactionCount; i++) {
            copy[i] = transactions[i];
        }
        return copy;
    }

    public Transaction[] getTransactionsByUser(String userId) {
        int matchCount = 0;
        for (int i = 0; i < transactionCount; i++) {
            if (transactions[i].getUserId().equals(userId)) {
                matchCount++;
            }
        }
        Transaction[] result = new Transaction[matchCount];
        int pos = 0;
        for (int i = 0; i < transactionCount; i++) {
            if (transactions[i].getUserId().equals(userId)) {
                result[pos++] = transactions[i];
            }
        }
        return result;
    }

    public int getTransactionCount() {
        return transactionCount;
    }

    /**
     * Polymorphic balance calculation: sums getSignedAmount() across all subclasses.
     */
    public double calculateBalance(String userId) {
        double balance = 0.0;
        for (int i = 0; i < transactionCount; i++) {
            if (transactions[i].getUserId().equals(userId)) {
                balance += transactions[i].getSignedAmount();
            }
        }
        return balance;
    }

    public double calculateTotalIncome(String userId) {
        double total = 0.0;
        for (int i = 0; i < transactionCount; i++) {
            if (transactions[i].getUserId().equals(userId) && transactions[i].getSignedAmount() > 0) {
                total += transactions[i].getAmount();
            }
        }
        return total;
    }

    public double calculateTotalExpense(String userId) {
        double total = 0.0;
        for (int i = 0; i < transactionCount; i++) {
            if (transactions[i].getUserId().equals(userId) && transactions[i].getSignedAmount() < 0) {
                total += transactions[i].getAmount();
            }
        }
        return total;
    }

    public double calculateRecurringAnnualTotal(String userId) {
        double total = 0.0;
        for (int i = 0; i < transactionCount; i++) {
            if (transactions[i].getUserId().equals(userId) && transactions[i] instanceof RecurringExpense) {
                total += ((RecurringExpense) transactions[i]).getAnnualProjectedCost();
            }
        }
        return total;
    }

    /**
     * Parallel plain-array replacement for HashMap<String, Double> category totals.
     */
    public static class CategorySummary {
        public final String[] categories;
        public final double[] totals;
        public final int[] counts;
        public final int length;

        public CategorySummary(String[] categories, double[] totals, int[] counts, int length) {
            this.categories = categories;
            this.totals = totals;
            this.counts = counts;
            this.length = length;
        }
    }

    public CategorySummary computeExpenseCategorySummary(String userId) {
        String[] categories = new String[MAX_CATEGORIES];
        double[] totals = new double[MAX_CATEGORIES];
        int[] counts = new int[MAX_CATEGORIES];
        int uniqueCount = 0;

        for (int i = 0; i < transactionCount; i++) {
            Transaction t = transactions[i];
            if (userId != null && !t.getUserId().equals(userId)) {
                continue;
            }
            if (!(t instanceof ExpenseTransaction)) {
                continue;
            }
            int found = -1;
            for (int c = 0; c < uniqueCount; c++) {
                if (categories[c].equalsIgnoreCase(t.getCategory())) {
                    found = c;
                    break;
                }
            }
            if (found != -1) {
                totals[found] += t.getAmount();
                counts[found]++;
            } else if (uniqueCount < MAX_CATEGORIES) {
                categories[uniqueCount] = t.getCategory();
                totals[uniqueCount] = t.getAmount();
                counts[uniqueCount] = 1;
                uniqueCount++;
            }
        }

        // Simple selection sort descending by total spend (plain arrays!)
        for (int i = 0; i < uniqueCount - 1; i++) {
            int maxIdx = i;
            for (int j = i + 1; j < uniqueCount; j++) {
                if (totals[j] > totals[maxIdx]) {
                    maxIdx = j;
                }
            }
            if (maxIdx != i) {
                String tmpCat = categories[i];
                categories[i] = categories[maxIdx];
                categories[maxIdx] = tmpCat;

                double tmpTot = totals[i];
                totals[i] = totals[maxIdx];
                totals[maxIdx] = tmpTot;

                int tmpCnt = counts[i];
                counts[i] = counts[maxIdx];
                counts[maxIdx] = tmpCnt;
            }
        }

        return new CategorySummary(categories, totals, counts, uniqueCount);
    }

    private void validateBasicTransaction(Transaction t)
            throws InvalidAmountException, InvalidDataFormatException {
        if (t == null) {
            throw new InvalidDataFormatException("Transaction object cannot be null.");
        }
        if (Double.isNaN(t.getAmount()) || Double.isInfinite(t.getAmount())
                || t.getAmount() <= 0.0 || t.getAmount() > 100000.0) {
            throw new InvalidAmountException(
                    "Amount must be greater than RM 0.00 and at most RM 100,000.00 (received RM "
                            + Transaction.formatMoney(t.getAmount()) + ").",
                    t.getAmount());
        }
        if (t.getCategory() == null || t.getCategory().trim().isEmpty()) {
            throw new InvalidDataFormatException("Category cannot be blank.");
        }
        if (t.getDescription() == null || t.getDescription().trim().isEmpty()) {
            throw new InvalidDataFormatException("Description cannot be blank.");
        }
        if (t.getDate() == null || t.getDate().trim().isEmpty()) {
            throw new InvalidDataFormatException("Date is required (format YYYY-MM-DD).");
        }
        try {
            LocalDate.parse(t.getDate().trim());
        } catch (DateTimeParseException ex) {
            throw new InvalidDataFormatException(
                    "Invalid date '" + t.getDate() + "'. Expected YYYY-MM-DD (e.g., 2026-12-03).");
        }
    }

    private int findTransactionIndexById(String id) {
        if (id == null) {
            return -1;
        }
        for (int i = 0; i < transactionCount; i++) {
            if (transactions[i].getId().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private void syncNextIdCounter(String id) {
        if (id != null && id.startsWith("T") && id.length() > 1) {
            try {
                int parsed = Integer.parseInt(id.substring(1));
                if (parsed >= nextTransactionNumber) {
                    nextTransactionNumber = parsed + 1;
                }
            } catch (NumberFormatException ignored) {
                // Non-numeric suffix, leave counter unchanged
            }
        }
    }
}
