---
title: "Browser Test Automation in Kotlin: Quickstart"
sidebar_label: "UI Testing: Quickstart"
sidebar_position: 2
description: Step-by-step guide to writing a Kensa UI test with Playwright or Selenium, including dependencies, user stubs, and running the tests.
---

# UI Testing: Quickstart

This guide walks through setting up a UI test using Playwright. A [Selenium variant](#5-selenium-variant) is shown at the end.

## 1. Add Dependencies

Pick the artifacts that match your JUnit version: `-junit6` for JUnit 6, `-junit5` for JUnit 5. The clearwave example places UI testing in its own source set; the dependencies declaration below shows both drivers wired up for that source set:

```kotlin reference title="build.gradle.kts: UI testing dependencies"
https://github.com/kensa-dev/clearwave-example/blob/master/build.gradle.kts#L74-L79
```

The version-catalog entries those `libs.*` references resolve to:

```toml reference title="gradle/libs.versions.toml"
https://github.com/kensa-dev/clearwave-example/blob/master/gradle/libs.versions.toml#L6-L26
```

Find the latest version on [GitHub releases](https://github.com/kensa-dev/kensa/releases).

:::note[Playwright browser installation]
Before running Playwright tests for the first time, install the browsers once. Add a Gradle task that runs the Playwright CLI:

```kotlin reference title="build.gradle.kts: installPlaywrightBrowsers"
https://github.com/kensa-dev/clearwave-example/blob/master/build.gradle.kts#L134-L141
```

Then run `./gradlew installPlaywrightBrowsers` once. Selenium 4.x auto-manages ChromeDriver, so no extra setup is needed.
:::

## 2. Define a User Stub

A user stub is a page object that extends `UserStub<D>`, where `D` is your `BrowserDriver` type. It exposes a typed `driver` property: `driver.page` for Playwright, `driver.webDriver` for Selenium. Call `screenshot("label")` at any point to capture the current page state.

The clearwave example pairs each driver with its own user stub class in the same file:

```kotlin reference title="FeasibilityUser.kt: Playwright variant"
https://github.com/kensa-dev/clearwave-example/blob/master/src/uiTest/kotlin/com/clearwave/ui/FeasibilityUser.kt#L11-L49
```

## 3. Write a UI Test

Extend `KensaPlaywrightUiTest<U>`. Driver creation is handled for you (headless Chromium by default). Provide `createUser(driver)` and mix in `WithKotest` so the `then(collector, matcher)` DSL is available. The `theUser` property gives you the typed user stub inside each test method.

Configure Kensa once for the source set: set `sourceLocations` to point at your UI test sources so sentence parsing works correctly. The clearwave example does this in a shared JUnit extension (a `BeforeAllCallback` that also starts the app under test):

```kotlin reference title="ClearwaveUiExtension.kt: Kensa configuration"
https://github.com/kensa-dev/clearwave-example/blob/master/src/uiTest/kotlin/com/clearwave/ui/ClearwaveUiExtension.kt#L11-L19
```

```kotlin reference title="FeasibilityUiPlaywrightTest.kt"
https://github.com/kensa-dev/clearwave-example/blob/master/src/uiTest/kotlin/com/clearwave/ui/FeasibilityUiPlaywrightTest.kt
```

### What's happening here

| Element | Purpose |
|---------|---------|
| `KensaPlaywrightUiTest<U>` | Base class that creates a Playwright driver per test |
| `WithKotest` | Mixin enabling the `then(collector, matcher)` DSL |
| `createUser(driver)` | Wraps the driver in your user stub |
| `theUser` | Typed user stub instance; available in `given`/`and`/`whenever` blocks |
| `uiTesting.autoScreenshotOnFailure` | If `true`, captures a screenshot automatically on test failure |
| `sourceLocations` | Tells Kensa where to find your UI test sources for sentence parsing |
| Named givens (`theFeasibilityServiceCanOfferFibre`, `theUserOpensTheFeasibilityPage`, …) | Wrap the implementation away from the rendered test body so the report reads as fluent prose |
| `then(collector, matcher)` with named matchers (`shouldShowAtLeastOneProfile`) | Keeps assertions semantic in the report, never raw matcher calls in the test body |

### Customising the driver

To launch headed, slow Playwright down for debugging, or pass extra args, override `configureLaunchOptions`:

```kotlin
override fun configureLaunchOptions(options: BrowserType.LaunchOptions) {
    options.setHeadless(false).setSlowMo(100.0)
}
```

From **1.0.4** you can also pick the browser type and configure the page:

```kotlin
override fun browserType(playwright: Playwright): BrowserType = playwright.firefox()

override fun configurePageOptions(options: Browser.NewPageOptions) {
    options.setViewportSize(1280, 720).setLocale("fr-FR")
}
```

`createDriver()` is overridable when you need to build the whole stack yourself. `PlaywrightBrowserDriver(page, playwright)` closes the context, browser and Playwright on `quit()`. `PlaywrightBrowserDriver(page, listOf(...))` closes only what you give it, in that order, so a Playwright or browser you manage elsewhere is left alone.

```kotlin
override fun createDriver(): PlaywrightBrowserDriver {
    val page = sharedBrowser.newPage()
    return PlaywrightBrowserDriver(page, listOf(page.context()))
}
```

For Selenium, `KensaSeleniumUiTest<U>` runs headless Chrome by default. From **1.0.4** these hooks are available:

```kotlin
override fun headless(): Boolean = false

override fun remoteUrl(): URL? = URI.create("http://grid.example:4444/wd/hub").toURL()

override fun chromeDriverService(): ChromeDriverService? =
    ChromeDriverService.Builder().usingDriverExecutable(File("/opt/chromedriver")).build()
```

`remoteUrl()` selects a `RemoteWebDriver`, and `chromeDriverService()` is then not called. A `RemoteWebDriver` takes viewport-only screenshots, not full-page ones. `createDriver()` is overridable here too.

If you need something the hooks do not cover, extend `KensaUiTest<D, U>` directly (where `D` is your `BrowserDriver` subtype) and implement `createDriver()` / `createUser()` yourself.

### Attach Playwright to an existing Chromium browser

From **1.0.4**, if Chrome is already running outside the test process, override `createDriver()` to connect over the Chrome DevTools Protocol (CDP). Supply the browser-level endpoint through `BROWSER_CDP_URL`, using your CI secret store when the URL carries credentials. For example, a [Cloudbrowser virtual browser](https://cloudbrowser.tv/virtual-browser) provides a CDP endpoint for a separately managed Chrome instance.

The Java example below goes in a `KensaPlaywrightUiTest` subclass. It gives each test a new browser context and gives Kensa ownership of that context and the Playwright client.

```java
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Playwright;
import dev.kensa.playwright.PlaywrightBrowserDriver;

import java.util.List;
import java.util.Objects;

// Inside your KensaPlaywrightUiTest subclass:
@Override
public PlaywrightBrowserDriver createDriver() {
    var endpoint = Objects.requireNonNull(System.getenv("BROWSER_CDP_URL"), "Set BROWSER_CDP_URL");
    var playwright = Playwright.create();
    BrowserContext context = null;
    try {
        var browser = playwright.chromium().connectOverCDP(endpoint);
        context = browser.newContext();
        return new PlaywrightBrowserDriver(context.newPage(), List.of(context, playwright));
    } catch (RuntimeException failure) {
        try {
            if (context != null) {
                context.close();
            }
        } finally {
            playwright.close();
        }
        throw failure;
    }
}
```

When the test ends, Kensa closes the test's context and Playwright connection in that order. The browser owner still manages Chrome and any other tabs. The remote browser must be able to reach the app under test. In particular, `localhost` in a page URL refers to the machine running Chrome.

## 4. Run the Tests

If you've placed UI tests in a custom source set (e.g., `uiTest`):

```bash
./gradlew uiTest
```

Or run them alongside regular tests:

```bash
./gradlew test
```

After the run, open the report in a browser or serve it with the Kensa CLI. With the default configuration that's `build/kensa-output`; the clearwave example uses [site mode](../build-plugins/site-mode.md), which assembles all source sets into `build/kensa-site`:

```bash
kensa --dir build/kensa-site
```

Each test invocation includes a **Screenshots** tab in the HTML report showing all captured screenshots in order.

## 5. Selenium Variant

For Selenium, extend `KensaSeleniumUiTest<U>`. Defaults to headless Chrome with CI-friendly flags. Override `configureChromeOptions` to customise.

```kotlin reference title="FeasibilityUiSeleniumTest.kt"
https://github.com/kensa-dev/clearwave-example/blob/master/src/uiTest/kotlin/com/clearwave/ui/FeasibilityUiSeleniumTest.kt
```

The Selenium user stub accesses `driver.webDriver` instead of `driver.page`. The `given`/`and`/`whenever`/`then` DSL and `screenshot()` calls are identical:

```kotlin reference title="FeasibilityUser.kt: Selenium variant"
https://github.com/kensa-dev/clearwave-example/blob/master/src/uiTest/kotlin/com/clearwave/ui/FeasibilityUser.kt#L51-L95
```
