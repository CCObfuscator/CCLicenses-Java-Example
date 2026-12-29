package example;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Signs in and keeps checking while the program runs, so a ban, a pause or the end of the license
 * takes effect in about a minute and not at the next start.
 */
public final class LicenseGuard {
    private static final int ALLOWED_NETWORK_FAILURES = 5;

    private final CCLicensesClient client;
    private final String key;
    private final String hwid;
    private final String version;
    private final String programHash;
    private final Consumer<String> onLost;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "license");
        thread.setDaemon(true);
        return thread;
    });
    private int failures;
    private volatile Instant expiresAt = Instant.EPOCH;

    /** onLost is called once, from another thread, when the program must stop working. */
    public LicenseGuard(CCLicensesClient client, String key, String hwid, String version, String programHash, Consumer<String> onLost) {
        this.client = client;
        this.key = key;
        this.hwid = hwid;
        this.version = version;
        this.programHash = programHash;
        this.onLost = onLost;
    }

    /** Throws if the license is not valid or the server cannot be reached. Do not start without it. */
    public void start(Duration checkEvery) throws Exception {
        signIn();
        timer.scheduleWithFixedDelay(this::checkAgain, checkEvery.toSeconds(), checkEvery.toSeconds(), TimeUnit.SECONDS);
    }

    public void stop() {
        timer.shutdownNow();
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    private void signIn() throws Exception {
        client.hello(version, programHash);
        readExpiry(client.license(key, hwid));
        client.registerDevice();
    }

    private void checkAgain() {
        try {
            try {
                readExpiry(client.check());
            } catch (LicenseException | IOException sessionEnded) {
                // The session may just have ended. A new sign-in tells whether the license is still good.
                signIn();
            }
            failures = 0;
        } catch (IOException error) {
            if (++failures >= ALLOWED_NETWORK_FAILURES) lost(error.getMessage());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (Exception error) {
            lost(error.getMessage());
        }
    }

    private void lost(String reason) {
        timer.shutdown();
        onLost.accept(reason);
    }

    private void readExpiry(JsonObject data) {
        long last = 0;
        for (JsonElement item : data.getAsJsonObject("info").getAsJsonArray("subscriptions")) last = Math.max(last, item.getAsJsonObject().get("expiry").getAsLong());
        expiresAt = Instant.ofEpochSecond(last);
    }
}
