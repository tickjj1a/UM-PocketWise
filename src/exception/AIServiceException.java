package exception;

/**
 * Integrated from teammate's AIHelper module.
 * Thrown when the external AI billing assistant service fails or returns an invalid response.
 */
public class AIServiceException extends Exception {
    public AIServiceException(String message) {
        super(message);
    }
}
