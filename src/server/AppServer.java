package server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import exception.AIServiceException;
import exception.BudgetExceededException;
import exception.InvalidAmountException;
import exception.InvalidDataFormatException;
import exception.StorageFullException;
import exception.SubscriptionNotFoundException;
import exception.TransactionNotFoundException;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import model.ExpenseTransaction;
import model.IncomeTransaction;
import model.Invoice;
import model.RecurringExpense;
import model.StudentUser;
import model.Subscription;
import model.Transaction;
import model.User;
import service.AIFinancialAdvisor;
import service.AIHelper;
import service.BudgetManager;
import service.FileStorage;
import service.SubscriptionManager;

/**
 * Main entry point for UM PocketWise (Integrated Budget + Recurring Billing & Subscriptions).
 * Uses JDK's built-in HttpServer (zero external libraries, zero java.util Collections)
 * to serve the HTML/CSS/JS frontend and route all business logic to the Java backend.
 */
public class AppServer {
    private static final int DEFAULT_PORT = 8080;

    private final BudgetManager manager;
    private final FileStorage storage;
    private final AIFinancialAdvisor advisor;
    private final SubscriptionManager subscriptionManager;
    private final AIHelper billingAi;
    private final File webDir;

    public AppServer(String dataDir, String webDirPath) throws Exception {
        this.manager = new BudgetManager();
        this.storage = new FileStorage(dataDir);
        this.advisor = new AIFinancialAdvisor();
        this.subscriptionManager = new SubscriptionManager(dataDir);
        String envKey = System.getenv("ILMU_API_KEY");
        String ilmuKey = (envKey != null && !envKey.trim().isEmpty())
                ? envKey.trim()
                : "sk-78f5db3b0f24bc92d088d0ef3a9d1bde9c0baa038207c7de";
        this.billingAi = new AIHelper(ilmuKey);
        this.webDir = new File(webDirPath);
        this.storage.initializeAndLoad(this.manager);
        this.subscriptionManager.initializeAndLoad();
    }

