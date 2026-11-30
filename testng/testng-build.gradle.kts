plugins {
    id("testng.published-java-library")
    id("testng.merge-feature-jars")
    id("testng.api-compatibility")
}

description = "Testing framework for Java"

// Compile these consumers against the released API, then run their bytecode with the merged jar.
// The same release japicmp compares the published jar with (testng.api-compatibility).
val compatibilityTest = sourceSets.create("compatibilityTest") {
    // Gradle 9 resolves this module's own coordinates as a self-dependency, regardless of version.
    compileClasspath = rootProject.configurations.detachedConfiguration(
        rootProject.dependencies.create("org.testng:testng:${buildParameters.apiBaselineVersion}"),
    ).apply { isTransitive = false }
}

dependencies {
    testImplementation(compatibilityTest.output)
    testRuntimeOnly("org.yaml:snakeyaml:2.6")
}

java {
    // The features would be merged into testng.jar as follows:
    // org.testng dependencies would be included to the jar
    // third-party dependencies would be left as regular dependencies
    optionalFeatures {
        shadedDependenciesFilter.set {
            it.owner.let { id -> id is ProjectComponentIdentifier && id.build.buildPath == ":" }
        }

        create("guice") {
            api(platform("com.google.inject:guice-bom:6.0.0"))
            api("com.google.inject:guice")
        }
        // The module is part of the feature, not just its dependency: its classes are shaded into
        // testng.jar like any other TestNG module, while snakeyaml stays an optional dependency of
        // the published pom.
        create("yaml") {
            implementation(projects.testngYaml)
        }
    }
}

dependencies {
    // Note: it is enough to mention key projects here, and testng transitives
    // would be selected automatically
    shadedDependencyElements("org.testng:testng-asserts:1.0.0")
    shadedDependencyElements(projects.testngCore)
    // Brings testng-cli as well, so that `java -cp testng.jar org.testng.TestNG` keeps working
    shadedDependencyElements(projects.testngJcommander)
}

tasks.mergedJar {
    // No two modules declare the same service today; this future-proofs the merge if they ever do
    mergeServiceFiles()
    manifest {
        // providers.gradleProperty does not work
        // see https://github.com/gradle/gradle/issues/14972
        val name = rootProject.property("project.name").toString()
        val vendor = rootProject.property("project.vendor.name").toString()
        attributes(
            // Java 9 module name
            "Automatic-Module-Name" to project.group,

            // BND Plugin instructions (for OSGi)
            "Bundle-ManifestVersion" to 2,
            "Bundle-Name" to name,
            "Bundle-SymbolicName" to project.group,
            "Bundle-Vendor" to vendor,
            // See http://docs.osgi.org/specification/osgi.core/7.0.0/framework.module.html#i2654895
            "Bundle-License" to "Apache-2.0",
            "Bundle-Description" to project.description.orEmpty(),
            "Bundle-Version" to project.version.toString().removeSuffix("-SNAPSHOT"),
            //TestNG loads classes "by name" from configuration files, this allows to load such classes without need to know the exact package name
            "DynamicImport-Package" to "*",
            "Import-Package" to """
                com.beust.jcommander;version="2.0",
                org.slf4j;version="2.0",
                com.google.inject;version="1.4";resolution:=optional,
                org.yaml.snakeyaml;version="2.0";resolution:=optional,
                org.yaml.snakeyaml.nodes;version="2.0";resolution:=optional,
                org.yaml.snakeyaml.constructor;version="2.0";resolution:=optional
            """.trimIndent().replace("\n", ""),
            "Export-Package" to """
                org.testng
                org.testng.annotations
                org.testng.cli
                org.testng.cli.jcommander
                org.testng.collections
                org.testng.internal
                org.testng.internal.annotations
                org.testng.internal.collections
                org.testng.internal.invokers
                org.testng.internal.invokers.objects
                org.testng.internal.objects
                org.testng.internal.objects.pojo
                org.testng.internal.reflect
                org.testng.internal.thread
                org.testng.internal.thread.graph
                org.testng.log
                org.testng.log4testng
                org.testng.reporters
                org.testng.reporters.jq
                org.testng.reporters.util
                org.testng.thread
                org.testng.util
                org.testng.xml
                org.testng.xml.internal
            """.trimIndent().replace("\n", ",")
        )
    }
}

// The published pom is assembled from feature variants and a shaded jar, so a wiring mistake
// silently changes what consumers resolve. Pin the expected set rather than re-checking by hand.
// Versions are ignored on purpose: dependency bumps should not require touching this list.
val verifyPublishedPomDependencies = tasks.register("verifyPublishedPomDependencies") {
    description = "Verifies the published pom declares exactly the expected dependencies"
    group = LifecycleBasePlugin.VERIFICATION_GROUP

    val pomFile = tasks.named<GenerateMavenPom>("generatePomFileForMavenPublication")
        .map { it.destination }
    inputs.file(pomFile)

    val expected = listOf(
        "com.google.inject:guice scope=compile optional=true",
        "org.jcommander:jcommander scope=compile optional=false",
        "org.jspecify:jspecify scope=compile optional=false",
        "org.slf4j:slf4j-api scope=compile optional=false",
        "org.testng:testng-asserts scope=compile optional=false",
        "org.yaml:snakeyaml scope=runtime optional=true",
    ).sorted()

    doLast {
        val pom = groovy.xml.XmlParser().parse(pomFile.get())
        // Only the project-level <dependencies>, not the ones under <dependencyManagement>
        val dependencies = (pom.get("dependencies") as groovy.util.NodeList)
            .filterIsInstance<groovy.util.Node>()
            .flatMap { (it.get("dependency") as groovy.util.NodeList).filterIsInstance<groovy.util.Node>() }

        fun groovy.util.Node.childText(tag: String): String? =
            (get(tag) as groovy.util.NodeList).filterIsInstance<groovy.util.Node>()
                .firstOrNull()?.text()?.trim()

        val actual = dependencies.map {
            "${it.childText("groupId")}:${it.childText("artifactId")}" +
                " scope=${it.childText("scope") ?: "compile"}" +
                " optional=${it.childText("optional") ?: "false"}"
        }.sorted()

        if (actual != expected) {
            throw GradleException(
                "Published pom dependencies changed.\n" +
                    "Expected:\n  ${expected.joinToString("\n  ")}\n" +
                    "Actual:\n  ${actual.joinToString("\n  ")}\n" +
                    "Update the expected list in testng-build.gradle.kts if this is intended."
            )
        }
    }
}

tasks.check {
    dependsOn(verifyPublishedPomDependencies)
}
