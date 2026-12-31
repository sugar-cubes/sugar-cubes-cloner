# Contributing

## Commit messages

Commit messages follow [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/):

```
<type>(<scope>)!: <description>

<body>

<footer>
```

- The subject line is at most 72 characters long.
- The description is in the imperative mood ("add", not "added" or "adds"), starts with a lowercase letter (unless it
  starts with an identifier) and has no period at the end.
- The scope is optional, see the list below.
- `!` after the type or the scope marks a breaking change; the body or a `BREAKING CHANGE:` footer explains what
  changes for the users.
- The body is optional, wrapped at 72 characters, and tells why the change is made, not how.

### Types

| Type       | Changes                                                       | In the changelog |
|------------|---------------------------------------------------------------|------------------|
| `feat`     | new behavior of the library or the tools                      | Added, Changed   |
| `fix`      | fixed behavior                                                | Fixed            |
| `perf`     | faster or smaller, the same behavior                          | Changed          |
| `refactor` | code structure, the same behavior                             | no               |
| `test`     | tests and benchmarks                                          | no               |
| `docs`     | documentation, Javadoc, the site                              | if notable       |
| `build`    | the build, dependencies, toolchains                           | if notable       |
| `ci`       | GitHub Actions workflows                                      | no               |
| `chore`    | other changes which affect neither the code nor the build     | no               |
| `style`    | formatting                                                    | no               |
| `revert`   | reverts a commit, the body names the reverted commit          | if released      |

### Scopes

| Scope        | Part of the project                                                                  |
|--------------|--------------------------------------------------------------------------------------|
| `api`        | the exported packages `io.github.sugarcubes.cloner` and `io.github.sugarcubes.cloner.spi` |
| `engine`     | copying: contexts, slots, copiers, policies                                          |
| `toolset`    | low-level mechanisms: allocation, field access, reflection, `Unsafe`, module opening |
| `platform`   | JDK specific parts and the multi-release jar                                         |
| `generation` | generated copiers                                                                    |
| `agent`      | the Java agent                                                                       |
| `tools`      | the module `sugar-cubes-cloner-tools`: annotation processor, Maven and Gradle plugins |
| `bench`      | JMH benchmarks                                                                       |
| `site`       | the documentation site                                                               |

### Examples

```
feat(toolset): choose default mechanisms by the running JVM
fix(engine): store the value before the key in IdentitySlotMap
feat(api)!: rename Cloners.reflection() to defaults()
build: upgrade Gradle to 9.9.1
```

## Tests

