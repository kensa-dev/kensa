# Compatibility & Versioning Policy

This document defines what Kensa promises across releases, what is excluded from those
promises, and the language/runtime support matrix. It complements (and will eventually be
mirrored by) the kensa.dev documentation.

## Semantic versioning — what it covers

From **1.0.0** onward Kensa follows [Semantic Versioning](https://semver.org/) **for the
stable public API only**:

- **MAJOR** — a source-incompatible change to the stable surface.
- **MINOR** — backwards-compatible additions to the stable surface.
- **PATCH** — backwards-compatible fixes.

### Stable surface (frozen, semver-governed)

- The `KensaTest` authoring DSL: `given` / `and` / `whenever` / `then`, plus
  `Action`, `SetupStep`, `StateCollector`, and `RefinedSugar`.
- Authoring annotations and their enums: `@RenderedValue`, `@ExpandableRenderedValue`,
  `@RenderedValueWithHint`, `@ExpandableSentence`, `@Highlight`, `@Issue`, `@Notes`,
  `@Sources`, `@KensaTab`, `@AutoOpenTab`, `@UseSetupStrategy`,
  `@ParameterizedTestDescription`.
- Configuration: `Kensa`, `KensaConfigurator`, `Configuration`, and the documented
  `kensa.*` system properties (including the `kensa.source.id` site-mode behaviour).
- Renderers: `ValueRenderer`, `InteractionRenderer`.
- The fixtures API (`dev.kensa.fixture`).
- The custom-tab SPI: `KensaTabRenderer`, `KensaTabContext`, `@KensaTab`.
- The tab-service registry: `Configuration.registerTabService` and `KensaTabServices`,
  as documented on the log-tabs page.
- The sequence-diagram DSL: `sequenceDiagram { }` and `Party`.
- The dictionary types: `Acronym`, `Keyword`, `ProtectedPhrase`, `Dictionary`.
- The log-source SPI: `LogQueryService`, `LogQueryServiceRegistry`, `LogRecord`,
  `LogPatterns`, and the `rawFile` / `indexedFile` registration helpers.
- The test-context accessors used by application code: `TestContext` and the
  `TestContextHolder` thread-local wrapper through which it is reached.

### Implementation (not part of the public API)

The parser, runtime, state machine, sentence scanner, output writers, and most utility
code are `internal` to the `core` module and cannot be referenced by consumer modules.
These may change in any release. If you are importing types from `dev.kensa.parse`,
`dev.kensa.output`, `dev.kensa.service`, `dev.kensa.util`, or the implementation parts of
`dev.kensa.state` / `dev.kensa.context` / `dev.kensa.sentence`, you are depending on
internals that are explicitly not supported.

## Two opt-in markers — both excluded from semver

Some declarations are `public` without being part of the supported API. Kensa distinguishes
two reasons for that, because they carry opposite advice.

### `@KensaInternalApi` — ours, please don't call it

These declarations are public **only** because Kensa's framework adapters and the Kotlin
compiler plugin live in separate Gradle modules and cannot see `internal`. They are
implementation detail and may change or be removed in any release, including a patch.

The marker is `@RequiresOptIn` at **ERROR** level, so using one is a compile failure unless
you deliberately acknowledge it:

```kotlin
@file:OptIn(dev.kensa.KensaInternalApi::class)
```

If you find yourself needing this in a test suite, something is missing from the supported
API. Please open an issue rather than depending on these declarations.

The internal tier currently includes:

- The **core↔framework integration SPI**: `FrameworkDescriptor`, `KensaLifecycleManager`,
  `TestContainer`, and the invocation-context runtime hooks
  (`ExpandableInvocationContext(Holder)`, `RenderedValueInvocationContext(Holder)`).
- The **parser surfaces a framework adapter needs to classify a test**:
  `dev.kensa.parse.kotlin.findAnnotationNames`, `ElementDescriptor`, `MethodParameters`,
  and `ParsedExpandableMethod`. These leak ANTLR-generated parser types and are expected to
  be redesigned in a future 1.x release.

### `@KensaExperimental` — new, still being designed

These are features we are still shaping and would like feedback on. They are shipped but not
frozen: they may change in a source-incompatible way, or be removed, in **any 1.x release**
without a major bump. The marker is `@RequiresOptIn` at **WARNING** level, so using one
compiles but tells you what you are signing up for:

```kotlin
@file:OptIn(dev.kensa.KensaExperimental::class)
```

The experimental tier currently includes:

- The **org-flow surfaces**: `@OrgFlow`, `@OrgFlowMarker`, `OrgFlowSpec`,
  `SimpleOrgFlowSpec`, `orgFlowOf`, `SeamDefinition`.

Opting in to one marker does not opt you in to the other.

## Language & runtime support matrix

The required Kotlin version and the minimum JDK are a **separate support axis** from the
API-semver promise. A Kotlin bump is published as a **documented compatibility note**
(a minor release with a caveat), **not** an API-major — see the compiler-plugin note below.

| Kensa | Min Kotlin (consumer) | Min JDK | Min kotlinx-coroutines (runtime) | Test frameworks verified |
|-------|----------------------------|---------|----------------------------------|--------------------------|
| 1.1.x | 2.5.0                      | 17      | 1.11                             | JUnit 5 (5.14.x), JUnit 6 (6.0.x), TestNG (7.12.x), Kotest (6.3.0) |
| 1.0.x | 2.4.21                     | 17      | 1.11                             | JUnit 5 (5.14.x), JUnit 6 (6.0.x), TestNG (7.12.x), Kotest (6.3.0) |
| 0.9.x | 2.4.20 (0.9.6), 2.4.10 (0.9.0 to 0.9.5) | 17      | 1.11                             | JUnit 5 (5.14.x), JUnit 6 (6.0.x), TestNG (7.12.x), Kotest (6.2.4) |
| 0.8.x | 2.4.10                     | 17      | none documented                  | JUnit 5 (5.14.x), JUnit 6 (6.0.x), TestNG (7.12.x), Kotest (6.1.x) |

Notes:
- **Min JDK 17** for the published modules (`core`, `frameworks/*`, `assertions/*`,
  integrations). JVM bytecode target is 17. (The `adoptabot` example targets JDK 21, but
  it is not a published artifact.)
- **Min Kotlin 2.5.0** (2.4.21 for 1.0.x, 2.4.20 for 0.9.6, 2.4.10 up to 0.9.5): the Gradle plugin fails the build
  below this version. Later patch releases in the same minor line have worked: a consumer on
  Kotlin 2.4.20 ran Kensa 0.9.4, built on 2.4.10, with the compiler plugin active. A new Kotlin
  minor can break the compiler plugin (below) and may need a new Kensa release.
- **Min kotlinx-coroutines 1.11 (0.9.x)**: Kensa is built against kotlinx-coroutines
  1.11, whose `runBlocking` has a new JVM binary signature, so an older coroutines on the
  **runtime classpath** fails Kensa's polling assertions with
  `NoSuchMethodError: kotlinx.coroutines.BuildersKt.runBlockingK`. Kensa pulls 1.11 in
  transitively; the floor only bites when other dependency management pins coroutines
  lower. Spring Boot's BOM does exactly that (1.8.x as of Boot 3.5) — override the
  managed version: `extra["kotlin-coroutines.version"] = "1.11.0"` in Gradle, or the
  `kotlin-coroutines.version` property in Maven.
- **Nested test classes are not yet supported**: Kensa parses the test source by locating
  the top-level class that declares the test method. JUnit `@Nested` and other inner test
  classes are untested and may fail to parse. Tracked for a post-1.0 release.

## Why a Kotlin bump is a compatibility note, not an API-major

Kensa's Kotlin **compiler plugin** (which powers `@RenderedValue` and `@ExpandableSentence`
capture) uses the Kotlin compiler's internal API, which can change between Kotlin minor
versions: a plugin built for Kotlin 2.3.x fails with a `ClassCastException` under 2.4.0.
Consequently:

- A kensa-core Kotlin version bump **forces a paired build-plugins release** that bumps the
  bundled default `kensaCoreVersion` (and the pinned `MIN_KOTLIN_VERSION` / compiler-plugin
  coordinate). Without that paired release, site-mode reports and the Gradle/build
  integration would ship against the wrong compiler.
- Because the Kotlin requirement is a property of the toolchain rather than of Kensa's
  authored API, we treat it as an explicit entry in the support matrix above rather than
  pretending API-semver covers it. Bumping the required Kotlin is a minor-with-caveat
  release accompanied by a note here.

## Reporting

If a change to the stable surface breaks you in a non-major release, that is a bug —
please open an issue. Changes to `@KensaExperimental` or internal types are expected and
not covered by the promise.
