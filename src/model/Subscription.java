package model;

/**
 * Integrated from teammate's RecBill&SubscripUsage module.
 * Represents a recurring subscription with usage tracking and overage billing
 * (bill = monthly price + RM 1.00 per usage unit above usageLimit).
 */
public class Subscription {
    private final int id;
    private final String userId;
    private final String customerName;
    private final String plan;
    private final double price;
    private int usage;
    private final int usageLimit;

    public Subscription(int id, String customerName, String plan,
                        double price, int usage, int usageLimit) {
        this(id, "U001", customerName, plan, price, usage, usageLimit);
    }

    public Subscription(int id, String userId, String customerName, String plan,
                        double price, int usage, int usageLimit) {
        this.id = id;
        this.userId = (userId == null || userId.trim().isEmpty()) ? "U001" : userId.trim();
        this.customerName = customerName;
        this.plan = plan;
        this.price = price;
        this.usage = usage;
        this.usageLimit = usageLimit;
    }

    public int getId() { return id; }
    public String getUserId() { return userId; }
    public String getCustomerName() { return customerName; }
    public String getPlan() { return plan; }
    public double getPrice() { return price; }
    public int getUsage() { return usage; }
    public int getUsageLimit() { return usageLimit; }

    public void addUsage(int amount) {
        if (amount > 0) {
            usage += amount;
        }
    }

    public double calculateBill() {
        int extraUsage = usage - usageLimit;
        if (extraUsage < 0) {
            extraUsage = 0;
        }
        double extraCharge = extraUsage * 1.00;
        return price + extraCharge;
    }

    public String toFileLine() {
        return id + "|" + Transaction.sanitizePipe(userId) + "|"
                + Transaction.sanitizePipe(customerName) + "|"
                + Transaction.sanitizePipe(plan) + "|" + price + "|"
                + usage + "|" + usageLimit;
    }

    public String toJson() {
        return "{"
                + "\"id\":" + id + ","
                + "\"userId\":\"" + Transaction.escapeJson(userId) + "\","
                + "\"name\":\"" + Transaction.escapeJson(customerName) + "\","
                + "\"plan\":\"" + Transaction.escapeJson(plan) + "\","
                + "\"price\":" + Transaction.formatMoney(price) + ","
                + "\"usage\":" + usage + ","
                + "\"usageLimit\":" + usageLimit + ","
                + "\"currentBill\":" + Transaction.formatMoney(calculateBill())
                + "}";
    }
}
