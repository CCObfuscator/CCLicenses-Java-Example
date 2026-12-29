package example;

import org.bukkit.plugin.java.JavaPlugin;

/** The same license check in a Minecraft plugin for Paper. The buyer writes the key in config.yml. */
public final class LicensedPlugin extends JavaPlugin {
    private LicenseGuard guard;
    private CCLicensesClient client;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        String key = getConfig().getString("license-key", "").trim();
        try {
            client = new CCLicensesClient(LicenseConfig.API_URL, LicenseConfig.APP_NAME, LicenseConfig.OWNER_ID, LicenseConfig.PUBLIC_KEY, LicenseConfig.TLS_PINS);
            guard = new LicenseGuard(client, key, Hardware.id(LicenseConfig.APP_NAME), LicenseConfig.VERSION, ProgramFile.hash(),
                    // The check runs on its own thread; plugins must be disabled from the server thread.
                    reason -> getServer().getScheduler().runTask(this, () -> disable("License stopped: " + reason)));
            guard.start(LicenseConfig.CHECK_EVERY);
        } catch (Exception error) {
            disable("The plugin was not started: " + error.getMessage());
            return;
        }
        getLogger().info("License active until " + guard.expiresAt());

        // ---- Register your commands and listeners here, after the license check ----
    }

    @Override
    public void onDisable() {
        if (guard != null) guard.stop();
    }

    private void disable(String reason) {
        getLogger().severe(reason);
        getServer().getPluginManager().disablePlugin(this);
    }
}
