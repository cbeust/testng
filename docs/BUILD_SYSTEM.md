# TestNG Build System Documentation

This document explains how TestNG's Gradle build system works, including the use of Java toolchains, build parameters, and publishing configuration.

## Table of Contents

1. [Overview](#overview)
2. [Java Version Requirements](#java-version-requirements)
3. [Build Parameters](#build-parameters)
4. [Gradle Toolchains](#gradle-toolchains)
5. [Build Logic Plugins](#build-logic-plugins)
6. [Publishing to Maven Central](#publishing-to-maven-central)
7. [CI/CD Workflows](#cicd-workflows)
8. [Common Build Commands](#common-build-commands)

## Overview

TestNG uses a sophisticated Gradle build system with:
- **Composite builds** for build logic organization
- **Gradle toolchains** for multi-version Java support
- **Build parameters** for flexible configuration
- **Convention plugins** for consistent project setup

### Project Structure

```
testng/
├── build-logic/              # Composite build for build logic
│   ├── build-parameters/     # Defines build parameters
│   ├── basics/               # Basic utilities and toolchain config
│   ├── jvm/                  # Java/Kotlin compilation plugins
│   ├── code-quality/         # Testing and quality plugins
│   └── publishing/           # Maven publishing and signing
├── testng-core/              # Core TestNG implementation
├── testng-api/               # Public API
├── testng/                   # Main distribution (merged jar)
└── [other modules]/
```

## Java Version Requirements

TestNG's build uses **three different Java versions** for different purposes:

| Purpose | Java Version | Configured By | Why? |
|---------|--------------|---------------|------|
| **Running Gradle** | Java 25 | Default JDK on system | Latest LTS, runs Gradle 9, required by nmcp plugin (needs 17+) |
| **Compiling Code** | Java 25 | `jdkBuildVersion=25` | Latest LTS toolchain for compilation |
| **Target Bytecode** | Java 11 | `targetJavaVersion=11` | TestNG artifacts are Java 11 compatible |
| **Running Tests** | Java 11/17/21/25/26, plus 27/28 (EA) | `jdkTestVersion=X` | Verify compatibility across Java versions |

### Why Java 25 is Used for ALL Builds

* Gradle 9 runs on JDK 25.
* The `com.gradleup.nmcp.aggregation` plugin (used for Maven Central publishing) requires Java 17+.
* We use Java 25 (latest LTS) for modern tooling and features.
* This plugin is applied in the root `build.gradle.kts`, which means it's loaded during Gradle's configuration phase for **every** build command, not just publishing tasks.

**Result:** You must use Java 25 to run any Gradle command, including `./gradlew build`, `./gradlew test`, etc.

## Build Parameters

Build parameters are defined in `build-logic/build-parameters/build.gradle.kts` using the `org.gradlex.build-parameters` plugin.

### Key Build Parameters

```bash
# Java Versions
-PjdkBuildVersion=25          # JDK version for building (default: 25)
-PtargetJavaVersion=11        # Target bytecode version (default: 11)
-PjdkTestVersion=11           # JDK version for running tests (default: buildJdk)

# Publishing
-Prelease=true                # Create release version (no -SNAPSHOT)
-PcentralPortal.publishingType=AUTOMATIC  # Auto-release to Maven Central

# Signing
-Psigning.pgp.enabled=AUTO    # Enable PGP signing for releases

# Code Quality
-PskipAutostyle=true          # Skip code formatting checks
-PskipErrorProne=true         # Skip Error Prone checks
-PskipModernizer=true         # Skip the Modernizer audit
-PfailOnModernizer=true       # Fail the modernizer task on violations (default: false)
-PskipApiCompatibility=true   # Skip the japicmp API compatibility check
-PfailOnApiCompatibility=false # Only report API incompatibilities (default: true, fail)
-PapiBaselineVersion=7.12.0   # Release the API is compared with (default: 7.12.0)
```

### Viewing All Parameters

```bash
./gradlew parameters
```

## Gradle Toolchains

Gradle toolchains allow using different Java versions for different tasks, even though Gradle itself runs with one Java version.

### How Toolchains Work

```
┌────────────────────────────────────────────────────────┐
│ Gradle Process (runs with Java 25)                     │
│                                                        │
│  ┌──────────────────────────────────────────┐          │
│  │ Task: compileJava                        │          │
│  │ Toolchain: Java 25 (jdkBuildVersion)     │          │
│  │ Output: Java 11 bytecode (--release=11)  │          │
│  └──────────────────────────────────────────┘          │
│                                                        │
│  ┌──────────────────────────────────────────┐          │
│  │ Task: test                               │          │
│  │ Toolchain: Java 11 (jdkTestVersion)      │          │
│  │ Spawns: New JVM process with Java 11     │          │
│  └──────────────────────────────────────────┘          │
│                                                        │
└────────────────────────────────────────────────────────┘
```

### Toolchain Configuration

The toolchain configuration is in `build-logic/jvm/src/main/kotlin/testng.java.gradle.kts`:

```kotlin
java {
    toolchain {
        configureToolchain(buildParameters.buildJdk)  // Uses jdkBuildVersion
    }
}

tasks.configureEach<JavaCompile> {
    options.release.set(buildParameters.targetJavaVersion)  // Targets Java 11
}

tasks.configureEach<Test> {
    buildParameters.testJdk?.let {
        javaLauncher.convention(javaToolchains.launcherFor(it))  // Uses jdkTestVersion
    }
}
```

### What This Means

- **Gradle runs with:** The default Java on your system (must be 25)
- **Code compiles with:** Java 25 toolchain (via `jdkBuildVersion`)
- **Code targets:** Java 11 bytecode (via `targetJavaVersion` and `--release=11`)
- **Tests run with:** Configurable Java version (via `jdkTestVersion`)

## Build Logic Plugins

TestNG uses convention plugins organized in the `build-logic` composite build.

### Plugin Hierarchy

```
testng.java-library (most projects use this)
├── testng.java
│   ├── java-base
│   ├── testng.versioning
│   ├── testng.style
│   └── testng.repositories
└── testng.testing
    └── java-library

testng.published-java-library (for published modules)
├── testng.java-library
└── testng.maven-publish
    └── maven-publish

testng.writing-style (root project only)
└── build-logic.build-params
```

### Key Plugins

#### `testng.java.gradle.kts`
Configures Java compilation with toolchains:

- Sets build toolchain to `jdkBuildVersion`
- Configures `--release` flag for target compatibility
- Configures JavaExec tasks to use test toolchain

#### `testng.testing.gradle.kts`
Configures test execution:

- Applies TestNG test framework
- Sets test toolchain to `jdkTestVersion`
- Passes system properties to tests
- Configures test JVM arguments

#### `testng.maven-publish.gradle.kts`
Configures Maven publishing:

- Sets up Maven publications
- Configures POM metadata
- Configures snapshot repository for Central Snapshots

#### `testng.signing.gradle.kts`
Configures PGP signing:

- Signs artifacts for release builds
- Uses in-memory PGP keys from environment variables
- Only signs when `release=true` and `signing.pgp.enabled=AUTO`

## Publishing to Maven Central

TestNG uses the new **Maven Central Portal API** (replacing the legacy OSSRH system).

### Publishing Architecture

```
┌───────────────────────────────────────────────-──────────┐
│ Root Project (build.gradle.kts)                          │
│                                                          │
│  plugins {                                               │
│      id("com.gradleup.nmcp.aggregation") version "1.4.1" │
│  }                                                       │
│                                                          │
│  nmcpAggregation {                                       │
│      centralPortal {                                     │
│          username = CENTRAL_PORTAL_USERNAME              │
│          password = CENTRAL_PORTAL_PASSWORD              │
│          publishingType = AUTOMATIC or USER_MANAGED      │
│      }                                                   │
│      publishAllProjectsProbablyBreakingProjectIsolation()│
│  }                                                       │
└────────────────────────────────────────────────────────-─┘
                          │
                          │ Aggregates publications from:
                          ▼
┌─────────────────────────────────────────────────────────┐
│ Subprojects (testng, testng-core, testng-api, etc.)     │
│                                                         │
│  plugins {                                              │
│      id("testng.published-java-library")                │
│  }                                                      │
│                                                         │
│  publishing {                                           │
│      publications {                                     │
│          create<MavenPublication>("maven") { ... }      │
│      }                                                  │
│  }                                                      │
└─────────────────────────────────────────────────────────┘
```

### Publishing Tasks

```bash
# Publish release to Maven Central Portal
./gradlew publishAggregationToCentralPortal \
  -Prelease=true \
  -PcentralPortal.publishingType=AUTOMATIC

# Publish snapshot to Central Snapshots repository
./gradlew publishAllPublicationsToCentralSnapshotsRepository
```

### Environment Variables Required

```bash
# Maven Central Portal credentials
export CENTRAL_PORTAL_USERNAME="your-token-username"
export CENTRAL_PORTAL_PASSWORD="your-token-password"

# PGP signing (for releases)
export SIGNING_PGP_PRIVATE_KEY="-----BEGIN PGP PRIVATE KEY BLOCK-----..."
export SIGNING_PGP_PASSPHRASE="your-passphrase"
```

### Publishing Types

- **AUTOMATIC**: Artifacts are automatically published to Maven Central after validation
- **USER_MANAGED**: Artifacts are staged in the portal; you manually publish from https://central.sonatype.com/publishing

## CI/CD Workflows

TestNG uses GitHub Actions for continuous integration and publishing.

### Test Workflow (`.github/workflows/test.yml`)

The test workflow uses a matrix strategy to test across multiple Java versions, operating systems, and configurations.

#### Matrix Configuration

The matrix is generated by `.github/workflows/matrix.mjs`:

- **Java versions**: 11, 17, 21, 25, 26, plus 27 and 28 (EA)
- **Java distributions**: Corretto, Liberica, Microsoft, Oracle, Temurin, Zulu
- **Operating systems**: Ubuntu, Windows, macOS
- **Timezones**: America/New_York, Pacific/Chatham, UTC
- **Locales**: de_DE, fr_FR, ru_RU, tr_TR

#### How Multi-Version Testing Works

For each matrix job (e.g., testing Java 11):

```yaml
- name: Set up Java ${{ matrix.non_ea_java_version }} (test) and 25 (Gradle + build)
  uses: actions/setup-java@v5
  with:
    java-version: |
      ${{ matrix.non_ea_java_version }}  # e.g., 11
      25                                  # Always install Java 25
    distribution: ${{ matrix.java_distribution }}
```

**Key points:**

1. **Two Java versions are installed**: The matrix version (e.g., 11) AND Java 25
2. **Java 25 is listed last**, so it becomes the default
3. **Gradle runs with Java 25** (latest LTS)
4. **Tests run with the matrix version** (via `-PjdkTestVersion=11`)

```yaml
- name: Test
  uses: burrunan/gradle-cache-action@v2
  with:
    arguments: build
    properties: |
      jdkBuildVersion=25              # Compile with Java 25
      jdkTestVersion=${{ matrix.java_version }}  # Test with matrix version
```

### Publish Workflow (`.github/workflows/publish-maven-central.yml`)

Manually triggered workflow for publishing releases:

```yaml
- name: Set up JDK 25
  uses: actions/setup-java@v5
  with:
    distribution: 'temurin'
    java-version: 25  # Latest LTS

- name: Publish to Central Portal
  run: |
    ./gradlew publishAggregationToCentralPortal \
      -Prelease=true \
      -PcentralPortal.publishingType=${{ github.event.inputs.publishing_type }}
```

### Snapshot Workflow (`.github/workflows/publish-snapshot.yml`)

Automatically publishes snapshots on every push to master:

```yaml
- name: Publish Snapshot to Central
  run: |
    ./gradlew publishAllPublicationsToCentralSnapshotsRepository \
      -Prelease=false
```

## Common Build Commands

### Building

```bash
# Build everything
./gradlew build

# Build without tests. Note this also skips compiling them, so it is a smoke
# check, not a substitute for `./gradlew build`.
./gradlew build -x test

# Build with specific Java version for tests
./gradlew build -PjdkTestVersion=11

# Clean build
./gradlew clean build
```

### Testing

```bash
# Run all tests
./gradlew test

# Run tests with Java 11
./gradlew test -PjdkTestVersion=11

# Run specific test class
./gradlew :testng-core:test --tests "test.SimpleBaseTest"

# Run tests with extra JVM args
./gradlew test -Ptestng.test.extra.jvmargs="-Xmx2g -XX:+HeapDumpOnOutOfMemoryError"
```

### Publishing

```bash
# Publish to local Maven repository
./gradlew publishToMavenLocal

# Publish snapshot to Central Snapshots
./gradlew publishAllPublicationsToCentralSnapshotsRepository

# Publish release to Maven Central (automatic)
./gradlew publishAggregationToCentralPortal \
  -Prelease=true \
  -PcentralPortal.publishingType=AUTOMATIC

# Publish release to Maven Central (manual approval)
./gradlew publishAggregationToCentralPortal \
  -Prelease=true \
  -PcentralPortal.publishingType=USER_MANAGED
```

### Code Quality

```bash
# Run code formatting checks
./gradlew autostyleCheck

# Apply code formatting
./gradlew autostyleApply

# Skip code quality checks
./gradlew build -PskipAutostyle=true -PskipErrorProne=true

# List legacy API usages in production classes
./gradlew --no-parallel modernizer --rerun

# Compare the published jar's API with the last release
./gradlew :testng:japicmp
```

The `modernizer` task runs [Gradle Modernizer](https://github.com/andygoossens/gradle-modernizer-plugin).
It reads the compiled production classes of each Java module. It reports calls to old APIs that
have a better replacement, such as `new Vector<>()`. It checks against `targetJavaVersion`, not the
build JDK. So it does not suggest an API that the target version does not have. The task leaves out
test classes and the test harness modules (`testng-test-kit`, `testng-test-osgi`). `check` depends
on the task, so CI runs it.

The task runs in audit mode. It logs each violation as a warning on the console. The warning gives
the source file, the line and the suggested replacement. The build continues.
`build/reports/modernizer/report.txt` holds only the count. A run that Gradle takes from the cache
prints no warnings. `--rerun` makes Gradle run each `modernizer` task again.

Use `-PfailOnModernizer=true` to make a violation fail the build. Use `--no-parallel` to keep the
warnings of different modules apart.

`:testng:japicmp` (part of `check`) compares the jar consumers get, the merged jar, with the
release named by `apiBaselineVersion`, using japicmp. It covers public and protected members of
every class of both jars, internal and non-exported packages included. The new side also compares
the `org.testng:testng-asserts` jar the build resolves: the assertion classes (`org.testng.Assert`,
`AssertJUnit`, `FileAssert`, `org.testng.asserts`, `org.testng.internal.junit`) moved there in
#3287, and the published pom depends on it at compile scope, so consumers still get them. A break
in a future testng-asserts release therefore fails this check, but the check cannot see that
testng-asserts exports no OSGi package (#3643). Each side carries its own
dependencies, optional features included. Missing classes are not ignored, but japicmp only loads
a class from the classpath when a compared class needs it (a superclass or an interface), so a
missing dependency fails the task only then: dropping one that no compared class extends leaves it
green. The reports are `testng/build/reports/japicmp/index.html`, `report.md` and `report.xml`;
the first two list binary and source incompatibilities in separate sections, with an
`OSGi-exported` column that says whether the row's package is in the `Export-Package` header of
either jar. Either kind fails the task; `-PfailOnApiCompatibility=false` only reports them.
In that mode, the task prints its warning only when it runs. A run that Gradle takes from the
cache prints nothing, but the reports still list the incompatibilities. Add `--rerun` to see the
warning again: `./gradlew :testng:japicmp -PfailOnApiCompatibility=false --rerun`.
`check` runs it, so every `build` job of the CI matrix does too; the `rewrite` job also runs
it on its own and uploads the reports as the `japicmp-report` artifact.
`testng.api-compatibility.gradle.kts` lists the accepted breaks, each with a comment naming its
PR. A break on a member is excluded one member at a time. A break on a class itself is accepted by
its change type, for example `CLASS_NOW_NOT_EXTENDABLE`, so the gate still checks the members of
that class. No package and no change type is excluded as a whole. A break in an `org.testng.internal*` package exported through OSGi may be
accepted when `CHANGELOG.md` records it under *Possible backward incompatible changes*.
`compatibilityTest` compiles against the same `apiBaselineVersion`. The gate settings are in
`build-logic/code-quality/src/main/kotlin/buildlogic/ApiCompatibility.kt`, the wiring in
`testng.api-compatibility.gradle.kts` next to it.

### Viewing Configuration

```bash
# View all build parameters
./gradlew parameters

# View project dependencies
./gradlew :testng-core:dependencies

# View task dependencies
./gradlew :testng-core:test --dry-run
```

## Troubleshooting

### "Nmcp requires Java 17+"

**Problem:** You're running Gradle with Java 11 or earlier.

**Solution:** Use Java 25 to run Gradle:

```bash
# Check your Java version
java -version

# If using mise (recommended)
mise use java@temurin-25

# If using SDKMAN
sdk use java 25.0.3-tem

# If using jenv
jenv local 25
```

### "Could not find matching toolchain"

**Problem:** Gradle can't find the requested Java version.

**Solution:** Install the required Java version or let Gradle auto-download:

```bash
# Enable auto-download in gradle.properties
org.gradle.java.installations.auto-download=true

# Or install manually and let Gradle detect it
sdk install java 11.0.12-tem
```

### Tests fail with different Java version

**Problem:** Tests pass locally but fail in CI with a different Java version.

**Solution:** Test locally with the same Java version:

```bash
./gradlew test -PjdkTestVersion=11
```

## Additional Resources

- [Gradle Toolchains Documentation](https://docs.gradle.org/current/userguide/toolchains.html)
- [Maven Central Portal Documentation](https://central.sonatype.org/publish/publish-portal-gradle/)
- [Nmcp Plugin Documentation](https://gradleup.github.io/nmcp/)
- [Build Parameters Plugin](https://github.com/gradlex-org/build-parameters)



