package dev.leoon.weld.gradle;

import org.gradle.api.Plugin;
import org.gradle.api.Project;

/**
 * Registers the {@code weld} extension and the {@code weldDeploy} task.
 *
 * <p>Usage in a consumer project's {@code build.gradle.kts}:
 * <pre>
 * plugins {
 *     id("dev.leoon.weld") version "0.1.0"
 * }
 *
 * weld {
 *     mode.set("local")
 *     localPath.set("/path/to/server/plugins/Weld/incoming")
 *     jarTask.set("jar") // or "shadowJar"
 * }
 * </pre>
 */
public class WeldGradlePlugin implements Plugin<Project> {

    @Override
    public void apply(Project project) {
        WeldExtension extension = project.getExtensions().create("weld", WeldExtension.class);

        // Sensible defaults.
        extension.getMode().convention("local");
        extension.getJarTask().convention("jar");

        project.getTasks().register("weldDeploy", WeldDeployTask.class, task -> {
            task.setGroup("weld");
            task.setDescription("Builds and deploys the plugin JAR to a Weld incoming directory.");
            task.getExtension().set(extension);
            task.dependsOn(extension.getJarTask().map(project.getTasks()::named));
        });
    }
}
