package dev.leoon.weld.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.jvm.tasks.Jar;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * Builds the plugin JAR (via its configured jar task) and copies it atomically
 * into the Weld incoming directory on the target server.
 *
 * <p>"Atomic" means the copy writes to {@code <n>.jar.tmp} first and then
 * renames, so the Weld watcher never observes a partially written file.
 */
public abstract class WeldDeployTask extends DefaultTask {

    @Internal
    public abstract Property<WeldExtension> getExtension();

    @TaskAction
    public void deploy() throws IOException {
        WeldExtension ext = getExtension().get();
        String mode = ext.getMode().getOrElse("local");

        String jarTaskName = ext.getJarTask().getOrElse("jar");
        Object taskObj = getProject().getTasks().findByName(jarTaskName);
        if (!(taskObj instanceof Jar jarTask)) {
            throw new GradleException("No Jar task named '" + jarTaskName
                    + "'. Set weld.jarTask to the name of the task that builds your plugin JAR.");
        }

        Path jarFile = jarTask.getArchiveFile().get().getAsFile().toPath();
        if (!Files.exists(jarFile)) {
            throw new GradleException("Jar file does not exist at " + jarFile
                    + ". Did the '" + jarTaskName + "' task run?");
        }

        switch (mode) {
            case "local" -> deployLocal(jarFile, ext);
            case "sftp"  -> throw new GradleException(
                    "SFTP mode is not implemented yet. Use 'local' mode with an SSHFS mount, "
                            + "or sync the file yourself with rsync/scp.");
            default -> throw new GradleException("Unknown weld.mode: '" + mode + "'. Expected 'local'.");
        }
    }

    private void deployLocal(Path jarFile, WeldExtension ext) throws IOException {
        String localPath = ext.getLocalPath().getOrNull();
        if (localPath == null || localPath.isBlank()) {
            throw new GradleException(
                    "weld.localPath is not set. Point it at your server's plugins/Weld/incoming directory.");
        }

        Path targetDir = Paths.get(localPath);
        Files.createDirectories(targetDir);

        Path destFile = targetDir.resolve(jarFile.getFileName().toString());
        Path tmpFile  = targetDir.resolve(jarFile.getFileName().toString() + ".tmp");

        Files.copy(jarFile, tmpFile, StandardCopyOption.REPLACE_EXISTING);
        try {
            Files.move(tmpFile, destFile,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            // Some filesystems (notably crossing FS boundaries) don't support
            // atomic move. Fall back to a plain move.
            Files.move(tmpFile, destFile, StandardCopyOption.REPLACE_EXISTING);
        }

        getLogger().lifecycle("Weld: deployed {} -> {}", jarFile.getFileName(), destFile);
    }
}
