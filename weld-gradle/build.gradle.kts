plugins {
    `java-gradle-plugin`
}

dependencies {
    // gradleApi() is provided automatically by the java-gradle-plugin plugin.
}

gradlePlugin {
    plugins {
        create("weld") {
            id = "dev.leoon.weld"
            implementationClass = "dev.leoon.weld.gradle.WeldGradlePlugin"
            displayName = "Weld Deploy"
            description = "Deploys plugin JARs to a Weld-enabled Minecraft dev server for hot reload."
        }
    }
}

tasks.jar {
    archiveBaseName.set("weld-gradle")
}