    public static void main(String[] args) throws Exception {
        int port = DEFAULT_PORT;
        String envPort = System.getenv("PORT");
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException ignored) {
                port = DEFAULT_PORT;
            }
        } else if (envPort != null && !envPort.trim().isEmpty()) {
            try {
                port = Integer.parseInt(envPort.trim());
            } catch (NumberFormatException ignored) {
                port = DEFAULT_PORT;
            }
        }

        AppServer app = new AppServer("data", "web");
        app.start(port);
    }

    public void start(int port) throws IOException {
        String bindHost = (System.getenv("PORT") != null && !System.getenv("PORT").trim().isEmpty())
                ? "0.0.0.0" : "127.0.0.1";
        HttpServer server = HttpServer.create(new InetSocketAddress(bindHost, port), 0);

        server.createContext("/api/state", this::handleGetState);
        server.createContext("/api/users", this::handleUsers);
        server.createContext("/api/transactions", this::handleTransactions);
        server.createContext("/api/budget", this::handleUpdateBudget);
        server.createContext("/api/ai-advice", this::handleAiAdvice);
        server.createContext("/api/admin/summary", this::handleAdminSummary);
        server.createContext("/api/files/preview", this::handleFilesPreview);
        // Integrated Teammate Routes (Recurring Billing & Subscription Usage)
        server.createContext("/api/subscriptions", this::handleSubscriptions);
        server.createContext("/api/usage", this::handleSubscriptionUsage);
        server.createContext("/api/bill", this::handleGenerateBill);
        server.createContext("/api/invoices", this::handleInvoices);
        server.createContext("/api/ai", this::handleBillingAiChat);
        server.createContext("/", this::handleStaticFiles);

        server.setExecutor(null);
        server.start();
        System.out.println("===================================================");
        System.out.println(" UM PocketWise + Subscriptions (FOP Track 8) on:");
        System.out.println(" http://localhost:" + port);
        System.out.println(" Loaded " + manager.getUserCount() + " users, "
                + manager.getTransactionCount() + " transactions, "
                + subscriptionManager.getSubscriptionCount() + " subscriptions, "
                + subscriptionManager.getInvoiceCount() + " invoices");
        System.out.println("===================================================");
    }

    private void handleGetState(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, errorJson("MethodNotAllowed", "Only GET is supported."));
            return;
        }

        String userId = getQueryParam(exchange.getRequestURI().getRawQuery(), "userId");
        if (userId == null || userId.isEmpty()) {
            userId = "U001";
        }

        User activeUser = manager.findUserById(userId);
        if (activeUser == null) {
            User[] allUsers = manager.getAllUsersCopy();
            if (allUsers.length > 0) {
                activeUser = allUsers[0];
                userId = activeUser.getUserId();
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("{");

        // All users array
        User[] users = manager.getAllUsersCopy();
        sb.append("\"users\":[");
        for (int i = 0; i < users.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(users[i].toJson());
        }
        sb.append("],");

        // Active user
        sb.append("\"activeUser\":").append(activeUser != null ? activeUser.toJson() : "null").append(",");

        // KPI Summary
        double income = manager.calculateTotalIncome(userId);
        double expense = manager.calculateTotalExpense(userId);
        double balance = manager.calculateBalance(userId);
        double recurringAnnual = manager.calculateRecurringAnnualTotal(userId);
        double monthlyBudget = (activeUser instanceof StudentUser)
                ? ((StudentUser) activeUser).getMonthlyBudget() : 0.0;
        boolean strictMode = (activeUser instanceof StudentUser)
                && ((StudentUser) activeUser).isStrictBudgetMode();

        sb.append("\"summary\":{");
        sb.append("\"totalIncome\":").append(Transaction.formatMoney(income)).append(",");
        sb.append("\"totalExpense\":").append(Transaction.formatMoney(expense)).append(",");
        sb.append("\"balance\":").append(Transaction.formatMoney(balance)).append(",");
        sb.append("\"monthlyBudget\":").append(Transaction.formatMoney(monthlyBudget)).append(",");
        sb.append("\"strictBudgetMode\":").append(strictMode).append(",");
        sb.append("\"recurringAnnual\":").append(Transaction.formatMoney(recurringAnnual)).append(",");
        sb.append("\"totalStoredTransactions\":").append(manager.getTransactionCount()).append(",");
        sb.append("\"maxCapacity\":").append(BudgetManager.MAX_TRANSACTIONS);
        sb.append("},");

        // Category breakdown (parallel plain arrays)
        BudgetManager.CategorySummary cat = manager.computeExpenseCategorySummary(userId);
        sb.append("\"categories\":[");
        for (int i = 0; i < cat.length; i++) {
            if (i > 0) sb.append(",");
            sb.append("{\"category\":\"").append(Transaction.escapeJson(cat.categories[i]))
              .append("\",\"total\":").append(Transaction.formatMoney(cat.totals[i]))
              .append(",\"count\":").append(cat.counts[i]).append("}");
        }
        sb.append("],");

        // User's transactions (newest first for display)
        Transaction[] userTx = manager.getTransactionsByUser(userId);
        sb.append("\"transactions\":[");
        for (int i = userTx.length - 1; i >= 0; i--) {
            if (i < userTx.length - 1) sb.append(",");
            sb.append(userTx[i].toJson());
        }
        sb.append("]}");

        sendJson(exchange, 200, sb.toString());
    }

    private void handleUsers(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, errorJson("MethodNotAllowed", "Only POST is supported."));
            return;
        }
        String body = readRequestBody(exchange);
        FormParams params = parseFormBody(body);

        try {
            String name = params.getOrDefault("name", "");
            String budgetRaw = params.getOrDefault("monthlyBudget", "");
            boolean strict = "true".equalsIgnoreCase(params.getOrDefault("strictBudgetMode", "true"));

            double budget;
            try {
                budget = Double.parseDouble(budgetRaw.trim());
            } catch (NumberFormatException ex) {
                throw new InvalidAmountException(
                        "Monthly budget '" + budgetRaw + "' is not a valid number.", 0.0);
            }

            StudentUser created = manager.registerStudent(name, budget, strict);
            storage.saveUsers(manager);
            sendJson(exchange, 201,
                    "{\"ok\":true,\"message\":\"Created student profile " + Transaction.escapeJson(created.getName())
                            + " (" + created.getUserId() + ") and saved to data/users.txt\",\"user\":"
                            + created.toJson() + "}");
        } catch (InvalidAmountException ex) {
            sendJson(exchange, 400, errorJson("InvalidAmountException", ex.getMessage()));
        } catch (InvalidDataFormatException ex) {
            sendJson(exchange, 400, errorJson("InvalidDataFormatException", ex.getMessage()));
        } catch (StorageFullException ex) {
            sendJson(exchange, 400, errorJson("StorageFullException", ex.getMessage()));
        }
    }

    private void handleTransactions(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();

        if ("POST".equals(method)) {
            String body = readRequestBody(exchange);
            FormParams params = parseFormBody(body);

            try {
                String userId = params.getOrDefault("userId", "U001");
                String type = params.getOrDefault("type", "EXPENSE").toUpperCase();
                String date = params.getOrDefault("date", "");
                String amountRaw = params.getOrDefault("amount", "");
                String category = params.getOrDefault("category", "");
                String description = params.getOrDefault("description", "");

                double amount;
                try {
                    amount = Double.parseDouble(amountRaw.trim());
                } catch (NumberFormatException ex) {
                    throw new InvalidAmountException(
                            "Amount '" + amountRaw + "' is not a valid number.", 0.0);
                }

                String newId = manager.generateNextTransactionId();
                Transaction created;
                if ("INCOME".equals(type)) {
                    String source = params.getOrDefault("source", "Bank Transfer");
                    created = new IncomeTransaction(newId, userId, date, amount, category, description, source);
                } else if ("RECURRING".equals(type)) {
                    String paymentMethod = params.getOrDefault("paymentMethod", "Auto-Debit");
                    boolean essential = "true".equalsIgnoreCase(params.getOrDefault("essential", "true"));
                    String billingCycle = params.getOrDefault("billingCycle", "MONTHLY");
                    created = new RecurringExpense(newId, userId, date, amount, category, description,
                            paymentMethod, essential, billingCycle);
                } else {
                    String paymentMethod = params.getOrDefault("paymentMethod", "QRPay");
                    boolean essential = "true".equalsIgnoreCase(params.getOrDefault("essential", "true"));
                    created = new ExpenseTransaction(newId, userId, date, amount, category, description,
                            paymentMethod, essential);
                }

                manager.addTransaction(created);
                storage.saveTransactions(manager);

                sendJson(exchange, 201,
                        "{\"ok\":true,\"message\":\"Saved transaction " + created.getId()
                                + " to data/transactions.txt\",\"transaction\":" + created.toJson() + "}");
            } catch (InvalidAmountException ex) {
                sendJson(exchange, 400, errorJson("InvalidAmountException", ex.getMessage()));
            } catch (BudgetExceededException ex) {
                sendJson(exchange, 400, errorJson("BudgetExceededException", ex.getMessage()));
            } catch (InvalidDataFormatException ex) {
                sendJson(exchange, 400, errorJson("InvalidDataFormatException", ex.getMessage()));
            } catch (StorageFullException ex) {
                sendJson(exchange, 400, errorJson("StorageFullException", ex.getMessage()));
            }
            return;
        }

        if ("DELETE".equals(method)) {
            String id = getQueryParam(exchange.getRequestURI().getRawQuery(), "id");
            try {
                Transaction removed = manager.deleteTransaction(id);
                storage.saveTransactions(manager);
                sendJson(exchange, 200,
                        "{\"ok\":true,\"message\":\"Deleted " + removed.getId()
                                + " and shifted plain array + updated data/transactions.txt\"}");
            } catch (TransactionNotFoundException ex) {
                sendJson(exchange, 404, errorJson("TransactionNotFoundException", ex.getMessage()));
            }
            return;
        }

        sendJson(exchange, 405, errorJson("MethodNotAllowed", "Use POST or DELETE."));
    }

    private void handleUpdateBudget(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, errorJson("MethodNotAllowed", "Only POST is supported."));
            return;
        }
        String body = readRequestBody(exchange);
        FormParams params = parseFormBody(body);

        try {
            String userId = params.getOrDefault("userId", "U001");
            String budgetRaw = params.getOrDefault("monthlyBudget", "");
            boolean strict = "true".equalsIgnoreCase(params.getOrDefault("strictBudgetMode", "false"));

            double budget;
            try {
                budget = Double.parseDouble(budgetRaw.trim());
            } catch (NumberFormatException ex) {
                throw new InvalidAmountException(
                        "Monthly budget '" + budgetRaw + "' is not a valid number.", 0.0);
            }

            manager.updateStudentBudget(userId, budget, strict);
            storage.saveUsers(manager);
            sendJson(exchange, 200,
                    "{\"ok\":true,\"message\":\"Updated budget to RM "
                            + Transaction.formatMoney(budget) + " (Strict Mode: "
                            + (strict ? "ON" : "OFF") + ") and saved to data/users.txt\"}");
        } catch (InvalidAmountException ex) {
            sendJson(exchange, 400, errorJson("InvalidAmountException", ex.getMessage()));
        } catch (InvalidDataFormatException ex) {
            sendJson(exchange, 400, errorJson("InvalidDataFormatException", ex.getMessage()));
        }
    }

    private void handleAiAdvice(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, errorJson("MethodNotAllowed", "Only GET is supported."));
            return;
        }
        String userId = getQueryParam(exchange.getRequestURI().getRawQuery(), "userId");
        if (userId == null || userId.isEmpty()) {
            userId = "U001";
        }
        User user = manager.findUserById(userId);
        if (!(user instanceof StudentUser)) {
            sendJson(exchange, 400,
                    errorJson("InvalidDataFormatException", "Select a Student user to run AI Financial Advisor."));
            return;
        }
        AIFinancialAdvisor.AdviceResult result = advisor.analyze(manager, (StudentUser) user);
        sendJson(exchange, 200, result.toJson());
    }

    private void handleAdminSummary(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, errorJson("MethodNotAllowed", "Only GET is supported."));
            return;
        }

        String reportText = storage.exportAdminCampusReport(manager);
        User[] users = manager.getAllUsersCopy();
        double campusIncome = 0.0;
        double campusExpense = 0.0;

        StringBuilder studentsJson = new StringBuilder();
        studentsJson.append("[");
        int sCount = 0;
        for (int i = 0; i < users.length; i++) {
            if (users[i] instanceof StudentUser) {
                StudentUser s = (StudentUser) users[i];
                double inc = manager.calculateTotalIncome(s.getUserId());
                double exp = manager.calculateTotalExpense(s.getUserId());
                double bal = manager.calculateBalance(s.getUserId());
                campusIncome += inc;
                campusExpense += exp;

                if (sCount > 0) studentsJson.append(",");
                studentsJson.append("{");
                studentsJson.append("\"userId\":\"").append(Transaction.escapeJson(s.getUserId())).append("\",");
                studentsJson.append("\"name\":\"").append(Transaction.escapeJson(s.getName())).append("\",");
                studentsJson.append("\"monthlyBudget\":").append(Transaction.formatMoney(s.getMonthlyBudget())).append(",");
                studentsJson.append("\"strictBudgetMode\":").append(s.isStrictBudgetMode()).append(",");
                studentsJson.append("\"totalIncome\":").append(Transaction.formatMoney(inc)).append(",");
                studentsJson.append("\"totalExpense\":").append(Transaction.formatMoney(exp)).append(",");
                studentsJson.append("\"balance\":").append(Transaction.formatMoney(bal));
                studentsJson.append("}");
                sCount++;
            }
        }
        studentsJson.append("]");

        BudgetManager.CategorySummary cat = manager.computeExpenseCategorySummary(null);
        StringBuilder catJson = new StringBuilder();
        catJson.append("[");
        for (int i = 0; i < cat.length; i++) {
            if (i > 0) catJson.append(",");
            catJson.append("{\"category\":\"").append(Transaction.escapeJson(cat.categories[i]))
                   .append("\",\"total\":").append(Transaction.formatMoney(cat.totals[i]))
                   .append(",\"count\":").append(cat.counts[i]).append("}");
        }
        catJson.append("]");

        StringBuilder resp = new StringBuilder();
        resp.append("{");
        resp.append("\"studentCount\":").append(sCount).append(",");
        resp.append("\"totalTransactions\":").append(manager.getTransactionCount()).append(",");
        resp.append("\"campusIncome\":").append(Transaction.formatMoney(campusIncome)).append(",");
        resp.append("\"campusExpense\":").append(Transaction.formatMoney(campusExpense)).append(",");
        resp.append("\"students\":").append(studentsJson).append(",");
        resp.append("\"categories\":").append(catJson).append(",");
        resp.append("\"reportFile\":\"data/campus_report.txt\",");
        resp.append("\"reportContent\":\"").append(Transaction.escapeJson(reportText)).append("\"");
        resp.append("}");

        sendJson(exchange, 200, resp.toString());
    }

    private void handleFilesPreview(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, errorJson("MethodNotAllowed", "Only GET is supported."));
            return;
        }
        String usersTxt = readFileSafe(storage.getUsersFile());
        String txTxt = readFileSafe(storage.getTransactionsFile());
        String subsTxt = readFileSafe(subscriptionManager.getSubscriptionsFile());
        String invTxt = readFileSafe(subscriptionManager.getInvoicesFile());
        String json = "{"
                + "\"usersTxt\":\"" + Transaction.escapeJson(usersTxt) + "\","
                + "\"transactionsTxt\":\"" + Transaction.escapeJson(txTxt) + "\","
                + "\"subscriptionsTxt\":\"" + Transaction.escapeJson(subsTxt) + "\","
                + "\"invoicesTxt\":\"" + Transaction.escapeJson(invTxt) + "\""
                + "}";
        sendJson(exchange, 200, json);
    }

    private void handleSubscriptions(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();

        if ("GET".equals(method)) {
            String userId = getQueryParam(exchange.getRequestURI().getRawQuery(), "userId");
            Subscription[] list = (userId != null && !userId.trim().isEmpty())
                    ? subscriptionManager.getSubscriptionsByUser(userId.trim())
                    : subscriptionManager.getAllSubscriptionsCopy();
            StringBuilder sb = new StringBuilder();
            sb.append("[");
            for (int i = 0; i < list.length; i++) {
                if (i > 0) sb.append(",");
                sb.append(list[i].toJson());
            }
            sb.append("]");
            sendJson(exchange, 200, sb.toString());
            return;
        }

        if ("POST".equals(method)) {
            String body = readRequestBody(exchange);
            FormParams params = parseFormBody(body);
            try {
                String userId = params.getOrDefault("userId", "U001");
                String name = params.getOrDefault("name", "");
                String plan = params.getOrDefault("plan", "Basic");
                double price;
                int usageLimit;
                try {
                    price = Double.parseDouble(params.getOrDefault("price", "").trim());
                    usageLimit = Integer.parseInt(params.getOrDefault("usageLimit", "").trim());
                } catch (NumberFormatException ex) {
                    throw new InvalidAmountException("Invalid price or usage limit.", 0.0);
                }

                Subscription created = subscriptionManager.addSubscription(userId, name, plan, price, usageLimit);
                sendJson(exchange, 201,
                        "{\"ok\":true,\"message\":\"Added subscription #" + created.getId()
                                + " (" + Transaction.escapeJson(created.getCustomerName())
                                + ") to data/subscriptions.txt\",\"id\":" + created.getId()
                                + ",\"subscription\":" + created.toJson() + "}");
            } catch (InvalidAmountException ex) {
                sendJson(exchange, 400, errorJson("InvalidAmountException", ex.getMessage()));
            } catch (InvalidDataFormatException ex) {
                sendJson(exchange, 400, errorJson("InvalidDataFormatException", ex.getMessage()));
            } catch (StorageFullException ex) {
                sendJson(exchange, 400, errorJson("StorageFullException", ex.getMessage()));
            }
            return;
        }

        if ("DELETE".equals(method)) {
            String rawId = getQueryParam(exchange.getRequestURI().getRawQuery(), "id");
            try {
                int id;
                try {
                    id = Integer.parseInt(rawId == null ? "" : rawId.trim());
                } catch (NumberFormatException ex) {
                    throw new InvalidDataFormatException("Invalid subscription ID: " + rawId);
                }
                Subscription removed = subscriptionManager.deleteSubscription(id);
                sendJson(exchange, 200,
                        "{\"ok\":true,\"message\":\"Deleted subscription #" + removed.getId()
                                + " (" + Transaction.escapeJson(removed.getCustomerName()) + ")\"}");
            } catch (SubscriptionNotFoundException ex) {
                sendJson(exchange, 404, errorJson("SubscriptionNotFoundException", ex.getMessage()));
            } catch (InvalidDataFormatException ex) {
                sendJson(exchange, 400, errorJson("InvalidDataFormatException", ex.getMessage()));
            }
            return;
        }

        sendJson(exchange, 405, errorJson("MethodNotAllowed", "Use GET, POST, or DELETE."));
    }

    private void handleSubscriptionUsage(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, errorJson("MethodNotAllowed", "Only POST is supported."));
            return;
        }
        String body = readRequestBody(exchange);
        FormParams params = parseFormBody(body);
        try {
            int id;
            int amount;
            try {
                id = Integer.parseInt(params.getOrDefault("id", "").trim());
                amount = Integer.parseInt(params.getOrDefault("amount", "").trim());
            } catch (NumberFormatException ex) {
                throw new InvalidAmountException("Invalid subscription ID or usage amount.", 0.0);
            }
            Subscription updated = subscriptionManager.addUsage(id, amount);
            sendJson(exchange, 200,
                    "{\"ok\":true,\"message\":\"Added +" + amount + " usage to "
                            + Transaction.escapeJson(updated.getCustomerName())
                            + " (now " + updated.getUsage() + "/" + updated.getUsageLimit()
                            + ", bill RM " + Transaction.formatMoney(updated.calculateBill()) + ")\","
                            + "\"subscription\":" + updated.toJson() + "}");
        } catch (InvalidAmountException ex) {
            sendJson(exchange, 400, errorJson("InvalidAmountException", ex.getMessage()));
        } catch (SubscriptionNotFoundException ex) {
            sendJson(exchange, 404, errorJson("SubscriptionNotFoundException", ex.getMessage()));
        }
    }

    private void handleGenerateBill(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, errorJson("MethodNotAllowed", "Only POST is supported."));
            return;
        }
        String body = readRequestBody(exchange);
        FormParams params = parseFormBody(body);
        try {
            int id;
            try {
                id = Integer.parseInt(params.getOrDefault("id", "").trim());
            } catch (NumberFormatException ex) {
                throw new InvalidDataFormatException("Please enter a valid numeric Subscription ID.");
            }
            Invoice inv = subscriptionManager.generateInvoice(id);

            // Optional cross-module integration: sync invoice into active student's Budget Tracker!
            boolean syncToBudget = "true".equalsIgnoreCase(params.getOrDefault("syncToBudget", "false"));
            String userId = params.getOrDefault("userId", "U001");
            String syncNote = "";
            if (syncToBudget && manager.findUserById(userId) instanceof StudentUser) {
                try {
                    String txId = manager.generateNextTransactionId();
                    String today = LocalDate.now().toString();
                    RecurringExpense synced = new RecurringExpense(
                            txId, userId, today, inv.getAmount(), "Utilities",
                            "Subscription Invoice #" + inv.getInvoiceId() + " — " + inv.getCustomerName(),
                            "Auto-Debit", true, "MONTHLY");
                    manager.addTransaction(synced);
                    storage.saveTransactions(manager);
                    syncNote = " & synced to Budget Tracker (" + txId + ")";
                } catch (BudgetExceededException bex) {
                    syncNote = " (Note: not synced to Budget Tracker — " + bex.getMessage() + ")";
                } catch (Exception ignored) {
                    syncNote = " (Budget sync skipped)";
                }
            }

            sendJson(exchange, 200,
                    "{\"ok\":true,\"message\":\"Invoice #" + inv.getInvoiceId()
                            + " generated for " + Transaction.escapeJson(inv.getCustomerName())
                            + " (RM " + Transaction.formatMoney(inv.getAmount()) + ")"
                            + Transaction.escapeJson(syncNote) + "\","
                            + "\"invoiceId\":" + inv.getInvoiceId() + ","
                            + "\"amount\":" + Transaction.formatMoney(inv.getAmount()) + ","
                            + "\"invoice\":" + inv.toJson() + "}");
        } catch (InvalidDataFormatException ex) {
            sendJson(exchange, 400, errorJson("InvalidDataFormatException", ex.getMessage()));
        } catch (SubscriptionNotFoundException ex) {
            sendJson(exchange, 404, errorJson("SubscriptionNotFoundException", ex.getMessage()));
        } catch (StorageFullException ex) {
            sendJson(exchange, 400, errorJson("StorageFullException", ex.getMessage()));
        }
    }

    private void handleInvoices(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, errorJson("MethodNotAllowed", "Only GET is supported."));
            return;
        }
        String userId = getQueryParam(exchange.getRequestURI().getRawQuery(), "userId");
        Invoice[] list = (userId != null && !userId.trim().isEmpty())
                ? subscriptionManager.getInvoicesByUser(userId.trim())
                : subscriptionManager.getAllInvoicesCopy();
        StringBuilder sb = new StringBuilder();
        sb.append("[");
        for (int i = list.length - 1; i >= 0; i--) {
            if (i < list.length - 1) sb.append(",");
            sb.append(list[i].toJson());
        }
        sb.append("]");
        sendJson(exchange, 200, sb.toString());
    }

    private void handleBillingAiChat(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, errorJson("MethodNotAllowed", "Only POST is supported."));
            return;
        }
        String body = readRequestBody(exchange);
        FormParams params = parseFormBody(body);
        String prompt = params.getOrDefault("prompt", "").trim();
        String userId = params.getOrDefault("userId", "").trim();
        if (prompt.isEmpty()) {
            sendJson(exchange, 400, errorJson("InvalidDataFormatException", "Please enter a question for the AI assistant."));
            return;
        }

        String summary = userId.isEmpty()
                ? subscriptionManager.buildDataSummary()
                : subscriptionManager.buildDataSummary(userId);
        String fullPrompt = "Here is the current subscription data:\n"
                + summary
                + "\nUsing only this data, answer the question. Use the numbers exactly as given. "
                + "Do not recalculate or compare them yourself, because the highest, lowest, total and over-limit answers are already provided above. "
                + "Question: " + prompt;

        try {
            String answer = billingAi.ask(fullPrompt);
            sendJson(exchange, 200, "{\"ok\":true,\"mode\":\"ILMU AI (ilmu-v3.1)\",\"answer\":\""
                    + Transaction.escapeJson(answer) + "\"}");
        } catch (AIServiceException ex) {
            // Graceful fallback with exact precomputed summary so demos never break offline
            String fallback = "ILMU AI is offline right now, so here is your live Java billing summary:\n" + summary;
            sendJson(exchange, 200, "{\"ok\":true,\"mode\":\"Local Billing Fallback\",\"answer\":\""
                    + Transaction.escapeJson(fallback) + "\"}");
        }
    }

    private void handleStaticFiles(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (path == null || "/".equals(path)) {
            path = "/index.html";
        }
        // Prevent path traversal
        if (path.contains("..")) {
            sendText(exchange, 403, "text/plain", "Forbidden");
            return;
        }
        File target = new File(webDir, path.substring(1));
        if (!target.exists() || target.isDirectory()) {
            sendText(exchange, 404, "text/plain", "Not Found: " + path);
            return;
        }
        byte[] bytes = Files.readAllBytes(target.toPath());
        String contentType = guessContentType(path);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String readFileSafe(File f) throws IOException {
        if (!f.exists()) {
            return "(file not created yet)";
        }
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private String guessContentType(String path) {
        if (path.endsWith(".html")) return "text/html; charset=UTF-8";
        if (path.endsWith(".css")) return "text/css; charset=UTF-8";
        if (path.endsWith(".js")) return "application/javascript; charset=UTF-8";
        return "application/octet-stream";
    }

    private String readRequestBody(HttpExchange exchange) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(exchange.getRequestBody(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    private void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private void sendText(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String errorJson(String exceptionName, String message) {
        return "{\"error\":true,\"exception\":\"" + Transaction.escapeJson(exceptionName)
                + "\",\"message\":\"" + Transaction.escapeJson(message) + "\"}";
    }

    private String getQueryParam(String rawQuery, String key) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return null;
        }
        FormParams params = parseFormBody(rawQuery);
        return params.get(key);
    }

    /**
     * Plain-array replacement for Map<String, String> for URL-encoded form parameters.
     */
    private static class FormParams {
        private final String[] keys = new String[30];
        private final String[] values = new String[30];
        private int count = 0;

        void put(String k, String v) {
            if (count < keys.length) {
                keys[count] = k;
                values[count] = v;
                count++;
            }
        }

        String get(String key) {
            for (int i = 0; i < count; i++) {
                if (keys[i].equals(key)) {
                    return values[i];
                }
            }
            return null;
        }

        String getOrDefault(String key, String fallback) {
            String val = get(key);
            return val == null ? fallback : val;
        }
    }

    private FormParams parseFormBody(String raw) {
        FormParams params = new FormParams();
        if (raw == null || raw.isEmpty()) {
            return params;
        }
        String[] pairs = raw.split("&");
        for (int i = 0; i < pairs.length; i++) {
            String pair = pairs[i];
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                params.put(k, v);
            }
        }
        return params;
    }
}
