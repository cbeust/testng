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
// Blocking by default: any incompatibility left unexcluded fails the task.
// -PfailOnApiCompatibility=false only reports; -PskipApiCompatibility=true skips the task.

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
        // A change on the class itself is accepted by its change type, after japicmp runs. A
        // classExcludes entry would hide every later break in the class.
        acceptedClassChanges = mapOf(
            // #3420: final value types, recorded in CHANGELOG.md.
            "org.testng.internal.collections.Pair" to "CLASS_NOW_NOT_EXTENDABLE",
            "org.testng.internal.IObject\$IdentifiableObject" to "CLASS_NOW_NOT_EXTENDABLE",
            "org.testng.internal.KeyAwareAutoCloseableLock\$AutoReleasable" to "CLASS_NOW_NOT_EXTENDABLE",
        ),
    )

    // Accepted breaks, one entry per element, never a package or a change type, so anything else
    // still fails the check. Each comment names the PR that made the change. Internal packages
    // exported through OSGi may break when the break is recorded under "Possible backward
    // incompatible changes" in CHANGELOG.md.
    methodExcludes.addAll(
        // #3439: priority() has a default (0), so no source using the annotations breaks.
        "org.testng.annotations.AfterClass#priority()",
        "org.testng.annotations.AfterGroups#priority()",
        "org.testng.annotations.AfterMethod#priority()",
        "org.testng.annotations.AfterSuite#priority()",
        "org.testng.annotations.AfterTest#priority()",
        "org.testng.annotations.BeforeClass#priority()",
        "org.testng.annotations.BeforeGroups#priority()",
        "org.testng.annotations.BeforeMethod#priority()",
        "org.testng.annotations.BeforeSuite#priority()",
        "org.testng.annotations.BeforeTest#priority()",
        // #3345: lazy() has a default (Lazy.UNSET), so no source using @Factory breaks.
        "org.testng.annotations.Factory#lazy()",
        // #3452: the jq panels' getContent is final, recorded in CHANGELOG.md.
        "org.testng.reporters.jq.BaseMultiSuitePanel#getContent(org.testng.ISuite, org.testng.reporters.XMLStringBuffer)",
        "org.testng.reporters.jq.ChronologicalPanel#getContent(org.testng.ISuite, org.testng.reporters.XMLStringBuffer)",
        "org.testng.reporters.jq.GroupPanel#getContent(org.testng.ISuite, org.testng.reporters.XMLStringBuffer)",
        "org.testng.reporters.jq.IgnoredMethodsPanel#getContent(org.testng.ISuite, org.testng.reporters.XMLStringBuffer)",
        "org.testng.reporters.jq.ReporterPanel#getContent(org.testng.ISuite, org.testng.reporters.XMLStringBuffer)",
        "org.testng.reporters.jq.TestNgXmlPanel#getContent(org.testng.ISuite, org.testng.reporters.XMLStringBuffer)",
        "org.testng.reporters.jq.TestPanel#getContent(org.testng.ISuite, org.testng.reporters.XMLStringBuffer)",
        "org.testng.reporters.jq.TimesPanel#getContent(org.testng.ISuite, org.testng.reporters.XMLStringBuffer)",
        // #3404: a TestResult needs its method, recorded in CHANGELOG.md.
        "org.testng.internal.TestResult#newEmptyTestResult()",
        "org.testng.internal.TestResult#newTestResult(java.lang.Object[], int)",
        "org.testng.internal.TestResult#newTestResultFrom(org.testng.internal.TestResult, org.testng.ITestNGMethod, org.testng.ITestContext, long)",
        "org.testng.internal.TestResult#setMethod(org.testng.ITestNGMethod)",
        // #3424: the IObject hash-code methods are renamed, recorded in CHANGELOG.md.
        "org.testng.internal.IObject#getInstanceHashCodes()",
        "org.testng.internal.IObject#getObjectHashCodes()",
        "org.testng.internal.IObject#instanceHashCodes(java.lang.Object)",
        // #3459: parameter resolvers reach the Invoker, recorded in CHANGELOG.md.
        "org.testng.internal.invokers.Invoker#Invoker(org.testng.internal.IConfiguration, org.testng.ITestContext, org.testng.internal.ITestResultNotifier, org.testng.SuiteRunState, boolean, java.util.Collection, java.util.List, org.testng.DataProviderHolder, org.testng.IConfigurationListener, org.testng.ISuiteRunnerListener)",
        "org.testng.internal.invokers.ITestInvoker#failRowThatDoesNotFit(org.testng.ITestNGMethod, java.lang.Object[], org.testng.TestNGException)",
        "org.testng.internal.invokers.ITestInvoker#getParameterResolvers()",
        // #3115 (GITHUB-3111): the factory instance leaves ParameterInfo, recorded in CHANGELOG.md.
        "org.testng.internal.ParameterInfo#ParameterInfo(java.lang.Object, int, java.lang.Object[])",
        // #3383 (GITHUB-3378): ReflectionRecipes.lenientMatch is removed, recorded in CHANGELOG.md.
        "org.testng.internal.reflect.ReflectionRecipes#lenientMatch(java.lang.reflect.Parameter[], java.lang.Object[])",
        "org.testng.internal.reflect.ReflectionRecipes#lenientMatch(java.lang.Class[], java.lang.Object[])",
        // #3438: ClassInfoMap.put(Class, XmlClass) is removed, recorded in CHANGELOG.md.
        "org.testng.internal.ClassInfoMap#put(java.lang.Class, org.testng.xml.XmlClass)",
        // #3399: IInstanceIdentity.isIdentityAware is removed, recorded in CHANGELOG.md.
        "org.testng.internal.IInstanceIdentity#isIdentityAware(java.lang.Object[])",
        // #3453: IConfigInvoker tracks a failure mark, recorded in CHANGELOG.md.
        "org.testng.internal.invokers.IConfigInvoker#currentFailureMark()",
        "org.testng.internal.invokers.IConfigInvoker#hasConfigurationFailureFor(org.testng.ITestNGMethod, org.testng.ITestNGMethod, java.lang.String[], org.testng.IClass, java.lang.Object)",
        "org.testng.internal.invokers.IConfigInvoker#hasConfigurationFailureFor(org.testng.ITestNGMethod, org.testng.ITestNGMethod, java.lang.String[], org.testng.IClass, java.lang.Object, long)",
        // #3289: ITestInvoker.getConfiguration() is added, recorded in CHANGELOG.md.
        "org.testng.internal.invokers.ITestInvoker#getConfiguration()",
        // #3408: ITestInvoker.registerSkippedTestResult takes the parameters, recorded in CHANGELOG.md.
        "org.testng.internal.invokers.ITestInvoker#registerSkippedTestResult(org.testng.ITestNGMethod, long, java.lang.Throwable, java.lang.Object[])",
        // #3411: the data-provider worker is reshaped, recorded in CHANGELOG.md.
        "org.testng.internal.invokers.TestMethodWithDataProviderMethodWorker#TestMethodWithDataProviderMethodWorker(org.testng.internal.invokers.ITestInvoker, org.testng.ITestNGMethod, int, java.lang.Object[], java.lang.Object, java.util.Map, org.testng.ITestClass, org.testng.ITestNGMethod[], org.testng.ITestNGMethod[], org.testng.internal.ConfigurationGroupMethods, org.testng.ITestContext, boolean, int, int, org.testng.internal.ITestResultNotifier)",
        "org.testng.internal.invokers.TestMethodWithDataProviderMethodWorker#getInvocationCount()",
        // #3293: MethodInvocationHelper.invokeDataProvider returns a CloseableIterator, recorded in
        // CHANGELOG.md.
        "org.testng.internal.invokers.MethodInvocationHelper#invokeDataProvider(java.lang.Object, java.lang.reflect.Method, org.testng.ITestNGMethod, org.testng.ITestContext, java.lang.Object, org.testng.internal.annotations.IAnnotationFinder)",
        // #3345: ITestClassConfigInfo looks instances up by UUID, recorded in CHANGELOG.md.
        "org.testng.internal.ITestClassConfigInfo#getInstanceAfterClassMethods(java.lang.Object)",
        "org.testng.internal.ITestClassConfigInfo#getInstanceAfterClassMethods(java.util.UUID)",
        "org.testng.internal.ITestClassConfigInfo#getInstanceBeforeClassMethods(java.lang.Object)",
        "org.testng.internal.ITestClassConfigInfo#getInstanceBeforeClassMethods(java.util.UUID)",
        // #3374: DetailedAttributes is immutable, recorded in CHANGELOG.md.
        "org.testng.internal.objects.pojo.DetailedAttributes#DetailedAttributes()",
        "org.testng.internal.objects.pojo.DetailedAttributes#setClasses(java.util.Map)",
        "org.testng.internal.objects.pojo.DetailedAttributes#setCreate(boolean)",
        "org.testng.internal.objects.pojo.DetailedAttributes#setDeclaringClass(java.lang.Class)",
        "org.testng.internal.objects.pojo.DetailedAttributes#setErrorMsgPrefix(java.lang.String)",
        "org.testng.internal.objects.pojo.DetailedAttributes#setFinder(org.testng.internal.annotations.IAnnotationFinder)",
        "org.testng.internal.objects.pojo.DetailedAttributes#setXmlTest(org.testng.xml.XmlTest)",
    )

    fieldExcludes.addAll(
        // #3689 (GITHUB-3676): MethodInstance.SORT_BY_INDEX is removed, recorded in CHANGELOG.md.
        "org.testng.internal.MethodInstance#SORT_BY_INDEX",
    )

    // A local copy: the lambda would otherwise capture this script, which the configuration cache
    // cannot serialize.
    val skipped = skip
    onlyIf("skipApiCompatibility is false") { !skipped }
}

tasks.named("check") {
    dependsOn(japicmp)
}
