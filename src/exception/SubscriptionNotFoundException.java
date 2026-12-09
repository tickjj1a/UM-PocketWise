package exception;

/**
 * Thrown when a requested Subscription ID does not exist in Subscription[].
 */
public class SubscriptionNotFoundException extends Exception {
    private final int subscriptionId;

    public SubscriptionNotFoundException(String message, int subscriptionId) {
        super(message);
        this.subscriptionId = subscriptionId;
    }

    public int getSubscriptionId() {
        return subscriptionId;
    }
}
