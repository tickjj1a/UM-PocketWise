package service;

import exception.InvalidAmountException;
import exception.InvalidDataFormatException;
import exception.StorageFullException;
import exception.SubscriptionNotFoundException;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import model.Invoice;
import model.Subscription;
import model.Transaction;

/**
 * Integrated from teammate's SubscriptionServer module.
 * Manages Subscriptions and Invoices using ONLY plain Java arrays + integer counters
 * (no java.util.* Collections) and persists to data/subscriptions.txt and data/invoices.txt.
 */
public class SubscriptionManager {
    public static final int MAX_SUBSCRIPTIONS = 100;
    public static final int MAX_INVOICES = 500;

    private final Subscription[] subscriptions = new Subscription[MAX_SUBSCRIPTIONS];
    private int subscriptionCount = 0;
    private int nextSubscriptionId = 1;

    private final Invoice[] invoices = new Invoice[MAX_INVOICES];
    private int invoiceCount = 0;
    private int nextInvoiceId = 1;

    private final File dataDir;
    private final File subscriptionsFile;
    private final File invoicesFile;

    public SubscriptionManager(String dataDirectoryPath) {
        this.dataDir = new File(dataDirectoryPath);
        this.subscriptionsFile = new File(dataDir, "subscriptions.txt");
        this.invoicesFile = new File(dataDir, "invoices.txt");
    }

    public File getSubscriptionsFile() { return subscriptionsFile; }
    public File getInvoicesFile() { return invoicesFile; }
    public int getSubscriptionCount() { return subscriptionCount; }
    public int getInvoiceCount() { return invoiceCount; }

    public void initializeAndLoad() throws IOException {
        if (!dataDir.exists()) {
            dataDir.mkdirs();
        }
        if (subscriptionsFile.exists()) {
            loadSubscriptions();
        } else {
            seedDefaultSubscriptions();
            saveSubscriptions();
        }
        if (invoicesFile.exists()) {
            loadInvoices();
        } else {
            saveInvoices();
        }
    }

    public Subscription[] getAllSubscriptionsCopy() {
        Subscription[] copy = new Subscription[subscriptionCount];
        for (int i = 0; i < subscriptionCount; i++) {
            copy[i] = subscriptions[i];
        }
        return copy;
    }

