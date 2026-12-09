package model;

/**
 * Integrated from teammate's RecBill&SubscripUsage module.
 * Represents a generated recurring billing invoice for a Subscription.
 */
public class Invoice {
    private final int invoiceId;
    private final String userId;
    private final int subscriptionId;
    private final String customerName;
    private final double amount;

    public Invoice(int invoiceId, int subscriptionId, String customerName, double amount) {
        this(invoiceId, "U001", subscriptionId, customerName, amount);
    }

    public Invoice(int invoiceId, String userId, int subscriptionId, String customerName, double amount) {
        this.invoiceId = invoiceId;
        this.userId = (userId == null || userId.trim().isEmpty()) ? "U001" : userId.trim();
        this.subscriptionId = subscriptionId;
        this.customerName = customerName;
        this.amount = amount;
    }

    public int getInvoiceId() { return invoiceId; }
    public String getUserId() { return userId; }
    public int getSubscriptionId() { return subscriptionId; }
    public String getCustomerName() { return customerName; }
    public double getAmount() { return amount; }

    public String toFileLine() {
        return invoiceId + "|" + Transaction.sanitizePipe(userId) + "|"
                + subscriptionId + "|"
                + Transaction.sanitizePipe(customerName) + "|" + amount;
    }

    public String toJson() {
        return "{"
                + "\"id\":" + invoiceId + ","
                + "\"userId\":\"" + Transaction.escapeJson(userId) + "\","
                + "\"subscriptionId\":" + subscriptionId + ","
                + "\"name\":\"" + Transaction.escapeJson(customerName) + "\","
                + "\"amount\":" + Transaction.formatMoney(amount)
                + "}";
    }
}
