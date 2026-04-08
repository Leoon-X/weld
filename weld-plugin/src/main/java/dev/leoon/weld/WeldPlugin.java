package dev.leoon.weld;

import dev.leoon.weld.command.WeldCommand;
import dev.leoon.weld.config.WeldConfig;
import dev.leoon.weld.loader.PluginReloader;
import dev.leoon.weld.watcher.IncomingWatcher;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Entry point for Weld.
 *
 * Weld watches a directory for incoming plugin JARs and hot-reloads them into
 * the running server without a restart. See {@link PluginReloader} for the
 * actual reload mechanics and {@link IncomingWatcher} for the file-watching
 * side.
 */
public final class WeldPlugin extends JavaPlugin {

    private WeldConfig config;
    private PluginReloader reloader;
    private IncomingWatcher watcher;
    private Path incomingDir;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.config = WeldConfig.load(getConfig());

        if (!config.enabled()) {
            getLogger().warning("Weld is disabled in config.yml. Set 'enabled: true' to activate.");
            return;
        }

        printStartupBanner();

        this.incomingDir = getDataFolder().toPath().resolve("incoming");
        try {
            Files.createDirectories(incomingDir);
        } catch (Exception e) {
            getLogger().severe("Could not create incoming directory at " + incomingDir + ": " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.reloader = new PluginReloader(this);
        this.watcher = new IncomingWatcher(this, incomingDir, reloader, config);
        this.watcher.start();

        Objects.requireNonNull(getCommand("weld"), "command 'weld' missing from plugin.yml")
                .setExecutor(new WeldCommand(this));

        getLogger().info("Weld is active. Drop plugin JARs into " + incomingDir + " to reload them.");
    }

    @Override
    public void onDisable() {
        if (watcher != null) {
            watcher.stop();
        }
    }

    private void printStartupBanner() {
        getLogger().info("============================================================");
        getLogger().info("  Weld " + getDescription().getVersion() + " — hot reload for plugins");
        getLogger().info("  This is a DEVELOPMENT tool. Do not use on production.");
        getLogger().info("============================================================");
    }

    public WeldConfig weldConfig() {
        return config;
    }

    public PluginReloader reloader() {
        return reloader;
    }

    public Path incomingDir() {
        return incomingDir;
    }
}
