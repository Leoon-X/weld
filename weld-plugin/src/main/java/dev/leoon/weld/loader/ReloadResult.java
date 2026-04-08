package dev.leoon.weld.loader;

/**
 * Result of a single reload attempt.
 *
 * On success, {@link #pluginName()} is set and {@link #error()} is null.
 * On failure, it's the other way around.
 */
public final class ReloadResult {

    private final boolean success;
    private final String pluginName;
    private final String error;
    private final long millis;

    private ReloadResult(boolean success, String pluginName, String error, long millis) {
        this.success = success;
        this.pluginName = pluginName;
        this.error = error;
        this.millis = millis;
    }

    public static ReloadResult success(String pluginName, long millis) {
        return new ReloadResult(true, pluginName, null, millis);
    }

    public static ReloadResult failed(String error) {
        return new ReloadResult(false, null, error, 0L);
    }

    public boolean success() {
        return success;
    }

    public String pluginName() {
        return pluginName;
    }

    public String error() {
        return error;
    }

    public long millis() {
        return millis;
    }
}