    public Subscription[] getSubscriptionsByUser(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            return getAllSubscriptionsCopy();
        }
        int match = 0;
        for (int i = 0; i < subscriptionCount; i++) {
            if (subscriptions[i].getUserId().equals(userId)) {
                match++;
            }
        }
        Subscription[] result = new Subscription[match];
        int pos = 0;
        for (int i = 0; i < subscriptionCount; i++) {
            if (subscriptions[i].getUserId().equals(userId)) {
                result[pos++] = subscriptions[i];
            }
        }
        return result;
    }

    public Invoice[] getAllInvoicesCopy() {
        Invoice[] copy = new Invoice[invoiceCount];
        for (int i = 0; i < invoiceCount; i++) {
            copy[i] = invoices[i];
        }
        return copy;
    }

    public Invoice[] getInvoicesByUser(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            return getAllInvoicesCopy();
        }
        int match = 0;
        for (int i = 0; i < invoiceCount; i++) {
            if (invoices[i].getUserId().equals(userId)) {
                match++;
            }
        }
        Invoice[] result = new Invoice[match];
        int pos = 0;
        for (int i = 0; i < invoiceCount; i++) {
            if (invoices[i].getUserId().equals(userId)) {
                result[pos++] = invoices[i];
            }
        }
        return result;
    }

    public Subscription findSubscription(int id) {
        for (int i = 0; i < subscriptionCount; i++) {
            if (subscriptions[i].getId() == id) {
                return subscriptions[i];
            }
        }
        return null;
    }

    public Subscription addSubscription(String name, String plan, double price, int usageLimit)
            throws InvalidDataFormatException, InvalidAmountException, StorageFullException, IOException {
        return addSubscription("U001", name, plan, price, usageLimit);
    }

    public Subscription addSubscription(String userId, String name, String plan, double price, int usageLimit)
            throws InvalidDataFormatException, InvalidAmountException, StorageFullException, IOException {
        if (name == null || name.trim().isEmpty() || name.contains("|")) {
            throw new InvalidDataFormatException("Subscription name cannot be empty or contain '|'.");
        }
        if (plan == null || plan.trim().isEmpty() || plan.contains("|")) {
            throw new InvalidDataFormatException("Subscription plan cannot be empty.");
        }
        if (Double.isNaN(price) || price < 0.0 || price > 100000.0) {
            throw new InvalidAmountException("Subscription price must be RM 0.00 to RM 100,000.00.", price);
        }
        if (usageLimit <= 0) {
            throw new InvalidAmountException("Usage limit must be at least 1 unit.", usageLimit);
        }
        if (subscriptionCount >= MAX_SUBSCRIPTIONS) {
            throw new StorageFullException(
                    "Subscription storage is full (max " + MAX_SUBSCRIPTIONS + ").", MAX_SUBSCRIPTIONS);
        }

        Subscription created = new Subscription(
                nextSubscriptionId++, userId, name.trim(), plan.trim(), price, 0, usageLimit);
        subscriptions[subscriptionCount] = created;
        subscriptionCount++;
        saveSubscriptions();
        return created;
    }

    public Subscription deleteSubscription(int id) throws SubscriptionNotFoundException, IOException {
        int idx = -1;
        for (int i = 0; i < subscriptionCount; i++) {
            if (subscriptions[i].getId() == id) {
                idx = i;
                break;
            }
        }
        if (idx == -1) {
            throw new SubscriptionNotFoundException("Subscription ID #" + id + " was not found.", id);
        }
        Subscription removed = subscriptions[idx];
        for (int j = idx; j < subscriptionCount - 1; j++) {
            subscriptions[j] = subscriptions[j + 1];
        }
        subscriptions[subscriptionCount - 1] = null;
        subscriptionCount--;
        saveSubscriptions();
        return removed;
    }

    public Subscription addUsage(int id, int amount)
            throws SubscriptionNotFoundException, InvalidAmountException, IOException {
        if (amount <= 0) {
            throw new InvalidAmountException("Additional usage must be a positive integer.", amount);
        }
        Subscription s = findSubscription(id);
        if (s == null) {
            throw new SubscriptionNotFoundException("Subscription ID #" + id + " was not found.", id);
        }
        s.addUsage(amount);
        saveSubscriptions();
        return s;
    }

    public Invoice generateInvoice(int subscriptionId)
            throws SubscriptionNotFoundException, StorageFullException, IOException {
        Subscription s = findSubscription(subscriptionId);
        if (s == null) {
            throw new SubscriptionNotFoundException(
                    "Subscription ID #" + subscriptionId + " was not found.", subscriptionId);
        }
        if (invoiceCount >= MAX_INVOICES) {
            throw new StorageFullException(
                    "Invoice storage is full (max " + MAX_INVOICES + ").", MAX_INVOICES);
        }

        double total = s.calculateBill();
        Invoice inv = new Invoice(nextInvoiceId++, s.getUserId(), s.getId(), s.getCustomerName(), total);
        invoices[invoiceCount] = inv;
        invoiceCount++;
        saveInvoices();
        return inv;
    }

    public String buildDataSummary() {
        return buildDataSummary(null);
    }

    public String buildDataSummary(String userId) {
        Subscription[] scopedSubs = (userId == null || userId.trim().isEmpty())
                ? getAllSubscriptionsCopy() : getSubscriptionsByUser(userId);
        Invoice[] scopedInvoices = (userId == null || userId.trim().isEmpty())
                ? getAllInvoicesCopy() : getInvoicesByUser(userId);

        StringBuilder sb = new StringBuilder();
        sb.append("Billing rule: bill = monthly price + RM 1.00 for every usage unit above the limit.\n");

        if (scopedSubs.length == 0) {
            sb.append("There are no subscriptions for this profile yet.\n");
            sb.append("Invoices generated so far: ").append(scopedInvoices.length).append("\n");
            return sb.toString();
        }

        double total = 0;
        Subscription highest = scopedSubs[0];
        Subscription lowest = scopedSubs[0];
        StringBuilder overLimit = new StringBuilder();

        for (int i = 0; i < scopedSubs.length; i++) {
            Subscription s = scopedSubs[i];
            double bill = s.calculateBill();
            total += bill;

            if (bill > highest.calculateBill()) highest = s;
            if (bill < lowest.calculateBill()) lowest = s;

            if (s.getUsage() > s.getUsageLimit()) {
                if (overLimit.length() > 0) overLimit.append(", ");
                overLimit.append(s.getCustomerName()).append(" (ID ").append(s.getId()).append(")");
            }

            sb.append("ID ").append(s.getId())
              .append(", subscription ").append(s.getCustomerName())
              .append(", plan ").append(s.getPlan())
              .append(", price RM ").append(Transaction.formatMoney(s.getPrice()))
              .append(", usage ").append(s.getUsage())
              .append(" of ").append(s.getUsageLimit())
              .append(", current bill RM ").append(Transaction.formatMoney(bill))
              .append("\n");
        }

        sb.append("HIGHEST bill: ").append(highest.getCustomerName())
          .append(" with RM ").append(Transaction.formatMoney(highest.calculateBill())).append("\n");
        sb.append("LOWEST bill: ").append(lowest.getCustomerName())
          .append(" with RM ").append(Transaction.formatMoney(lowest.calculateBill())).append("\n");
        sb.append("Subscriptions over usage limit: ")
          .append(overLimit.length() == 0 ? "none" : overLimit.toString()).append("\n");
        sb.append("Total of all current bills: RM ").append(Transaction.formatMoney(total)).append("\n");
        sb.append("Average bill: RM ").append(Transaction.formatMoney(total / scopedSubs.length)).append("\n");
        sb.append("Invoices generated so far: ").append(scopedInvoices.length).append("\n");
        return sb.toString();
    }

    public void saveSubscriptions() throws IOException {
        if (!dataDir.exists()) dataDir.mkdirs();
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(subscriptionsFile), StandardCharsets.UTF_8))) {
            for (int i = 0; i < subscriptionCount; i++) {
                writer.write(subscriptions[i].toFileLine());
                writer.newLine();
            }
        }
    }

    public void loadSubscriptions() throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(subscriptionsFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null && subscriptionCount < MAX_SUBSCRIPTIONS) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                String[] data = trimmed.split("\\|", -1);
                if (data.length == 7) {
                    int id = Integer.parseInt(data[0].trim());
                    subscriptions[subscriptionCount++] = new Subscription(
                            id,
                            data[1].trim(),
                            data[2].trim(),
                            data[3].trim(),
                            Double.parseDouble(data[4].trim()),
                            Integer.parseInt(data[5].trim()),
                            Integer.parseInt(data[6].trim()));
                    if (id >= nextSubscriptionId) {
                        nextSubscriptionId = id + 1;
                    }
                } else if (data.length == 6) {
                    int id = Integer.parseInt(data[0].trim());
                    subscriptions[subscriptionCount++] = new Subscription(
                            id,
                            "U001",
                            data[1].trim(),
                            data[2].trim(),
                            Double.parseDouble(data[3].trim()),
                            Integer.parseInt(data[4].trim()),
                            Integer.parseInt(data[5].trim()));
                    if (id >= nextSubscriptionId) {
                        nextSubscriptionId = id + 1;
                    }
                }
            }
        }
    }

    public void saveInvoices() throws IOException {
        if (!dataDir.exists()) dataDir.mkdirs();
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(invoicesFile), StandardCharsets.UTF_8))) {
            for (int i = 0; i < invoiceCount; i++) {
                writer.write(invoices[i].toFileLine());
                writer.newLine();
            }
        }
    }

    public void loadInvoices() throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(invoicesFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null && invoiceCount < MAX_INVOICES) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                String[] data = trimmed.split("\\|", -1);
                if (data.length == 5) {
                    int id = Integer.parseInt(data[0].trim());
                    invoices[invoiceCount++] = new Invoice(
                            id,
                            data[1].trim(),
                            Integer.parseInt(data[2].trim()),
                            data[3].trim(),
                            Double.parseDouble(data[4].trim()));
                    if (id >= nextInvoiceId) {
                        nextInvoiceId = id + 1;
                    }
                } else if (data.length == 4) {
                    int id = Integer.parseInt(data[0].trim());
                    invoices[invoiceCount++] = new Invoice(
                            id,
                            "U001",
                            Integer.parseInt(data[1].trim()),
                            data[2].trim(),
                            Double.parseDouble(data[3].trim()));
                    if (id >= nextInvoiceId) {
                        nextInvoiceId = id + 1;
                    }
                }
            }
        }
    }

    private void seedDefaultSubscriptions() {
        subscriptions[subscriptionCount++] = new Subscription(1, "U001", "Spotify Student", "Basic", 11.90, 42, 100);
        subscriptions[subscriptionCount++] = new Subscription(2, "U001", "Claude Pro", "Premium", 90.00, 550, 500);
        subscriptions[subscriptionCount++] = new Subscription(3, "U001", "Gemini Advanced", "Standard", 97.90, 420, 400);
        subscriptions[subscriptionCount++] = new Subscription(4, "U001", "Campus Cloud Storage", "Standard", 19.90, 85, 100);
        nextSubscriptionId = 5;
    }
}
