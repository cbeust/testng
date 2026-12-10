plugins {
    id("build-logic.kotlin-dsl-gradle-plugin")
}

dependencies {
    api(projects.buildParameters)
    api(projects.basics)
    api("org.sonarqube:org.sonarqube.gradle.plugin:7.6.0.18749")
    // Pinned: 4.0.1 fails on JDK 25. See the ignore entry in .github/dependabot.yml and
    // https://github.com/testng-team/testng/issues/3292
    api("com.github.autostyle:autostyle-plugin-gradle:4.0")
    api("net.ltgt.gradle:gradle-errorprone-plugin:5.2.0")
    api("io.github.andygoossens:gradle-modernizer-plugin:2.0.0")
    api("me.champeau.gradle:japicmp-gradle-plugin:0.4.6")
    constraints {
        // The plugin's last release (0.4.6) still depends on the 0.23.1 engine. Its worker runs
        // on the plugin's own classpath, so raising the engine here is what the task really runs.
        api("com.github.siom79.japicmp:japicmp:0.28.0") {
            because("the japicmp engine is released far more often than the Gradle plugin")
        }
    }
}

dependencies {
    // The repository's own test framework, so the build's checks are written the same way as the
    // code they guard. VerifyTestExecutionRulesTest needs nothing else: problemsIn() is a pure
    // function over sets and maps.
    //
    // A released version, pinned. build-logic builds TestNG, so it cannot depend on the TestNG it
    // is building. Raise this by hand when there is a reason to; nothing here tracks the project
    // version, and nothing should.
    testImplementation("org.testng:testng:7.12.0")
    // Nothing to declare for ApiCompatibilityGateTest: `kotlin-dsl` applies `java-gradle-plugin`,
    // which already adds gradleTestKit() here and writes the plugin-under-test metadata that
    // GradleRunner.withPluginClasspath() reads (this project's runtime classpath, so the japicmp
    // plugin with its 0.28.0 engine and the gate itself).
}

tasks.withType<Test>().configureEach {
    useTestNG()
}
