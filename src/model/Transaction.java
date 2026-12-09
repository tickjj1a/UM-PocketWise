package model;

/**
 * Abstract parent class representing any financial transaction in UM PocketWise.
 * Demonstrates inheritance and polymorphism: subclasses override getSignedAmount(),
 * getType(), toFileLine(), getSummaryBadge(), and toExtraJson().
 */
public abstract class Transaction {
    protected String id;
    protected String userId;
    protected String date; // YYYY-MM-DD
    protected double amount;
    protected String category;
    protected String description;

    public Transaction(String id, String userId, String date, double amount, String category, String description) {
        this.id = id;
        this.userId = userId;
        this.date = date;
        this.amount = amount;
        this.category = category;
        this.description = description;
    }

    public String getId() { return id; }
    public String getUserId() { return userId; }
    public String getDate() { return date; }
    public double getAmount() { return amount; }
    public String getCategory() { return category; }
    public String getDescription() { return description; }

    /**
     * Polymorphic signed impact on student balance:
     * positive for income, negative for expenses.
     */
    public abstract double getSignedAmount();

    /**
     * Polymorphic transaction type identifier: INCOME, EXPENSE, or RECURRING.
     */
    public abstract String getType();

    /**
     * Polymorphic pipe-delimited serialization for data/transactions.txt.
     */
    public abstract String toFileLine();

    /**
     * Polymorphic UI badge text describing subtype-specific metadata.
     */
    public abstract String getSummaryBadge();

    /**
     * Subtype-specific JSON fields appended inside toJson().
     */
    protected abstract String toExtraJson();

    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"id\":\"").append(escapeJson(id)).append("\",");
        sb.append("\"userId\":\"").append(escapeJson(userId)).append("\",");
        sb.append("\"type\":\"").append(escapeJson(getType())).append("\",");
        sb.append("\"date\":\"").append(escapeJson(date)).append("\",");
        sb.append("\"amount\":").append(formatMoney(amount)).append(",");
        sb.append("\"signedAmount\":").append(formatMoney(getSignedAmount())).append(",");
        sb.append("\"category\":\"").append(escapeJson(category)).append("\",");
        sb.append("\"description\":\"").append(escapeJson(description)).append("\",");
        sb.append("\"badge\":\"").append(escapeJson(getSummaryBadge())).append("\"");
        String extra = toExtraJson();
        if (extra != null && !extra.isEmpty()) {
            sb.append(",").append(extra);
        }
        sb.append("}");
        return sb.toString();
    }

    public static String escapeJson(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c); break;
            }
        }
        return sb.toString();
    }

    public static String sanitizePipe(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("|", "/").replace("\r", " ").replace("\n", " ").trim();
    }

    public static String formatMoney(double value) {
        long cents = Math.round(value * 100.0);
        boolean negative = cents < 0;
        long absCents = Math.abs(cents);
        long whole = absCents / 100;
        long frac = absCents % 100;
        return (negative ? "-" : "") + whole + "." + (frac < 10 ? "0" + frac : String.valueOf(frac));
    }
}
