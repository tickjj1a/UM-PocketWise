package exception;

public class StorageFullException extends Exception {
    private final int maxCapacity;

    public StorageFullException(String message, int maxCapacity) {
        super(message);
        this.maxCapacity = maxCapacity;
    }

    public int getMaxCapacity() {
        return maxCapacity;
    }
}
