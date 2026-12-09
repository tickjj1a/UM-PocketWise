package model;

/**
 * Concrete subclass representing money received by a student
 * (e.g., PTPTN, scholarship, monthly allowance, part-time work).
 */
public class IncomeTransaction extends Transaction {
    private final String source;

    public IncomeTransaction(String id, String userId, String date, double amount,
                             String category, String description, String source) {
        super(id, userId, date, amount, category, description);
        this.source = (source == null || source.trim().isEmpty()) ? "Bank Transfer" : source.trim();
    }

    public String getSource() {
        return source;
    }

    @Override
    public double getSignedAmount() {
        return amount;
    }

    @Override
    public String getType() {
        return "INCOME";
    }

    @Override
    public String getSummaryBadge() {
        return "Source: " + source;
    }

    @Override
    public String toFileLine() {
        return "INCOME|" + sanitizePipe(id) + "|" + sanitizePipe(userId) + "|" + sanitizePipe(date)
                + "|" + formatMoney(amount) + "|" + sanitizePipe(category) + "|"
                + sanitizePipe(description) + "|" + sanitizePipe(source);
    }

    @Override
    protected String toExtraJson() {
        return "\"source\":\"" + escapeJson(source) + "\"";
    }
}
