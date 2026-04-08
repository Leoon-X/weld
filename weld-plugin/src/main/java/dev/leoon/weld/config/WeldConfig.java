package dev.leoon.weld.config;

import org.bukkit.configuration.file.FileConfiguration;

/**
 * Immutable snapshot of Weld's configuration, loaded once at startup.
 *
 * If you add a new config key, add a field here and a getter, then read it
 * in {@link #load(FileConfiguration)}. Don't sprinkle {@code getConfig().getX(...)}
 * calls through the rest of the codebase.
 */
public final class WeldConfig {

    private final boolean enabled;
    private final boolean broadcastReloads;
    private final long debounceMs;
    private final long stabilityDelayMs;

    private WeldConfig(boolean enabled, boolean broadcastReloads, long debounceMs, long stabilityDelayMs) {
        this.enabled = enabled;
        this.broadcastReloads = broadcastReloads;
        this.debounceMs = debounceMs;
        this.stabilityDelayMs = stabilityDelayMs;
    }

    public static WeldConfig load(FileConfiguration cfg) {
        return new WeldConfig(
                cfg.getBoolean("enabled", true),
                cfg.getBoolean("broadcast-reloads", true),
                clamp(cfg.getLong("debounce-ms", 400L), 50L, 5_000L),
                clamp(cfg.getLong("stability-delay-ms", 200L), 50L, 5_000L)
        );
    }

    private static long clamp(long v, long lo, long hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public boolean enabled() {
        return enabled;
    }

    public boolean broadcastReloads() {
        return broadcastReloads;
    }

    public long debounceMs() {
        return debounceMs;
    }

    public long stabilityDelayMs() {
        return stabilityDelayMs;
    }
}
