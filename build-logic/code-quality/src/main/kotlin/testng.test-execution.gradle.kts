import buildlogic.VerifyTestExecution
import buildlogic.testTaskExcluded

plugins {
    `java-library`
}

// Wired into check, so `./gradlew build` -- what CI runs -- proves the suite executed what it says
// it executes. See VerifyTestExecution for why the build has to check this rather than trust it.
val verifyTestExecution = tasks.register<VerifyTestExecution>("verifyTestExecution") {
    description = "Verifies the suite ran every class it names, ran no samples, and did not change"
    group = LifecycleBasePlugin.VERIFICATION_GROUP

    dependsOn(tasks.test)
    suite.convention(layout.projectDirectory.file("src/test/resources/testng.xml"))
    inventory.convention(layout.projectDirectory.file("execution-inventory.txt"))
    knownSilent.convention(layout.projectDirectory.file("execution-known-silent.txt"))
    // Every suite file, so the known-silent list can be judged. See mentionedIn for why the task
    // that verifies one suite must not judge a list two suites share.
    mentionedIn.from(
        layout.projectDirectory.dir("src/test/resources").asFileTree.matching { include("**/*.xml") }
    )
    factoryProduced.convention(layout.projectDirectory.file("execution-factory-produced.txt"))
    results.convention(layout.buildDirectory.dir("test-results/test"))
    testSources.convention(layout.projectDirectory.dir("src/test/java"))
    update.convention(providers.gradleProperty("updateExecutionInventory").map { true }.orElse(false))
}

// `./gradlew build -x test` builds without the tests. Gradle still runs verifyTestExecution, which
// depends on the excluded test task, and on a clean tree it fails for want of results to read.
// `-x test` does not reach the tests of build-logic either, as they belong to an included build.
// So when the command line excludes the test task of this project, check depends on neither. See
// testTaskExcluded.
if (!project.testTaskExcluded) {
    tasks.check {
        // Every VerifyTestExecution of the project: verifyTestExecution, and the one of the memory
        // suite that testng-core registers. Each depends on the test task whose results it reads.
        dependsOn(tasks.withType<VerifyTestExecution>())
        // The rules VerifyTestExecution applies have their own tests, because a wrong answer there
        // is silent both ways: a real defect waved through, or a green branch turned red for
        // nothing. An included build runs no task on its own, so check has to ask, or CI would
        // never run them.
        dependsOn(gradle.includedBuild("build-logic").task(":code-quality:test"))
    }
}
