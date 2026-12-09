package model;

/**
 * Multi-level inheritance subclass extending ExpenseTransaction for repeating bills
 * (e.g., hostel rent, telco prepaid plan, cloud/music subscriptions).
 */
public class RecurringExpense extends ExpenseTransaction {
    private final String billingCycle; // MONTHLY or WEEKLY

    public RecurringExpense(String id, String userId, String date, double amount,
                            String category, String description, String paymentMethod,
                            boolean essential, String billingCycle) {
        super(id, userId, date, amount, category, description, paymentMethod, essential);
        String cycle = (billingCycle == null || billingCycle.trim().isEmpty())
                ? "MONTHLY" : billingCycle.trim().toUpperCase();
        this.billingCycle = cycle.equals("WEEKLY") ? "WEEKLY" : "MONTHLY";
    }

    public String getBillingCycle() {
        return billingCycle;
    }

    public double getAnnualProjectedCost() {
        return billingCycle.equals("WEEKLY") ? amount * 52.0 : amount * 12.0;
    }

    @Override
    public String getType() {
        return "RECURRING";
    }

    @Override
    public String getSummaryBadge() {
        return billingCycle + " • RM " + formatMoney(getAnnualProjectedCost()) + "/yr";
    }

    @Override
    public String toFileLine() {
        return "RECURRING|" + sanitizePipe(id) + "|" + sanitizePipe(userId) + "|" + sanitizePipe(date)
                + "|" + formatMoney(amount) + "|" + sanitizePipe(category) + "|"
                + sanitizePipe(description) + "|" + sanitizePipe(paymentMethod) + ":" + essential
                + ":" + billingCycle;
    }

    @Override
    protected String toExtraJson() {
        return super.toExtraJson()
                + ",\"billingCycle\":\"" + escapeJson(billingCycle) + "\""
                + ",\"annualProjectedCost\":" + formatMoney(getAnnualProjectedCost());
    }
}
