package dev.leoon.weld.watcher;

import dev.leoon.weld.WeldPlugin;
import dev.leoon.weld.config.WeldConfig;
import dev.leoon.weld.loader.PluginReloader;
import dev.leoon.weld.loader.ReloadResult;
import org.bukkit.Bukkit;

import java.io.File;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;

/**
 * Watches the incoming directory for new or updated JARs and feeds them to the
 * {@link PluginReloader}.
 *
 * <p>The watcher runs on its own daemon thread using {@link WatchService}.
 * When a JAR event fires, the watcher:
 * <ol>
 *   <li>debounces rapid duplicate events (IDEs often write a file in several
 *       small operations that each fire their own event),</li>
 *   <li>waits for the file's size to stop changing so we don't read a
 *       half-written JAR,</li>
 *   <li>hops to the main server thread and calls the reloader.</li>
 * </ol>
 */
public final class IncomingWatcher {

    private final WeldPlugin weld;
    private final Path dir;
    private final PluginReloader reloader;
    private final WeldConfig config;

    private Thread thread;
    private volatile boolean running;
    private final Map<String, Long> lastEventAt = new HashMap<>();

    public IncomingWatcher(WeldPlugin weld, Path dir, PluginReloader reloader, WeldConfig config) {
        this.weld = weld;
        this.dir = dir;
        this.reloader = reloader;
        this.config = config;
    }

    public void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::run, "Weld-Watcher");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
            thread = null;
        }
    }

    public boolean isRunning() {
        return running;
    }

    public Path directory() {
        return dir;
    }

    private void run() {
        try (WatchService ws = FileSystems.getDefault().newWatchService()) {
            dir.register(ws,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY);

            weld.getLogger().info("Watching " + dir + " for plugin JARs.");

            while (running) {
                WatchKey key;
                try {
                    key = ws.take();
                } catch (InterruptedException e) {
                    return;
                }

                for (WatchEvent<?> ev : key.pollEvents()) {
                    if (ev.kind() == StandardWatchEventKinds.OVERFLOW) continue;
                    Path name = (Path) ev.context();
                    if (name == null) continue;

                    String fileName = name.toString();
                    if (!fileName.toLowerCase().endsWith(".jar")) continue;
                    // Ignore the temp files the Gradle plugin writes during atomic moves.
                    if (fileName.endsWith(".tmp") || fileName.endsWith(".jar.tmp")) continue;

                    Path full = dir.resolve(name);
                    long now = System.currentTimeMillis();
                    Long last = lastEventAt.get(full.toString());
                    if (last != null && now - last < config.debounceMs()) continue;
                    lastEventAt.put(full.toString(), now);

                    // Give the writer a tick to finish, then hop to main thread.
                    Bukkit.getScheduler().runTaskLater(weld,
                            () -> scheduleReload(full.toFile(), 0),
                            10L);
                }

                if (!key.reset()) {
                    weld.getLogger().warning("Watch key is no longer valid. Watcher stopping.");
                    break;
                }
            }
        } catch (Exception e) {
            if (running) {
                weld.getLogger().log(Level.SEVERE, "Weld watcher crashed", e);
            }
        }
    }

    /**
     * Waits for the file to be stable (size not changing), then reloads.
     * Retries a few times if the file is still being written.
     */
    private void scheduleReload(File jar, int attempt) {
        if (!jar.exists() || jar.length() == 0L) return;
        if (attempt > 10) {
            weld.getLogger().warning("Gave up waiting for " + jar.getName() + " to stabilize.");
            return;
        }

        long size1 = jar.length();
        try {
            Thread.sleep(config.stabilityDelayMs());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        long size2 = jar.length();

        if (size1 != size2) {
            Bukkit.getScheduler().runTaskLater(weld,
                    () -> scheduleReload(jar, attempt + 1),
                    10L);
            return;
        }

        ReloadResult result = reloader.reload(jar);
        if (result.success()) {
            String msg = String.format("Reloaded %s in %dms", result.pluginName(), result.millis());
            weld.getLogger().info(msg);
            if (config.broadcastReloads()) {
                Bukkit.getConsoleSender().sendMessage("§a[Weld] " + msg);
            }
        } else {
            weld.getLogger().warning("Reload failed for " + jar.getName() + ": " + result.error());
        }
    }
}
