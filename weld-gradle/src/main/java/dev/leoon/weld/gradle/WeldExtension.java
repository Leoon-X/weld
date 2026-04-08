package dev.leoon.weld.gradle;

import org.gradle.api.provider.Property;

/**
 * Configuration for the {@code weld} block in a consumer's build script.
 */
public abstract class WeldExtension {

    /**
     * Deploy mode. Currently only {@code "local"} is supported.
     * Native {@code "sftp"} support is planned but not in this release.
     */
    public abstract Property<String> getMode();

    /**
     * Absolute path to the Weld incoming directory (usually
     * {@code plugins/Weld/incoming} on the target server). Required for
     * {@code local} mode. For remote servers, point this at an SSHFS mount
     * or a synced directory.
     */
    public abstract Property<String> getLocalPath();

    /**
     * Name of the Gradle task that produces the plugin JAR. Defaults to
     * {@code "jar"}. Set to {@code "shadowJar"} if you use the Shadow plugin.
     */
    public abstract Property<String> getJarTask();
}
