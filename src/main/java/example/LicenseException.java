package example;

/** The server answered, and the answer is no: wrong key, expired, banned, other computer... */
public final class LicenseException extends Exception {
    LicenseException(String message) {
        super(message);
    }
}
