import buildlogic.configureApiCompatibilityGate
import buildlogic.exportedPackages
import me.champeau.gradle.japicmp.JapicmpTask
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    id("me.champeau.gradle.japicmp")
    id("build-logic.build-params")
}

// Binary and source compatibility of the published jar against the last release. What the gate
// checks lives in buildlogic/ApiCompatibility.kt; this file only says which jars it compares.
//
// Applied to :testng only, the one published module: the jar consumers get is mergedJar, so that
// is what is compared, not the per-module jars it is merged from.
//
// Report only until -PfailOnApiCompatibility=true; -PskipApiCompatibility=true skips the task.

val baselineVersion = buildParameters.apiBaselineVersion
val blocking = buildParameters.failOnApiCompatibility
val skip = buildParameters.skipApiCompatibility

// Gradle 9 resolves this module's own coordinates as a self-dependency, regardless of version,
// so the baseline is resolved from the root project (as compatibilityTest does).
fun baseline(feature: String? = null) =
    (rootProject.dependencies.create("org.testng:testng:$baselineVersion") as ModuleDependency).apply {
        if (feature != null) {
            capabilities { requireCapability("org.testng:testng-$feature") }
        }
    }

fun Configuration.javaRuntimeLibrary() = attributes {
    attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
    attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
    attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
}

val baselineJar = rootProject.configurations.detachedConfiguration(baseline()).apply {
    isTransitive = false
    javaRuntimeLibrary()
}

// What a consumer of the baseline sees, optional features included: the release's pom marks guice
// and snakeyaml optional, so they would not come in transitively, and without them japicmp cannot
// load the classes that use them. Its Gradle module metadata declares them as the testng-guice and
// testng-yaml capabilities, at the versions that release was built with.
val baselineClasspath = rootProject.configurations.detachedConfiguration(
    baseline(),
    baseline("guice"),
    baseline("yaml"),
).apply { javaRuntimeLibrary() }

// The third-party dependencies of the merged jar, optional features included: the same resolution
// mergedJar starts from, with the TestNG modules it shades left out.
val currentClasspath = configurations.named("shadedDependencyFullRuntimeClasspath")

val externalDependencies = currentClasspath.map { classpath ->
    classpath.incoming.artifactView { componentFilter { it is ModuleComponentIdentifier } }.files
}

val testngAssertsJar = currentClasspath.map { classpath ->
    classpath.incoming.artifactView {
        componentFilter { it is ModuleComponentIdentifier && it.group == "org.testng" && it.module == "testng-asserts" }
    }.files
}

val mergedJarFile = tasks.named<Jar>("mergedJar").flatMap { it.archiveFile }

val japicmp = tasks.register<JapicmpTask>("japicmp") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Compares the published jar's API with TestNG $baselineVersion"

    // Each jar is on its own classpath as well (baselineClasspath resolves the release jar too):
    // japicmp resolves a compared class's superclass and interfaces through the classpath, not
    // through the archive (7.12.0's AssertJUnit extends org.testng.internal.junit.ArrayAsserts).
    oldArchives.from(baselineJar)
    oldClasspath.from(baselineClasspath)
    // The assertion classes (org.testng.Assert, AssertJUnit, FileAssert, org.testng.asserts,
    // org.testng.internal.junit, EclipseInterface) left the merged jar for org.testng:testng-asserts
    // in #3287, and the published pom depends on that jar at compile scope. Comparing it too keeps
    // the moved API under the gate, at the version the pom resolves, instead of reporting it as
    // removed. It cannot show that testng-asserts exports no OSGi package (#3643).
    newArchives.from(mergedJarFile, testngAssertsJar)
    newClasspath.from(mergedJarFile, externalDependencies)

    // Every class of both jars is compared, internal and non-exported packages included, so a
    // package nobody exports is not skipped silently. The summary flags the rows whose package
    // either side exports through OSGi (7.12.0 exported org.testng.asserts, which now ships in
    // testng-asserts, so the union is needed).
    val oldPackages = baselineJar.elements.map { jars -> jars.flatMap { exportedPackages(it.asFile) } }
    val newPackages = mergedJarFile.map { exportedPackages(it.asFile) }
    configureApiCompatibilityGate(
        blocking = blocking,
        packages = provider { emptyList() },
        reportDirectory = layout.buildDirectory.dir("reports/japicmp"),
        osgiExportedPackages = oldPackages.zip(newPackages) { old, new -> (old + new).distinct().sorted() },
    )

    // A local copy: the lambda would otherwise capture this script, which the configuration cache
    // cannot serialize.
    val skipped = skip
    onlyIf("skipApiCompatibility is false") { !skipped }
}

tasks.named("check") {
    dependsOn(japicmp)
}
