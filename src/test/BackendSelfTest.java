package test;

import exception.BudgetExceededException;
import exception.InvalidAmountException;
import exception.InvalidDataFormatException;
import exception.StorageFullException;
import exception.SubscriptionNotFoundException;
import exception.TransactionNotFoundException;
import java.io.File;
import model.AdminUser;
import model.ExpenseTransaction;
import model.IncomeTransaction;
import model.Invoice;
import model.RecurringExpense;
import model.StudentUser;
import model.Subscription;
import model.Transaction;
import service.AIFinancialAdvisor;
import service.BudgetManager;
import service.FileStorage;
import service.SubscriptionManager;

/**
 * Pure-Java automated verification suite for UM PocketWise.
 * Tests plain arrays, polymorphism, all 5 custom exceptions, File I/O reload, and AI Advisor.
 */
public class BackendSelfTest {
    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        System.out.println("=== Running UM PocketWise Backend Self-Tests ===");

        testPolymorphismAndPlainArrays();
        testStudentProfileRegistration();
        testAllFiveCustomExceptions();
        testFilePersistenceAndRestartReload();
        testAiFinancialAdvisor();
        testIntegratedSubscriptionModule();

        System.out.println("=== ALL " + passed + " ASSERTIONS PASSED ===");
    }

    private static void testIntegratedSubscriptionModule() throws Exception {
        String tmpDir = "data_subtest_tmp";
        cleanupDir(new File(tmpDir));

        SubscriptionManager sm = new SubscriptionManager(tmpDir);
        sm.initializeAndLoad();
        assertTrue(sm.getSubscriptionCount() >= 4, "Seeded subscriptions loaded into plain array");

        Subscription created = sm.addSubscription("Netflix Student", "Standard", 45.00, 100);
        sm.addUsage(created.getId(), 125); // 25 over limit -> 45 + 25 = RM 70.00
        assertClose(70.00, created.calculateBill(), "Subscription overage bill = price + extraUsage*RM1");

        Invoice inv = sm.generateInvoice(created.getId());
        assertClose(70.00, inv.getAmount(), "Generated invoice matches calculateBill()");
        assertEqual(1, sm.getInvoiceCount(), "Plain Invoice[] counter incremented");

        // Restart reload test
        SubscriptionManager smReload = new SubscriptionManager(tmpDir);
        smReload.initializeAndLoad();
        assertEqual(sm.getSubscriptionCount(), smReload.getSubscriptionCount(), "Subscriptions reloaded after restart");
        assertEqual(1, smReload.getInvoiceCount(), "Invoices reloaded after restart");

        // Delete & SubscriptionNotFoundException test
        smReload.deleteSubscription(created.getId());
        boolean caughtMissing = false;
        try {
            smReload.deleteSubscription(9999);
        } catch (SubscriptionNotFoundException ex) {
            caughtMissing = true;
        }
        assertTrue(caughtMissing, "SubscriptionNotFoundException thrown for missing ID");

        cleanupDir(new File(tmpDir));
    }

    private static void testStudentProfileRegistration() throws Exception {
        BudgetManager mgr = new BudgetManager();
        mgr.addUser(new StudentUser("U001", "Existing Student", 1000.00, true));
        StudentUser created = mgr.registerStudent("Jie Jia (CSN Year 1)", 800.00, true);
        assertEqual("U002", created.getUserId(), "Auto-generated student ID U002");
        assertEqual(2, mgr.getUserCount(), "Plain User[] array counter incremented");
        assertClose(0.0, mgr.calculateBalance("U002"), "New profile starts at RM 0.00 balance");

        boolean caughtBlank = false;
        try {
            mgr.registerStudent("   ", 500.00, false);
        } catch (InvalidDataFormatException ex) {
            caughtBlank = true;
        }
        assertTrue(caughtBlank, "InvalidDataFormatException thrown for blank student name");
    }

    private static void testPolymorphismAndPlainArrays() throws Exception {
        BudgetManager mgr = new BudgetManager();
        StudentUser s = new StudentUser("U100", "Test Student", 1000.00, true);
        AdminUser a = new AdminUser("A100", "Test Admin", "FSKTM");
        mgr.addUser(s);
        mgr.addUser(a);
        assertEqual("STUDENT", s.getRole(), "StudentUser role");
        assertEqual("ADMIN", a.getRole(), "AdminUser role");

        Transaction t1 = new IncomeTransaction("T001", "U100", "2026-12-01", 1000.00, "Allowance", "PTPTN", "Bank");
        Transaction t2 = new ExpenseTransaction("T002", "U100", "2026-12-02", 20.00, "Food", "Lunch", "QRPay", true);
        Transaction t3 = new RecurringExpense("T003", "U100", "2026-12-03", 50.00, "Utilities", "Data Plan", "Auto-Debit", true, "MONTHLY");

        mgr.addTransaction(t1);
        mgr.addTransaction(t2);
        mgr.addTransaction(t3);

        assertEqual(3, mgr.getTransactionCount(), "Plain array counter after 3 adds");
        assertClose(930.00, mgr.calculateBalance("U100"), "Polymorphic balance = 1000 - 20 - 50");
        assertClose(600.00, mgr.calculateRecurringAnnualTotal("U100"), "Recurring annual cost = 50 * 12");

        // Delete middle element & confirm shift
        mgr.deleteTransaction("T002");
        assertEqual(2, mgr.getTransactionCount(), "Plain array counter after delete");
        assertClose(950.00, mgr.calculateBalance("U100"), "Balance after deleting RM 20 expense");
    }

    private static void testAllFiveCustomExceptions() throws Exception {
        BudgetManager mgr = new BudgetManager();
        mgr.addUser(new StudentUser("U100", "Test Student", 100.00, true));

        // 1. InvalidAmountException
        boolean caughtInvalidAmount = false;
        try {
            mgr.addTransaction(new ExpenseTransaction("T001", "U100", "2026-12-01", -15.0, "Food", "Negative", "Cash", true));
        } catch (InvalidAmountException ex) {
            caughtInvalidAmount = true;
        }
        assertTrue(caughtInvalidAmount, "InvalidAmountException thrown for negative amount");

        // 2. BudgetExceededException
        boolean caughtBudget = false;
        try {
            mgr.addTransaction(new ExpenseTransaction("T002", "U100", "2026-12-01", 150.0, "Shopping", "Too pricey", "Card", false));
        } catch (BudgetExceededException ex) {
            caughtBudget = true;
        }
        assertTrue(caughtBudget, "BudgetExceededException thrown when Strict Mode exceeded");

        // 3. TransactionNotFoundException
        boolean caughtNotFound = false;
        try {
            mgr.deleteTransaction("T999");
        } catch (TransactionNotFoundException ex) {
            caughtNotFound = true;
        }
        assertTrue(caughtNotFound, "TransactionNotFoundException thrown for missing ID");

        // 4. InvalidDataFormatException
        boolean caughtBadDate = false;
        try {
            mgr.addTransaction(new ExpenseTransaction("T003", "U100", "03/12/2026", 10.0, "Food", "Bad date", "Cash", true));
        } catch (InvalidDataFormatException ex) {
            caughtBadDate = true;
        }
        assertTrue(caughtBadDate, "InvalidDataFormatException thrown for invalid date format");

        // 5. StorageFullException
        BudgetManager fullMgr = new BudgetManager();
        fullMgr.addUser(new StudentUser("U200", "Bulk Tester", 99999.00, false));
        for (int i = 0; i < BudgetManager.MAX_TRANSACTIONS; i++) {
            fullMgr.addTransaction(new IncomeTransaction(
                    "T" + (i + 1), "U200", "2026-12-01", 1.00, "Allowance", "Item " + i, "Cash"));
        }
        boolean caughtFull = false;
        try {
            fullMgr.addTransaction(new IncomeTransaction(
                    "T9999", "U200", "2026-12-01", 1.00, "Allowance", "Overflow", "Cash"));
        } catch (StorageFullException ex) {
            caughtFull = true;
        }
        assertTrue(caughtFull, "StorageFullException thrown at capacity " + BudgetManager.MAX_TRANSACTIONS);
    }

    private static void testFilePersistenceAndRestartReload() throws Exception {
        String tmpDir = "data_selftest_tmp";
        cleanupDir(new File(tmpDir));

        FileStorage storage = new FileStorage(tmpDir);
        BudgetManager mgr1 = new BudgetManager();
        storage.initializeAndLoad(mgr1);
        int initialCount = mgr1.getTransactionCount();
        assertTrue(initialCount >= 8, "Initial seeded transactions loaded");

        // Add new transaction and persist
        String newId = mgr1.generateNextTransactionId();
        mgr1.addTransaction(new ExpenseTransaction(
                newId, "U001", "2026-12-03", 18.50, "Study", "Restart Persistence Test", "QRPay", true));
        storage.saveAll(mgr1);

        // Simulate restart with a brand new BudgetManager instance
        BudgetManager mgr2 = new BudgetManager();
        storage.initializeAndLoad(mgr2);
        assertEqual(initialCount + 1, mgr2.getTransactionCount(), "Reloaded transaction count matches after restart");
        assertClose(mgr1.calculateBalance("U001"), mgr2.calculateBalance("U001"), "Reloaded balance matches after restart");

        String report = storage.exportAdminCampusReport(mgr2);
        assertTrue(report.contains("UM POCKETWISE"), "Admin report exported to .txt");

        cleanupDir(new File(tmpDir));
    }

    private static void testAiFinancialAdvisor() throws Exception {
        BudgetManager mgr = new BudgetManager();
        StudentUser s = new StudentUser("U001", "Aina", 1000.00, true);
        mgr.addUser(s);
        mgr.addTransaction(new IncomeTransaction("T001", "U001", "2026-12-01", 1200.00, "Allowance", "PTPTN", "Bank"));
        mgr.addTransaction(new ExpenseTransaction("T002", "U001", "2026-12-01", 10.00, "Food", "Cafe 1", "QRPay", true));
        mgr.addTransaction(new ExpenseTransaction("T003", "U001", "2026-12-02", 12.00, "Food", "Cafe 2", "QRPay", true));
        mgr.addTransaction(new ExpenseTransaction("T004", "U001", "2026-12-03", 150.00, "Food", "Big Dinner", "QRPay", false));

        AIFinancialAdvisor advisor = new AIFinancialAdvisor();
        AIFinancialAdvisor.AdviceResult res = advisor.analyze(mgr, s);
        assertTrue(res.flagCount >= 1, "AI flagged unusual RM 150 food expense");
        assertTrue(res.tipCount >= 1, "AI produced savings tips");
        assertTrue(res.healthScore >= 20 && res.healthScore <= 100, "Health score within 20-100");
    }

    private static void cleanupDir(File dir) {
        if (!dir.exists()) return;
        File[] files = dir.listFiles();
        if (files != null) {
            for (int i = 0; i < files.length; i++) {
                files[i].delete();
            }
        }
        dir.delete();
    }

    private static void assertTrue(boolean cond, String label) {
        if (!cond) throw new AssertionError("FAILED: " + label);
        passed++;
        System.out.println("  [PASS] " + label);
    }

    private static void assertEqual(Object expected, Object actual, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAILED: " + label + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
        System.out.println("  [PASS] " + label);
    }

    private static void assertClose(double expected, double actual, String label) {
        if (Math.abs(expected - actual) > 0.001) {
            throw new AssertionError("FAILED: " + label + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
        System.out.println("  [PASS] " + label);
    }
}
