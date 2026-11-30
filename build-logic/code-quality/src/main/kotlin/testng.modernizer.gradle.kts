import io.github.andygoossens.gradle.plugins.ModernizerPluginExtension
import io.github.andygoossens.gradle.plugins.ModernizerTask

plugins {
    id("io.github.andygoossens.modernizer")
    id("build-logic.build-params")
}

// The plugin creates its extension when the java plugin is applied. So we configure it from the
// same hook. testng.java also applies to java-platform projects. Those projects have no classes.
pluginManager.withPlugin("java") {
    configure<ModernizerPluginExtension> {
        // The plugin defaults to the toolchain version, which is the build JDK. That version can
        // suggest APIs that the published bytecode cannot call. So we audit against the minimum
        // supported runtime.
        javaVersion.set(buildParameters.targetJavaVersion.toString())
        // Test fixtures use legacy APIs on purpose. The audit reads only production classes.
        includeTestClasses.set(false)
        // Audit mode: the plugin logs each violation as a warning. The build goes on.
        failOnViolations.set(buildParameters.failOnModernizer)
    }
    // includeTestClasses only selects the classes that the task reads. The plugin still declares
    // the test sources and classes as task inputs. So Gradle compiles the tests before the task.
    // We clear those inputs. Then `build -x test` does not compile the tests.
    tasks.named<ModernizerTask>("modernizer") {
        testSourceDirectories.setFrom()
        testOutputDirectories.setFrom()
    }
}
