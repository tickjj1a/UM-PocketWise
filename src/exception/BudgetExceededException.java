package exception;

public class BudgetExceededException extends Exception {
    private final double projectedExpense;
    private final double monthlyBudget;

    public BudgetExceededException(String message, double projectedExpense, double monthlyBudget) {
        super(message);
        this.projectedExpense = projectedExpense;
        this.monthlyBudget = monthlyBudget;
    }

    public double getProjectedExpense() {
        return projectedExpense;
    }

    public double getMonthlyBudget() {
        return monthlyBudget;
    }
}
