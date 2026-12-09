package model;

/**
 * Concrete subclass representing a one-time student expense
 * (e.g., cafe meal, Grab ride, printing, textbooks).
 */
public class ExpenseTransaction extends Transaction {
    protected final String paymentMethod;
    protected final boolean essential;

    public ExpenseTransaction(String id, String userId, String date, double amount,
                              String category, String description, String paymentMethod, boolean essential) {
        super(id, userId, date, amount, category, description);
        this.paymentMethod = (paymentMethod == null || paymentMethod.trim().isEmpty())
                ? "QRPay" : paymentMethod.trim();
        this.essential = essential;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public boolean isEssential() {
        return essential;
    }

    @Override
    public double getSignedAmount() {
        return -amount;
    }

    @Override
    public String getType() {
        return "EXPENSE";
    }

    @Override
    public String getSummaryBadge() {
        return paymentMethod + " • " + (essential ? "Essential" : "Non-Essential");
    }

    @Override
    public String toFileLine() {
        return "EXPENSE|" + sanitizePipe(id) + "|" + sanitizePipe(userId) + "|" + sanitizePipe(date)
                + "|" + formatMoney(amount) + "|" + sanitizePipe(category) + "|"
                + sanitizePipe(description) + "|" + sanitizePipe(paymentMethod) + ":" + essential;
    }

    @Override
    protected String toExtraJson() {
        return "\"paymentMethod\":\"" + escapeJson(paymentMethod) + "\",\"essential\":" + essential;
    }
}
