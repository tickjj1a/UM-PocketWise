package model;

/**
 * Concrete Student user who tracks personal income, expenses, and monthly budget cap.
 */
public class StudentUser extends User {
    private double monthlyBudget;
    private boolean strictBudgetMode;

    public StudentUser(String userId, String name, double monthlyBudget, boolean strictBudgetMode) {
        this(userId, name, monthlyBudget, strictBudgetMode, "1234");
    }

    public StudentUser(String userId, String name, double monthlyBudget, boolean strictBudgetMode, String password) {
        super(userId, name, password);
        this.monthlyBudget = monthlyBudget;
        this.strictBudgetMode = strictBudgetMode;
    }

    public double getMonthlyBudget() {
        return monthlyBudget;
    }

    public void setMonthlyBudget(double monthlyBudget) {
        this.monthlyBudget = monthlyBudget;
    }

    public boolean isStrictBudgetMode() {
        return strictBudgetMode;
    }

    public void setStrictBudgetMode(boolean strictBudgetMode) {
        this.strictBudgetMode = strictBudgetMode;
    }

    @Override
    public String getRole() {
        return "STUDENT";
    }

    @Override
    public String getPermissions() {
        return "Log income/expenses, configure monthly budget cap, run AI Savings Advisor";
    }

    @Override
    public String toFileLine() {
        return "STUDENT|" + Transaction.sanitizePipe(userId) + "|" + Transaction.sanitizePipe(name)
                + "|" + Transaction.formatMoney(monthlyBudget) + "|" + strictBudgetMode
                + "|" + Transaction.sanitizePipe(password);
    }

    @Override
    public String toJson() {
        return "{"
                + "\"userId\":\"" + Transaction.escapeJson(userId) + "\","
                + "\"name\":\"" + Transaction.escapeJson(name) + "\","
                + "\"role\":\"STUDENT\","
                + "\"permissions\":\"" + Transaction.escapeJson(getPermissions()) + "\","
                + "\"monthlyBudget\":" + Transaction.formatMoney(monthlyBudget) + ","
                + "\"strictBudgetMode\":" + strictBudgetMode
                + "}";
    }
}
