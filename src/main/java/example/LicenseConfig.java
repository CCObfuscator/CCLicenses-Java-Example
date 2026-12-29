package example;

import java.time.Duration;
import java.util.List;

/**
 * Values of YOUR application: console > Applications > Integration.
 *
 * <p>Keep them compiled into the program. In an editable file (config.yml, json...) anyone could
 * replace the address and the public key, and point the program to a fake server.
 * None of them is secret. Never add your seller key here.
 */
final class LicenseConfig {
    static final String API_URL = "https://YOUR-LICENSES-HOST/api/v1/";
    static final String APP_NAME = "YOUR_APP_NAME";
    static final String OWNER_ID = "YOUR_OWNER_ID";
    static final String PUBLIC_KEY = "YOUR_PUBLIC_KEY"; // 64 hex characters

    /** Sent when connecting. "Minimum client build" in App settings can reject old versions. */
    static final String VERSION = "1.0.0";

    /**
     * Optional TLS pins: base64 SHA-256 of a public key in the certificate chain. Leave it empty to
     * use normal certificate checks. If you use it, always add a second backup pin (see README).
     */
    static final List<String> TLS_PINS = List.of();

    /** How often the license is checked again. Must stay below 120 seconds. */
    static final Duration CHECK_EVERY = Duration.ofSeconds(60);

    private LicenseConfig() {}
}
