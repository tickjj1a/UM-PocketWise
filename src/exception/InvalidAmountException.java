package exception;

public class InvalidAmountException extends Exception {
    private final double invalidAmount;

    public InvalidAmountException(String message, double invalidAmount) {
        super(message);
        this.invalidAmount = invalidAmount;
    }

    public double getInvalidAmount() {
        return invalidAmount;
    }
}
