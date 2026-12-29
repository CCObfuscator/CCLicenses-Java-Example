package example;

/** The answer cannot be trusted. Treat it as an attack, never as a network problem. */
public final class UntrustedServerException extends Exception {
    UntrustedServerException(String message) {
        super(message);
    }
}