`./gradlew build` runs all tests. Gradle runs on JDK 17, see
[gradle-daemon-jvm.properties](gradle/gradle-daemon-jvm.properties); the tests of a module run on the JDK of the module
and on JDK 17, see [Java versions](docs/src/markdown/java-versions.md#tested-versions); `-PtestJdk=21` runs them on
another JDK, `-PtestJdkVendor=ibm` on OpenJ9.

The modules `jdk8`, `jdk9`, `jdk15`, `jdk16` and `jdk24` are the layers of the multi-release jar. The task `test` of a
layer tests its classes with the classes of the older layers, the task `jarTest` runs the same tests against the
assembled jar, as the users load it: on JDK 17 (the layer `jdk24` on its own JDK) or on `-PtestJdk`. With `-PtestJdk`
the task `test` of a layer which the jar does not load on that JDK is skipped (the layer `jdk9` on JDK 17, for
example): `./gradlew test jarTest -PtestJdk=21` needs no exclusions.

The modules in `tests/` test the cloner and its build tools with the classes of other JVM languages, one module per
version of a language (`kotlin-1.9`, `scala-3.3`, `groovy-6`, ...); the sources shared by the versions of a language
are in `tests/<language>`. The tests of a module whose classes need a newer JDK than `-PtestJdk` are skipped. The
module `tests/agent` tests the agent which adds copy constructors when classes are loaded: on JDK 8 with ASM, on JDK
25 with the ClassFile API, and on JDK 17 with ASM in the class loader of the classes only.

The modules of the languages run their tests also with the agent, which gives their classes copy constructors when
they are loaded: `agentTest` on JDK 17 with ASM, `agentClassFileTest` on JDK 25 with the ClassFile API. The shared
test in `tests/language-agent` checks that the agent changes the classes which the build tools change. The classes of
the tests are in the packages `com.acme.*`: the agent never changes the classes of the packages of the cloner. The
module `tests/module-path` runs an application on the module path and in jlink images, with and without
`jdk.unsupported`, see [Dependencies](docs/src/markdown/dependencies.md#jdk-modules).

The builds which the tests run keep what they download in `.gradle/test-caches`, which `clean` does not delete: the
Gradle user home of the TestKit builds (Gradle distributions and plugins) and the local repository of Maven of the
functional tests. `--build-cache` (or `org.gradle.caching=true` in `~/.gradle/gradle.properties`) reuses the results
of tasks whose inputs have not changed; the version and the commit in the manifests of the jars do not count, so the
tests of unchanged modules are not run again after a commit.

`-PtestJvmArgs="--illegal-final-field-mutation=deny"` adds options to the JVM of the tests. `ValueClassesTest` of the
module `jdk24` runs only on a JVM with value classes, `-PtestJdk=28 -PtestJvmArgs=--enable-preview`. The tests of the
module `jdk16` without `--add-opens` (`noOpensTest`, `agentTest`) and with denied mechanisms (`unsafeDeniedTest`,
`finalMutationDeniedTest` and others) run in their own JVMs on fixed JDKs, see
[Java versions](docs/src/markdown/java-versions.md#tested-versions).

`RandomGraphTest` of the modules `jdk8`, `jdk9`, `jdk16` and `jdk24` clones random graphs with shared references and
cycles in every mode, with and without generated copiers, by several toolsets, and compares the clones with the
originals: the same values, new objects, the same shape. A failure names the graph (its seed) and the path to the
object. The graphs and the comparison are in the test fixtures of `jdk8`.

Its tests tagged `stress` run in the task `stressTest`, a part of `check`: large graphs cloned in the parallel mode on
executors of 1 to 16 threads and on the default one, and new cloners used by many threads at once, which create the
copiers concurrently. A clone which does not finish in a minute fails with the stacks of all threads. Each test runs
10 rounds, `-PstressRounds=1000` makes a long run, e.g. on a server.

The module `tests/sweeps` holds the programs of a review of the project, kept as they were written, each with a
`main` method: differential sweeps, which run the same operations on a clone and on its original and compare what
they tell (170 kinds of collections and maps with 7 kinds of elements, 390 uses of other types of the JDK, records),
and a stress test of random graphs with records, `Copyable` objects, custom copiers, lambdas, immutable collections
and cycles, cloned by eight cloners, with and without copy constructors. `SweepsTest` runs them for the toolsets and
the modes on JDK 17 and 25, and on the JDK of `-PtestJdk` in the job `jar-tests`, and fails on a difference or on an
object refused without being named in its list. To see a report, run a program itself, e.g.
`java -cp ... com.acme.sweeps.JdkTypesSweep defaults SEQUENTIAL`.

`JdkZooTest` of the module `jdk24` clones about 280 objects of the JDK (collections, concurrency, time, text, I/O, the
network, security, XML, foreign memory, AWT and Swing in the headless mode) in every mode, one by one and together in
one graph. Each object has its expected outcome: copied, shared or uncopyable; a copy is compared with the original by
`equals()` and checked by its behaviour, e.g. a copied iterator or random generator continues as the original does. The
build of the next JDK runs it too, so a change of the internals of the JDK which changes an outcome fails the build. A
new type of the JDK which the cloner copies, shares or rejects gets an entry there.

## Coverage

Every test task of the modules `jdk8`, `jdk9`, `jdk15`, `jdk16` and `jdk24` records its coverage by
[JaCoCo](https://www.jacoco.org/jacoco/), also the tests on other JDKs. `./gradlew coverageReport` runs the tests and
writes `build/reports/coverage`: a report of every module (`jdk8/index.html`, ...) by the tests of all modules, and the
covered lines and branches of the modules in `summary.md`. The reports are per module, as the modules for different
JDKs have classes with the same name. The CI shows the summary on the page of the build and keeps the reports as the
artifact `coverage`.

## Benchmarks

The [JMH](https://github.com/openjdk/jmh) benchmarks are in `jdk9/src/jmh`: `ClonersBenchmark` - the cloner against
serialization, Kryo, Fory and Cloning on three graphs, `ShapesBenchmark` - the same libraries on graphs of one shape
each (objects with primitive fields, a linked list, a tree, a hash map, arrays), `MechanismsBenchmark` - generated
copiers against copying by fields with every field access and allocation mechanism, `ParallelBenchmark` - the parallel
mode with the common pool and with fixed pools against the sequential mode. `./gradlew :jdk9:jmh` runs them on
JDK 25, `-PjmhJdk=21` on another JDK, `--jmhArgs="ClonersBenchmark -p sample=orders"` passes options to JMH; the
results are in `jdk9/build/results/jmh`. Run them on an idle machine, the numbers of
[Performance](docs/src/markdown/performance.md) are measured so. Differences of a few percent are within the noise of
one run: compare changes with more forks and iterations (`-f 3 -i 10`), `-prof gc` shows the bytes allocated per clone
and `-prof jfr` records a profile.

## Hot paths

The code run for every copied object, field or element of an array or a container is hot: a few nanoseconds there are
the time of the whole copy. The code run once per type in a copy (the copier of the type in `TypeTable`, the constants
of the class) is warm, the creation of copiers, once per type for the life of the provider, is cold.

The hot code is marked by `@HotPath` (package `io.github.sugarcubes.cloner.util`, not exported): methods and
constructors, or all instance methods of a type; the usages of the annotation are the map of the hot code. The lambdas
of the allocators of `allocation` cannot be marked, comments mark them. The main parts:

- the copy contexts: `AbstractCopyContext.copy`, `copyNow` and `doClone`, the creation of clones and the second phases,
  `copierOf` with `TypeTable` in the single-thread modes, `RegistrationContext` created for every object of a
  single-phase copier;
- the slots of the copied objects (`CloneSlot` and its subclasses) and their identity maps (`IdentitySlotMap`,
  `ConcurrentSlotMap`);
- the copiers: by fields (`FieldsCopier`, the generated subclasses of `GeneratedFieldsCopier`, whose code
  `CopierTemplate` emits), of arrays, values and containers, by `clone()` and by copy constructors
  (`CopyConstructors`);
- the mechanisms: the field adapters of `fields` and of the platforms, the bridges of `Unsafe`, the allocators, the
  models of containers and values of the platforms;
- `ReflectionCopierProvider.getCopier` in the parallel and the recursive modes and with an object policy.

The rules of the hot code:

- no helper objects: no capturing lambdas, varargs, streams, new instances of `Optional`, boxing; strings are
  concatenated and formatted on the paths of errors only, preferably in separate methods;
- small methods: HotSpot always inlines a method of at most 35 bytes of bytecode (`MaxInlineSize`), a hot one of at
  most 325 bytes (`FreqInlineSize`); a rare branch goes to a separate method;
- no new levels of calls: HotSpot inlines at most 9 levels on JDK 8 and 15 on JDK 14 and later (`MaxInlineLevel`), a
  helper called for every object may push a callee out of the inlined chain;
- no new receiver types at a call site: a call site with more than two of them (megamorphic) is not inlined;
- the library cannot ask the JVM to inline a method: `@ForceInline` of the JDK works for the classes of the JDK only,
  `-XX:CompileCommand=inline` is an option of the application.

[HotPathTest](jdk24/src/test/java/io/github/sugarcubes/cloner/HotPathTest.java) checks the marked code: the bytecode
of a method is at most 325 bytes, it calls no streams, creates no `Optional` and looks up nothing by the reflection.
The rest is checked by the benchmarks: a change of the hot code, also a refactoring which only moves it, is measured
before and after.

1. Build the jar of the benchmarks of the last commit and of the change: `git worktree add /tmp/cloner-base HEAD`,
   then `./gradlew :jdk9:jmhJar` there and in the working tree, the jar is `jdk9/build/libs/jdk9-*-jmh.jar`.
2. Run both jars by `java -jar` of JDK 25 with the options of the JVM which `./gradlew :jdk9:jmh` passes (the line
   `# VM options` of its output), alternately, with several forks, e.g. `'ShapesBenchmark\.sugarCubes' -f 3`. Runs
   by `./gradlew :jdk9:jmh` in two directories differ by their Gradle daemons and show spurious slow iterations.
3. Compare the benchmarks of the changed paths and the bytes allocated per clone (`-prof gc`): `ShapesBenchmark` has
   objects with primitive fields (copiers by fields), lists and trees (references), maps (containers which hash their
   keys), arrays of primitives and of objects; `ClonersBenchmark` has a business graph, the types of the JDK and a
   small graph (the cost of a call); `MechanismsBenchmark` the field access and allocation mechanisms;
   `ParallelBenchmark` the parallel mode: the tasks, the waits for objects copied by other threads (shared objects and
   cycles) and large graphs.

## Code checks

`check` runs the analyzers of the code on the main sources of the modules `jdk*` and `sugar-cubes-cloner-tools`; the
reports are in `build/reports` of the modules:

- [Checkstyle](https://checkstyle.org) (`checkstyleMain`): the code style and the Javadoc,
  [checkstyle.xml](config/checkstyle/checkstyle.xml);
- [PMD](https://pmd.github.io) (`pmdMain`): bugs, bad practices and problems of the design,
  [ruleset.xml](config/pmd/ruleset.xml);
- [Error Prone](https://errorprone.info) (`errorproneMain`): bug patterns found by the compiler. Error Prone runs in
  javac of JDK 21+, so the task compiles the sources once more by javac of JDK 25 against the API and the language of
  the JDK of the module, only to analyze them; a warning fails the build;
- the copy-paste detector of PMD (`cpdCheck` of the root project): duplicated code of 100 tokens and more, also
  between the modules, the report is `build/reports/cpd/cpd.txt`.

The rule set of PMD takes the categories bestpractices, design, errorprone, multithreading, performance and security
without the rules which contradict what the cloner does (Unsafe, reflection, the identity of objects, the types of the
JDK it copies), each excluded rule with the reason; the checks of Error Prone are turned off for the same reasons in
[errorprone-conventions.gradle.kts](buildSrc/src/main/kotlin/errorprone-conventions.gradle.kts). A single exception to a
rule is suppressed where it is, by `@SuppressWarnings` with a comment, a duplication by the comments `CPD-OFF` and
`CPD-ON`. The metrics of the design of PMD (`GodClass`, `CouplingBetweenObjects`, `CyclomaticComplexity`,
`TooManyMethods`) list the classes and methods which exceed them and are accepted, each group with the reason: the hot
code, where the indirection of a split costs time for every copied object; the classes whose size is their API (the copy
context, the public builders, the mirrors of `Unsafe` and of the instructions of the bytecode); the writer of the
generated copiers, a method per member of the class. Any other class which exceeds a metric fails the build and is split
or simplified.

The dependencies of the packages are tests of [ArchUnit](https://www.archunit.org):
[ArchitectureTest](jdk24/src/test/java/io/github/sugarcubes/cloner/ArchitectureTest.java) checks the classes of all
`jdk*` modules (no cycles between the packages, the layers of the implementation, the API independent of it except a
few entry points), [ToolsArchitectureTest](sugar-cubes-cloner-tools/src/test/java/io/github/sugarcubes/cloner/tools/ToolsArchitectureTest.java)
the build tools (they use only the classes of the cloner compiled into their jar under their own packages).

## API compatibility

`checkApiCompatibility`, a part of `check`, compares the exported packages (`io.github.sugarcubes.cloner` and
`io.github.sugarcubes.cloner.spi`) of the jar with the last release from Maven Central by
[japicmp](https://github.com/siom79/japicmp) and fails on a binary or source incompatible change; the report is
`sugar-cubes-cloner/build/reports/japicmp/index.html`. A tagged commit is compared with the previous release. The
packages exported by the module descriptor must be the checked ones, and no package of the release may stop being
exported. Without the tags of the releases (a shallow clone, a fork without tags) the check is skipped locally and
fails in the CI.

A breaking change is marked in its commit by `!` or a `BREAKING CHANGE:` footer, and each incompatible change it makes
is accepted in `config/api-compatibility/<tag of the last release>.txt`, reviewed with the change: one element per line
as japicmp excludes it (`io.github.sugarcubes.cloner.Cloners#defaults()`, `io.github.sugarcubes.cloner.Cloner` for a
class), comments after `#`. Any other incompatible change fails the check. The next release must then be a major
version: the check of the tagged commit fails otherwise. The owner of the project may allow a commit marked as breaking
in a minor release: its full hash is listed in `config/api-compatibility/<tag of the last release>-exceptions.txt`,
with the reason in [Compatibility of behaviour](#compatibility-of-behaviour); any other marked commit still fails the
check. After the release the lists of the previous one fail the check until they are removed.

## Compatibility of behaviour

The API check covers the signatures, not what a clone is. The result of cloning is a part of the contract as well:
what is copied, what is shared, what is cleared and what fails with `UncopyableObjectException`, for the types of the
JDK and of libraries which the cloner knows and for the configuration of the user.

- **Patch releases** fix bugs without changing that result for a graph which was cloned correctly: a clone which
  crashed the JVM, broke the original or failed by mistake. Such a fix is `fix`, its entry in the changelog names
  the new behaviour.
- **Minor releases** may change the result for types the cloner handles by default (e.g. share a type which it copied
  before, or fail on a type it copied by mistake): the commit is `feat`, the entry goes to "Changed" and tells how to
  get the old behaviour back by the configuration, if there is a way.
- **Major releases** carry the changes which break a configuration: an action, a policy, a copier or an option which
  no longer applies or means something else, marked by `!` as above. Three exceptions were accepted for 2.4.0,
  the changelog marks them **Breaking:**. It refuses two settings for one type or object, which 2.3.0 accepted and of
  which it applied one silently. It does not ask predicates and policies about the fields of the classes of the JDK:
  the predicate for transient fields which the documentation recommended emptied the collections of the JDK; a setting
  of one field still applies to any class. It always shares the constants of enums, as primitive values, and refuses the
  settings which say otherwise: a copy of a constant breaks `==`, `switch` and `EnumSet`.

Releases are collected rather than frequent: a minor release is preceded by a release candidate, a pre-release on
GitHub with the jars attached and in GitHub Packages (not on Maven Central), which stays at least a week; patch
releases carry fixes only.

## Documentation

The module `docs` is the documentation site: the pages in `docs/src/markdown`, the files copied as they are (images,
`llms.txt` for AI agents) in `docs/src/resources`, the navigation in `docs/zensical.toml`. Versions in them are
placeholders, so the site tells the versions the build really uses: `${cloner.version}` is the version of the last
release, `${gradle.version}` the Gradle of the build, which the tests of the Gradle plugin run as the current one,
`${versions.maven.oldest}` and the like the versions of `gradle/libs.versions.toml`, dots for dashes; an unknown
placeholder fails the build. `./gradlew :docs:site` builds the site with the Javadoc into
`docs/build/site`; Zensical runs in a Python virtual environment of the build, `python3` must be installed
(`-Ppython=...` for another command). `./gradlew build` builds the pages in the strict mode: a broken link fails it.

The `site` workflow publishes to GitHub Pages the site of the last published release at the root and the site of
`main` in `dev/`. The site of a release is built once, by the release workflow, and kept as the asset `site.tar.gz`
of the GitHub release; for a release without it the site is built by the build of its tag. The build of a snapshot
version, in `dev/`, is the site of the development version, with a banner to the site of the release and not indexed
by search engines. The `build` workflow runs the `site` workflow after every green build of `main`, publishing a
GitHub release runs it again: a draft or a pre-release does not change the root.

## Changelog

[CHANGELOG.md](CHANGELOG.md) follows [Common Changelog](https://common-changelog.org): it is written for the users
by hand when a version is released, the commits are its source, not its content. Changes are grouped into Changed,
Added, Removed and Fixed, breaking changes are prefixed with **Breaking:**. The headings have no dates: those are on
the page of the [releases](https://github.com/sugar-cubes/sugar-cubes-cloner/releases). The section of the next version
is marked `- Unreleased`.

## Versions

The version comes from the Git tags `v<major>.<minor>.<patch>` ([Semantic Versioning](https://semver.org)): a build of
a tagged commit without local changes has the version of the tag, e.g. `2.0.0`; any other build is a snapshot with
the number of commits since the tag, e.g. `2.0.0-5-SNAPSHOT`. The commit hash is in the `Implementation-Build`
attribute of the jar manifests.

## Publishing

The modules `sugar-cubes-cloner` and `sugar-cubes-cloner-tools` (with the marker of the Gradle plugin) are published
to Maven Central through the [Central Portal](https://central.sonatype.com) and to GitHub Packages:

- every push to `main` publishes a snapshot (the job `snapshot` of the `build` workflow, after a green build):
  `<tag>-<commits since the tag>-SNAPSHOT` to GitHub Packages and to
  `https://central.sonatype.com/repository/maven-snapshots/`;
- a tag `v<version>` on `main` publishes a release (`release` workflow): a deployment to the Central Portal, which is
  published there by hand, then signed artifacts to GitHub Packages, and a draft of the GitHub release with the notes
  from CHANGELOG.md; a pre-release (`v2.0.0-RC1`) goes to GitHub Packages and to a GitHub pre-release with its jars
  and signatures, not to Maven Central.
  The job `build` builds and tests without secrets and with a token which only reads; the job `publish`, in the
  environment `sign & publish`, builds the jars of the commit again without the tests, signs and uploads them. A
  release uses no caches of the other workflows.

The workflows run with a token which only reads, a job which writes asks for it. The actions are pinned by commit SHA,
the wrapper by the checksum of the Gradle distribution (`distributionSha256Sum`, set it again when Gradle is updated:
`./gradlew wrapper --gradle-version <version> --gradle-distribution-sha256-sum <checksum>`), the packages of the site
by their hashes in `docs/requirements.txt`, generated from `docs/requirements.in` by the command in its header;
Dependabot proposes the updates of the actions and of the packages of the site. The workflow `next-jdk` tests the
early access build of the next JDK on every change and weekly.

The secrets:

| Secret                    | Where                           | Value                                                               |
|---------------------------|---------------------------------|---------------------------------------------------------------------|
| `CENTRAL_PORTAL_USERNAME` | repository                      | user token name of the Central Portal                               |
| `CENTRAL_PORTAL_PASSWORD` | repository                      | user token password of the Central Portal                           |
| `SIGNING_KEY`             | environment `sign & publish`    | ASCII-armored secret PGP key, its public key on a public key server |
| `SIGNING_PASSWORD`        | environment `sign & publish`    | passphrase of the key                                               |

The token of the Central Portal is a secret of the repository, not of the environment: the job `snapshot` publishes
the snapshots of every green build of `main` with it. The signing key is given only to the job `publish` of a release,
which a reviewer of the environment approves.

Locally the same values are the Gradle properties `centralPortalUsername`, `centralPortalPassword`, `signingKey` and
`signingPassword`. The property `signingKeyId` (in the release workflow: `0843C903`, the key
`89A4 364D 8908 DBE2 9F2A 723C 4443 F66B 0843 C903` on keyserver.ubuntu.com) tells which key of `signingKey` signs:
without it Gradle may sign with a subkey which only encrypts, and nobody can verify such signatures. `./gradlew nmcpZipAggregation nmcpCheckAggregationFiles` builds and checks the deployment without
uploading it, `publishAllPublicationsToProjectLocalRepository` publishes to the directory `repo`.

### Releasing

1. Remove the mark `- Unreleased` of the version in CHANGELOG.md, set the version in README.md and
   examples/README.md, check that `docs/src/resources/llms.txt`, which summarizes the API for AI agents, is in line
   with the changes; commit it to `main`. The documentation takes the version from the tag.
2. Tag the commit: `git tag v2.0.0 && git push origin v2.0.0`. The workflow refuses a tag whose section of
   CHANGELOG.md is missing or empty, and the tag of a release, not a pre-release, whose section is still marked
   `- Unreleased` or whose version README.md and examples/README.md do not name.
3. Check the deployment in the Central Portal and publish it. Until the release is on Maven Central, the API check of
   every commit after the tag fails: its baseline is the released version, which is not there yet. Publish before the
   next push to `main`; delete the tag of a release which is abandoned.
4. When the release is on Maven Central (search.maven.org may take a few hours more), publish the draft of the
   GitHub release: it becomes the latest release, and the site shows its documentation.
5. Remove the list of accepted incompatible changes of the previous release, if any, see
   [API compatibility](#api-compatibility).
