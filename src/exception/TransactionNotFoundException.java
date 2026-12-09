package exception;

public class TransactionNotFoundException extends Exception {
    private final String transactionId;

    public TransactionNotFoundException(String message, String transactionId) {
        super(message);
        this.transactionId = transactionId;
    }

    public String getTransactionId() {
        return transactionId;
    }
}
