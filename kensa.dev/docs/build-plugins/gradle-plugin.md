---
title: Kensa Gradle Plugin for BDD Test Reports
sidebar_label: Gradle Plugin
sidebar_position: 1
description: The Kensa Gradle plugin wires the Kotlin compiler plugin, kensa-core dependency, and site-mode test-task system properties for you. Configure via the `kensa { … }` extension.
---

# Gradle Plugin

The plugin lives at `dev.kensa.gradle-plugin` on the [Gradle Plugin Portal](https://plugins.gradle.org/plugin/dev.kensa.gradle-plugin). It does three things:

1. Applies the Kensa **Kotlin compiler plugin** to the `sourceSets` you list so `@RenderedValue` and `@ExpandableSentence` capture works at compile time.
2. Adds an **implicit `dev.kensa:kensa-core`** runtime dependency to those compilations and to every `outputSourceSets` compilation (so you don't have to declare it manually).
3. When **site mode** is on, wires `kensa.output.root` / `kensa.source.id` system properties onto each **output sourceset's** `Test` task and registers an `assembleKensaSite` task to produce a single multi-source viewable site.

Since **0.9.4** the plugin separates *which sourcesets the compiler plugin instruments* (`sourceSets`) from *which Test tasks emit Kensa output / contribute site bundles* (`outputSourceSets`). See [Compiler-plugin vs output sourcesets](#compiler-plugin-vs-output-sourcesets).

## Apply

```kotlin reference title="build.gradle.kts: apply the plugin"
https://github.com/kensa-dev/clearwave-example/blob/master/build.gradle.kts#L1-L7
```

Without a version catalog, apply it by id directly:

```kotlin title="build.gradle.kts"
plugins {
    kotlin("jvm") version "<kotlin-version>"
    id("dev.kensa.gradle-plugin") version "<plugin-version>"
}
```

The plugin embeds the `kensa-core` / `kensa-compiler-plugin` coordinates it was built against, so you don't need to declare them manually. Since plugin v0.9.0, plugin and `kensa-core` version independently. See the [compatibility matrix](#kensa-core-compatibility) below if you want to pin a different `kensa-core`.

## kensa-core compatibility

| Plugin     | Default kensa-core | Min kensa-core | Notes                                |
| ---------- | ------------------ | -------------- | ------------------------------------ |
| 1.0.4      | 1.0.5              | 1.0.0          | Default kensa-core bumped to 1.0.5 (Java text blocks and Kotlin raw strings render in full #337; Kotest `InstancePerRoot` #332 and `suspend` tests #333; throwing getters are render errors #307; inline code in `@Notes` #321). No plugin-side change; Kotlin floor stays 2.4.21, Gradle 9.9.4 |
| 1.0.3      | 1.0.4              | 1.0.0          | One complete report from a `Test` task that forks (`maxParallelForks`, `forkEvery`), needs kensa-core 1.0.4 (#294); the report folder is a declared task output. Default kensa-core bumped to 1.0.4 (`failOnReportErrors` #303; UI-test driver hooks #299; interaction report JSON #304; parse error detail #306; Java locals #305; timing panel #298; `PerSuite` tab #295; report contrast). Kotlin floor stays 2.4.21, Gradle 9.9.3 |
| 1.0.2      | 1.0.3              | 1.0.0          | Default kensa-core bumped to 1.0.3 (`$name` in a string #275; `having`, `including`, `containing` and vararg sugar #283; parser heap growth #281; members an `@Sources` object inherits #289; themed scrollbars #279). No plugin-side change; Kotlin floor stays 2.4.21, Gradle 9.9.2 |
| 1.0.1      | 1.0.2              | 1.0.0          | Default kensa-core bumped to 1.0.2 (`thenContinually` window measured from the action #243; dark-mode diagrams #255; primary participant shape #234; stable interaction ids #232; same-millisecond interaction order #260; `@ExpandableRenderedValue` on a field or property #230; nested And/But colour #268; 1.0.1 restored diagram styling #254). No plugin-side change; Kotlin floor stays 2.4.21, Gradle 9.8.2 |
| 1.0.0      | 1.0.0              | 1.0.0          | Built with Kotlin 2.4.21. Apply-time minimum consumer Kotlin is now 2.4.21. Default kensa-core bumped to 1.0.0 (Java throwing lambdas #253, `CapturedOutputs.highlight`, `Named` labels fix #250). Min kensa-core raised to 1.0.0, as older cores carry a 2.4.20 compiler plugin; stay on 0.9.19 until your project reaches Kotlin 2.4.21 |
| 0.9.19     | 0.9.6              | 0.9.6          | Built with Kotlin 2.4.20: apply-time minimum consumer Kotlin is now 2.4.20. Default `kensaCoreVersion` bumped to 0.9.6 (log source manifest and MCP log tools #228; amber accent; dark mode follows the OS until chosen; chained call after an argument-less expandable #242). Min kensa-core raised to 0.9.6, as older cores carry a 2.4.10 compiler plugin; site assembly now requires `kensa-embed.js` and `favicon.png`. Stay on 0.9.18 until your project reaches Kotlin 2.4.20. |
| 0.9.18     | 0.9.5              | 0.8.0          | Site shell now copies `kensa-embed.js` and `favicon.png` from the core jar, so an aggregated site serves the embed sizer and the unfurl icon at its root (build-plugins #8). Cores older than 0.9.5 still assemble. |
| 0.9.17     | 0.9.5              | 0.8.0          | Default `kensaCoreVersion` bumped to 0.9.5: report embed mode `#/embed/<testId>` with `theme=auto` and the `kensa-embed.js` iframe sizer (#224); link unfurl pages with Open Graph tags written under `embed/` when a `linkBaseUrl` is set; `withLinkBaseUrl` / `KENSA_LINK_BASE_URL` so copied links use the report's published address (#224); sticky test name in the report header (#223); filter by issue or epic from the badge right-click menu (#225). Site-mode reports pick up the matching UI shell. No plugin-side change; Kotlin floor stays 2.4.10, Gradle 9.7.0. |
| 0.9.16     | 0.9.4              | 0.8.0          | Default `kensaCoreVersion` bumped to 0.9.4: `suite_summary` MCP tool and compact MCP listings (#221); `#/issue/<key>` and `#/epic/<id>` report links (#222); `SetupStep.setup(scope)` with an imperative `SetupScope` (#210), `SetupSteps(list)` (#213) and one-line `setupStep { }` / `setupActions(…)` builders (#212); polling blocks no longer repeat the wrapper keyword; deep links scroll the report's own content pane rather than an embedding page, and `?theme=dark|light` on a report URL sets the initial theme. Site-mode reports pick up the matching UI shell. No plugin-side change; Kotlin floor stays 2.4.10, Gradle 9.7.0. |
| 0.9.15     | 0.9.3              | 0.8.0          | Default `kensaCoreVersion` bumped to 0.9.3: user thread locals carried into `thenEventually`/`thenContinually` checks via `withCoroutineContextProviders` (#220), hover anchors on test and invocation headers copy deep links (#219), MCP `captured_interactions` skips empty attribute groups (#218). Site-mode reports pick up the matching UI shell, including the deep-link anchors. No plugin-side change; Kotlin floor stays 2.4.10, Gradle 9.7.0. |
| 0.9.14     | 0.9.2              | 0.8.0          | Default `kensaCoreVersion` bumped to 0.9.2: `run.json` run marker with live counts and the MCP run-state tools (`run_status`, `await_results`, `captured_interactions`, `failure_evidence`, rendered `get_test`) (#217); CLI wrapper arch detection, `KENSA_VERSION` pinning and checksum verification (#216); links naming both a test and an `issue:` filter keep the linked test (#215). Site-mode reports pick up the matching UI shell. No plugin-side change; Kotlin floor stays 2.4.10, Gradle 9.7.0. |
| 0.9.13     | 0.9.0              | 0.8.0          | Default `kensaCoreVersion` bumped to 0.9.0: the API freeze ahead of 1.0. Implementation packages are now `internal` and core must pair with same-version adapters; the plugin does that pairing for you, so only explicit adapter pins need moving. 0.9.0 also brings `@Epic` (#194), the report overview page (#195), replay links on issue badges and fixes #185, #189–#193. Site-mode reports pick up the matching UI shell. No plugin-side change. |
| 0.9.12     | 0.8.16             | 0.8.0          | Built with Kotlin 2.4.10: apply-time minimum consumer Kotlin is now 2.4.10; Gradle 9.7.0. Default `kensaCoreVersion` bumped to 0.8.16 (chained references through `@RenderedValueContainer`, the `by fixtures(fx)` property delegate, qualified enum constants #180, diagram glyph shapes #179). Stay on 0.9.11 until your project reaches Kotlin 2.4.10. |
| 0.9.11     | 0.8.15             | 0.8.0          | Default `kensaCoreVersion` bumped to 0.8.15, which adds the `kensa mcp` CLI server, negative matcher assertions and a sweep of expandable-sentence fixes. Pairs fine with a 0.9.9 or 0.9.10 compiler plugin too, since those already carry the 0.8.12 hook signatures (see 0.9.9 below). Set `kensaCoreVersion` to match your runtime, or pair via your version catalog (`kensaCoreVersion = libs.versions.kensa.get()`) to keep the two in lockstep. |
| 0.9.10     | 0.8.14             | 0.8.0          | Default `kensaCoreVersion` bumped to 0.8.14: protected-phrase word-boundary matching (#166), parameterised header hover (#165), and the path-expression rendering sweep (#168–#172); 0.8.13's parser crash fix (#163) and `Named` argument labels (#162) included via the roll-up. No plugin-side change. |
| 0.9.9      | 0.8.12             | 0.8.0          | **Required for kensa-core 0.8.12+.** Default `kensaCoreVersion` bumped to 0.8.12, which fixes `@ExpandableSentence` / `@RenderedValue` with value class parameters and return types (#160) and array parameter types in parameterized tests (#161), and includes 0.8.11's multi-assertion `thenEventually` / `thenContinually` blocks. 0.8.12 also simplified the compiler-plugin hook signatures, so a pre-0.8.12 compiler plugin (0.9.8 and earlier, or a user-pinned `kensaCoreVersion` below 0.8.12) compiling against an 0.8.12+ `kensa` runtime fails with an internal compiler error (`IndexOutOfBoundsException: Index 3 out of bounds for length 3`). Take this release or later, or set `kensaCoreVersion` to match your runtime. |
| 0.9.8      | 0.8.10             | 0.8.0          | Default `kensaCoreVersion` bumped to 0.8.10, which adds [`@Fixture` factory functions](../api/factory-fixtures.md) (rewritten by the compiler plugin the Gradle plugin already applies, no config change) and fixes two `@RenderedValue` rendering bugs. Site mode also warns when a `sourceTitles` entry overrides a code-side title. Pairs only with kensa-core below 0.8.12 (see 0.9.9's hook-signature note). |
| 0.9.7      | 0.8.8              | 0.8.0          | Fixes site-mode `:assembleKensaSite` failing to resolve kensa-core on aggregator roots: `kensaShellResources` now pins `org.gradle.dependency.bundling=external` to disambiguate the plain and shadowed variants. No `kensaCoreVersion` change. |
| 0.9.6      | 0.8.8              | 0.8.0          | Default `kensaCoreVersion` bumped to 0.8.8. |
| 0.9.5      | 0.8.7              | 0.8.0          | Built against **Kotlin 2.4.0**: the apply-time minimum Kotlin version is now 2.4.0 (the consuming project must apply Kotlin ≥ 2.4.0). Default `kensaCoreVersion` bumped to 0.8.7. |
| 0.9.4      | 0.8.5              | 0.8.0          | Splits compiler-plugin source sets from output source sets: new `outputSourceSets` controls which Test tasks emit reports (`sourceSets` is now strictly compiler-plugin source sets). Default `kensaCoreVersion` bumped to 0.8.5, whose listener short-circuits when no Kensa tests ran so a transitive kensa-core no longer writes empty reports or prints the banner. |
| 0.9.3      | 0.8.4              | 0.8.0          | Adds multi-module site aggregation: applying the plugin to the rootProject with `site = true` aggregates every kensa-enabled subproject's sources into a single site at `<rootDir>/build/kensa-site/`. See [Site Mode: Multi-module builds](./site-mode.md#multi-module-builds). Default `kensaCoreVersion` bumped to 0.8.4. |
| 0.9.2      | 0.8.3              | 0.8.0          | Default `kensaCoreVersion` bumped to 0.8.3 so site-mode aggregation picks up the parameterised test display, sidebar tree expand/collapse toolbar, and absolute-path console banner without each project having to override. |
| 0.9.1      | 0.8.1              | 0.8.0          | Site-mode ergonomics: `sourceTitles` DSL, auto-assemble, per-source component diagrams. |
| 0.9.0      | 0.8.0              | 0.8.0          | First decoupled release: plugin and kensa-core versioned independently. |
| 0.7.x      | 0.7.x              | none           | Same-version pairing (no override)   |

> v0.8.0 was withdrawn from the Gradle Plugin Portal: its POM declared an unpublished `dev.kensa:site-common` dep. Use 0.9.0 or later.

Override the default with `kensaCoreVersion`:

```kotlin
kensa {
    kensaCoreVersion.set("0.8.1")
}
```

No upper bound: newer `kensa-core` versions are assumed compatible until proven otherwise. A version below the minimum fails fast at apply time.

## DSL

Configure via the `kensa { … }` extension:

| Property | Type | Default | Effect |
|---|---|---|---|
| `enabled` | `Boolean` | `true` | Master switch. When `false`, the compiler plugin is not applied and no kensa-core dep is added. |
| `debug` | `Boolean` | `false` | Forwards `debug=true` to the compiler plugin (verbose logs during compilation). |
| `sourceSets` | `Set<String>` | `setOf("test")` | Sourcesets the **Kotlin compiler plugin** instruments (so `@RenderedValue` / `@ExpandableSentence` argument capture works at compile time). Set to `emptySet()` if no code in the project uses those features. Independent of `outputSourceSets`. |
| `outputSourceSets` | `Set<String>` | `setOf("test")` | Sourcesets whose **Test tasks emit Kensa output**: the on-disk reports under `build/kensa` (HTML, JSON indices), the `Kensa Output : …` banner, and (in site mode) the per-source bundles contributed to the assembled site. A sourceset listed here gets `dev.kensa:kensa-core` on its runtime classpath even when the compiler plugin is not applied to it. Independent of `sourceSets`. Added in 0.9.4. |
| `site` | `Boolean` | `false` | Enable site mode (see [Site Mode](./site-mode.md)). On the rootProject of a multi-project build, also acts as the opt-in for [multi-module aggregation](./site-mode.md#multi-module-builds) (since 0.9.3). |
| `siteRoot` | `Directory` | `build/kensa-site` | Site-mode output root. In multi-module aggregator mode this is the rootProject's path; contributor subprojects' siteRoot is overridden to write into this shared directory. |
| `kensaCoreVersion` | `String` | *bundled default* | Override the `kensa-core` / `kensa-compiler-plugin` version the plugin resolves. See [compatibility matrix](#kensa-core-compatibility). |
| `sourceTitles` | `Map<String, String>` | empty | Per-source display labels for site mode, keyed by source id. Entries override the `titleText` the test runtime wrote to that source's `configuration.json`. See [Site-mode source titles](#site-mode-source-titles). Added in 0.9.1. |

Example with multiple sourcesets in site mode:

```kotlin reference title="build.gradle.kts: kensa { } block"
https://github.com/kensa-dev/clearwave-example/blob/master/build.gradle.kts#L8-L14
```

## Compiler-plugin vs output sourcesets

Since **0.9.4** the plugin keeps two independent concerns apart:

- **`sourceSets`**: sourcesets the **Kotlin compiler plugin** instruments. Needed only where source code uses the `@RenderedValue` / `@ExpandableSentence` argument-capture features.
- **`outputSourceSets`**: sourcesets whose **Test tasks emit Kensa output** (reports, banner, and the per-source bundles in site mode).

They're independent because the two concerns are: a project can keep `@ExpandableSentence` support code in `main` (needing the compiler plugin there) while only its `test` Test task produces reports. A sourceset listed in `outputSourceSets` gets `kensa-core` on its runtime classpath even if the compiler plugin is not applied to it.

| Pattern | `sourceSets` | `outputSourceSets` |
|---|---|---|
| No compiler-plugin features used, just `KensaTest` + the runtime | `emptySet()` | `setOf("test")` |
| `@ExpandableSentence` support code in `main`; tests only consume it | `setOf("main")` | `setOf("test")` |
| Expandable code across multiple sets, multiple output Test tasks | `setOf("main", "test", "acceptanceTest")` | `setOf("test", "acceptanceTest")` |

```kotlin
kensa {
    sourceSets = setOf("main")                       // compiler plugin here
    outputSourceSets = setOf("test", "acceptanceTest") // these Test tasks emit / contribute bundles
}
```

:::note[Migrating from ≤ 0.9.3]
Before 0.9.4 the single `sourceSets` property drove both concerns. If you previously set `sourceSets = setOf("test", "acceptanceTest")` to wire **both** Test tasks for Kensa output, also set `outputSourceSets = setOf("test", "acceptanceTest")`. `sourceSets` no longer drives output/site wiring. Projects on the default config (`test` for both) need no change.
:::

## Behaviour

The compiler plugin is applied only to compilations whose name appears in **`sourceSets`**. Other sourcesets compile normally without Kensa.

For each name in **`outputSourceSets`**, the plugin looks up a `Test` task with the same name. When found:

- `dev.kensa:kensa-core` is on that Test task's runtime classpath (added directly for output-only sourcesets that the compiler plugin doesn't already cover).
- If `site = true`:
  - `kensa.output.root` / `kensa.source.id` are passed to the test task's JVM via a `CommandLineArgumentProvider` (since 0.9.1). The per-source bundle dir is declared as a Test `@OutputDirectory`. Gradle tracks it correctly, UP-TO-DATE checks become accurate, and absolute paths don't enter the cache key (friendly to shared / remote Gradle build caches).
  - `kensa.source.id` defaults to the sourceset name, unless you've already set it explicitly. See [overrides](#per-source-overrides).
  - The `assembleKensaSite` task is registered. Each configured Test task is `finalizedBy(assembleKensaSite)`, so running any of them refreshes the site automatically (since 0.9.1). `assembleKensaSite` itself uses `mustRunAfter` (not `dependsOn`). Invoking it standalone aggregates whatever bundles are on disk without re-running tests.

### Site-mode source titles

Set per-source display labels via the `sourceTitles` map. Entries here override whatever the test runtime wrote to that source's `configuration.json` (and rewrite the file so the standalone per-source HTML page `<title>` matches the manifest sidebar label).

```kotlin
kensa {
    site = true
    outputSourceSets = setOf("test", "uiTest")
    sourceTitles["uiTest"] = "UI Tests"
    sourceTitles["test"] = "Unit Tests"
}
```

Or set the whole map at once:

```kotlin
kensa {
    site = true
    outputSourceSets = setOf("test", "uiTest")
    sourceTitles = mapOf(
        "uiTest" to "UI Tests",
        "test"   to "Unit Tests",
    )
}
```

Precedence when more than one path declares a title for the same source id:

1. `kensa { sourceTitles.put(id, ...) }`: build DSL, wins
2. `Kensa.konfigure { titleText = "..." }` in code (e.g. a per-sourceset base class): wins when no build entry. Works in site mode because each Gradle `Test` task forks its own JVM, so per-sourceset `Configuration` singletons are isolated.
3. `kensa.source.title` system property: legacy, soft-deprecated since 0.9.1.
4. `"Index"` / source id fallback when none of the above is set.

The build DSL wins because the site is a curated whole: only the build sees every source and can label them coherently, and a CI/platform owner may need to relabel a source whose code they don't own; code-side `titleText` stays the fallback. When both a build entry and a *different, non-default* code-side title exist, `:assembleKensaSite` warns that the build value won. Set the title in one place to clear it.

### Per-source overrides

Any per-task `systemProperty` you set in your build script flows through to the test task's JVM as a `-D` argument. Source-id overrides still work the same way, useful for CI-driven id schemes:

```kotlin
tasks.named<Test>("uiTest") {
    systemProperty("kensa.source.id", "${System.getenv("BUILD_NUMBER") ?: "local"}-uiTest")
}
```

For per-source titles, prefer the [`sourceTitles` extension map](#site-mode-source-titles) over `systemProperty("kensa.source.title", ...)`: declarative, build-cache-friendly, and works for downstream consumers without a per-task hook.

## Tasks added

| Task | Group | Description |
|---|---|---|
| `assembleKensaSite` | `verification` | Aggregates all per-source bundles in `siteRoot/sources/<id>/` into a single viewable site. `mustRunAfter` every configured Test task (since 0.9.1, was `dependsOn` prior). Only registered when `site = true`. |

`assembleKensaSite` is `@CacheableTask`: its inputs are the per-source `configuration.json` files plus the resolved `kensa-core` jar's content. Re-running with no changes is `UP-TO-DATE`; republishing kensa-core to your local maven invalidates the cache and re-extracts the new shell.

Since 0.9.1, every configured `Test` task is `finalizedBy(assembleKensaSite)`. `gradle test` (or any configured Test task) refreshes the aggregated site automatically as a finalizer. The finalizer runs once after all participating tests complete, regardless of pass/fail (a partial site is useful when triaging failures). Standalone `gradle assembleKensaSite` aggregates from disk without forcing a Test re-run.

## Source ID collisions

If two configured Test tasks resolve to the same `kensa.source.id`, the build fails fast with an actionable error pointing at how to disambiguate:

```
Kensa site mode: source id collision on 'foo' (multiple sourcesets / test tasks resolve to the same kensa.source.id).
Override one explicitly: tasks.named<Test>("<name>") { systemProperty("kensa.source.id", "<unique>") }
```

In a multi-module aggregator build, contributors' source ids are automatically prefixed by a slug derived from the project path (`:web` → `web__test`), so two subprojects can both have a `test` source set without colliding. See [Site Mode: Namespaced source ids](./site-mode.md#namespaced-source-ids).

## Tests that run in several JVMs

A `Test` task with `maxParallelForks > 1` or `forkEvery` runs its tests in more than one JVM. Without the plugin, every JVM wipes the shared output folder and overwrites the others' index, so the report is silently incomplete. JUnit parallel execution (threads in one JVM) is not affected.

With the plugin applied and `kensa-core` 1.0.4 or later, there is nothing to configure: the test JVMs write partial output and the plugin merges it into one report when the task ends, whether or not tests failed. Needs plugin 1.0.3. For a working build, see [example-forked-tests](https://github.com/kensa-dev/example-forked-tests).

- Outside site mode, a forking `Test` task writes its report to `build/kensa/<task>/kensa-output`. Set the `kensa.output.root` system property on the task to put it elsewhere.
- An output folder set in code (`outputDir = ...` in `Kensa.konfigure`) is ignored for a forking task.
- The report folder is a declared task output, so a task restored from the build cache brings its report back.
- A `partials/` folder inside the output is temporary and removed by the merge.
- With a `kensa-core` older than 1.0.4 the plugin logs one warning and the run behaves as before, with the incomplete report.

## Maven plugin

Maven users: see the [Maven plugin](./maven-plugin.md) page. The `assemble-site` mojo provides the same site-mode aggregation; per-source bundles are driven by `systemPropertyVariables` on each surefire/failsafe execution.
