import io.github.andygoossens.gradle.plugins.ModernizerPluginExtension

plugins {
    id("io.github.andygoossens.modernizer")
    id("build-logic.build-params")
}

// The plugin creates its extension once the java plugin is there, so configure it from the same
// hook; testng.java is also applied to java-platform projects, which have no classes to audit.
pluginManager.withPlugin("java") {
    configure<ModernizerPluginExtension> {
        // The plugin defaults to the toolchain version (the build JDK), which would suggest APIs
        // the published bytecode cannot call. The audit targets the minimum supported runtime.
        javaVersion.set(buildParameters.targetJavaVersion.toString())
        // Test fixtures exercise legacy APIs on purpose; only production classes are audited.
        includeTestClasses.set(false)
        // Audit mode: violations are logged as warnings on the console, the build goes on.
        failOnViolations.set(buildParameters.failOnModernizer)
    }
}
