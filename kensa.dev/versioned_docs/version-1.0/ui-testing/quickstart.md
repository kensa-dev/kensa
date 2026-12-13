---
title: "Browser Test Automation in Kotlin: Quickstart"
sidebar_label: "UI Testing: Quickstart"
sidebar_position: 2
description: Step-by-step guide to writing a Kensa UI test with Playwright or Selenium, including dependencies, user stubs, and running the tests.
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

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

To attach to a Chrome that is already running, such as a remote or containerised browser, connect over CDP. Each test gets its own context. Kensa closes that context and the Playwright connection, and leaves the browser and its other tabs alone:

<Tabs groupId="lang">
<TabItem value="kotlin" label="Kotlin">

```kotlin
override fun createDriver(): PlaywrightBrowserDriver {
    val playwright = Playwright.create()
    return try {
        val context = playwright.chromium().connectOverCDP(System.getenv("BROWSER_CDP_URL")).newContext()
        PlaywrightBrowserDriver(context.newPage(), listOf(context, playwright))
    } catch (e: Exception) {
        playwright.close()
        throw e
    }
}
```

</TabItem>
<TabItem value="java" label="Java">

```java
@Override
public PlaywrightBrowserDriver createDriver() {
    var playwright = Playwright.create();
    try {
        var context = playwright.chromium().connectOverCDP(System.getenv("BROWSER_CDP_URL")).newContext();
        return new PlaywrightBrowserDriver(context.newPage(), List.of(context, playwright));
    } catch (RuntimeException e) {
        playwright.close();
        throw e;
    }
}
```

</TabItem>
</Tabs>

The browser must be able to reach the app under test: `localhost` in a page URL means the machine running Chrome.

For Selenium, `KensaSeleniumUiTest<U>` runs headless Chrome by default. From **1.0.4** these hooks are available:

```kotlin
override fun headless(): Boolean = false

override fun remoteUrl(): URL? = URI.create("http://grid.example:4444/wd/hub").toURL()

override fun chromeDriverService(): ChromeDriverService? =
    ChromeDriverService.Builder().usingDriverExecutable(File("/opt/chromedriver")).build()
```

`remoteUrl()` selects a `RemoteWebDriver`, and `chromeDriverService()` is then not called. A `RemoteWebDriver` takes viewport-only screenshots, not full-page ones. `createDriver()` is overridable here too.

A hosted grid works the same way. Read the endpoint from the environment, because it usually carries your credentials. The options from `configureChromeOptions` are sent to the remote browser, so set the provider's capabilities there. Those options include `--headless=new` by default, so turn `headless()` off if the provider records video:

<Tabs groupId="lang">
<TabItem value="kotlin" label="Kotlin">

```kotlin
override fun remoteUrl(): URL? = URI.create(System.getenv("SELENIUM_REMOTE_URL")).toURL()

override fun headless(): Boolean = false

override fun configureChromeOptions(options: ChromeOptions) {
    options.setCapability("provider:options", mapOf("name" to "ui-tests"))
}
```

</TabItem>
<TabItem value="java" label="Java">

```java
@Override
protected URL remoteUrl() {
    try {
        return URI.create(System.getenv("SELENIUM_REMOTE_URL")).toURL();
    } catch (MalformedURLException e) {
        throw new IllegalStateException(e);
    }
}

@Override
protected boolean headless() {
    return false;
}

@Override
protected void configureChromeOptions(ChromeOptions options) {
    options.setCapability("provider:options", Map.of("name", "ui-tests"));
}
```

</TabItem>
</Tabs>

Replace `provider:options` with the capability key your provider documents.

If you need something the hooks do not cover, extend `KensaUiTest<D, U>` directly (where `D` is your `BrowserDriver` subtype) and implement `createDriver()` / `createUser()` yourself.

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
