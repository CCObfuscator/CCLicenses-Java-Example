package example;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;

/** java -jar licensed-app.jar --hash   prints the hash to approve in console > App settings > Program hash */
public final class Main {
    private static final Path KEY_FILE = Path.of("license.key");

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--hash")) {
            System.out.println(ProgramFile.hash());
            return;
        }

        BufferedReader input = new BufferedReader(new InputStreamReader(System.in));
        String key;
        if (Files.exists(KEY_FILE)) {
            key = Files.readString(KEY_FILE).trim();
        } else {
            System.out.print("License key: ");
            String line = input.readLine();
            key = line == null ? "" : line.trim();
        }

        CCLicensesClient client = new CCLicensesClient(LicenseConfig.API_URL, LicenseConfig.APP_NAME, LicenseConfig.OWNER_ID, LicenseConfig.PUBLIC_KEY, LicenseConfig.TLS_PINS);
        LicenseGuard guard = new LicenseGuard(client, key, Hardware.id(LicenseConfig.APP_NAME), LicenseConfig.VERSION, ProgramFile.hash(), reason -> {
            System.err.println("License stopped: " + reason);
            System.exit(1); // in a real program: save the user's work first
        });
        try {
            guard.start(LicenseConfig.CHECK_EVERY);
        } catch (LicenseException error) {
            System.err.println("Access denied: " + error.getMessage());
            System.exit(1);
        } catch (UntrustedServerException error) {
            System.err.println("The license server cannot be trusted: " + error.getMessage());
            System.exit(1);
        } catch (IOException error) {
            System.err.println("Could not reach the license server: " + error.getMessage());
            System.exit(1);
        }

        Files.writeString(KEY_FILE, key); // remember it only after it worked
        System.out.println("License active until " + guard.expiresAt().atZone(ZoneId.systemDefault()).toLocalDateTime());

        // ---- Your program starts here ----
        // Tip: keep something it needs on the server, such as a variable or a file, and ask for it now:
        //   String settings = client.variable("settings");
        System.out.println("Running. Press Enter to exit.");
        input.readLine();

        guard.stop();
        client.logout();
    }
}
