---
title: Parse and Render Errors in Kensa Reports
sidebar_label: Parse and Render Errors
sidebar_position: 7.5
description: "What Kensa's parse and render errors are, how the report shows them, how to fail a test run on them, and what to do when Kensa cannot parse a statement."
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# Parse and render errors

Kensa builds a report by parsing your test source and rendering values into sentences. Two things can go wrong.

From **1.0.4**: `failOnReportErrors`, a readable message, `column` and `detail` on each parse error, `line` on render errors, `declaringClass` on inherited tests, and Java local variables that render instead of losing the method. Before 1.0.4 the report shows parse and render errors with the parser's own message, and they never fail the build.

| Error | Meaning |
|-------|---------|
| **Parse error** | Kensa could not parse a statement in the test source. The sentence reads "Could not parse this statement", and the error quotes the statement: "Could not parse: ...". |
| **Render error** | A value or sentence could not be rendered, for example a parameter value that could not be resolved, or a parameter fixture that could not be seeded. From 1.0.5 it also covers a property getter, `@RenderedValue` function, or member on a path that throws while Kensa resolves its value; an unset `lateinit` property is not one. |

The report shows both in a **Problems** panel at the top of each invocation. Each parse error shows its line and message. Each render error shows its type and message.

## Rendering and failing are separate

The report always renders what it can. Since 0.7.0 the parser recovers from a bad statement: a statement Kensa cannot parse reads "Could not parse this statement", its error goes in the **Problems** panel, and the rest of the test renders. No setting changes that.

Whether those errors fail the build is a separate choice, and by default they do not: the test keeps its own result.

## Failing the build on errors

To keep errors from piling up unseen, make the build fail when the report has errors. The report renders exactly as it would without the setting; only the build result changes. The setting is off by default.

<Tabs groupId="lang">
<TabItem value="kotlin" label="Kotlin">

```kotlin
Kensa.konfigure {
    failOnReportErrors = true
}
```

</TabItem>
<TabItem value="java" label="Java">

```java
Kensa.configure()
    .withFailOnReportErrors(true);
```

</TabItem>
</Tabs>

See [Configuration](./configuration.md#entry-points) for where to put this.

The system property `kensa.fail.on.report.errors` (`true` or `false`) decides over the code setting whenever it is set and not blank. This lets CI turn it on without touching test code.

<Tabs groupId="build">
<TabItem value="maven" label="Maven">

```xml
<plugin>
    <artifactId>maven-surefire-plugin</artifactId>
    <configuration>
        <systemPropertyVariables>
            <kensa.fail.on.report.errors>true</kensa.fail.on.report.errors>
        </systemPropertyVariables>
    </configuration>
</plugin>
```

</TabItem>
<TabItem value="gradle" label="Gradle">

```kotlin
tasks.test {
    systemProperty("kensa.fail.on.report.errors", "true")
}
```

</TabItem>
<TabItem value="cli" label="Command line">

```bash
mvn test -Dkensa.fail.on.report.errors=true
```

</TabItem>
</Tabs>

A failure lists each test with its errors:

```text
Kensa report has errors in 2 tests of OrderTest:
  placeOrder  line 14: Could not parse: for (int i = 0; i < 3; i++) { ... }
  cancelOrder  render error (ValueResolution): <message>
```

### What fails

Kensa writes the results first, so the report is complete either way.

| Framework | What fails |
|-----------|-----------|
| JUnit 5 and JUnit 6 | The test class, after all its tests have run. The tests keep their own results. |
| Kotest | The spec. Kotest shows an extra failed entry named "After Spec Error" next to the passing tests. |
| TestNG | The test that has the errors. TestNG cannot fail a class without aborting the run. |

A test that Kensa could not parse at all counts as an error.

## What Kensa cannot parse yet

Local variables are not errors, so they never fail the build. A Java local renders as a sentence the way a Kotlin `val` does: `String expected = "Hello, Kensa";` shows as `expected = "Hello, Kensa"`. A local lambda or method reference in Java, and a local lambda or local function in Kotlin, are left out of the report.

The example sources in the Kensa repository show statements that still produce a parse error, and so fail the build when `failOnReportErrors` is on:

| Language | Statements |
|----------|-----------|
| Java | `for` loops, `switch` statements, `try`/`catch` |
| Kotlin | `for` loops, `while` loops |

If you hit one, put a [`/*+ ReplaceSentence: ... */`](./sentence-hints.md) hint before the statement. It is a last resort, see that page.

If the statement is ordinary test code, please [raise an issue](https://github.com/kensa-dev/kensa/issues) so the gap can be closed.

## For tool authors

Errors are in the report JSON. A parse error is on the test method, a render error is on the invocation.

```json
{
  "testMethod": "placeOrder",
  "declaringClass": "com.example.BaseOrderTest",
  "parseErrors": [
    {
      "line": 14,
      "column": 9,
      "message": "Could not parse: for (int i = 0; i < 3; i++) { ... }",
      "detail": "<the parser's own text>"
    }
  ],
  "invocations": [
    {
      "renderErrors": [
        { "type": "ValueResolution", "message": "<message>", "line": 12 }
      ]
    }
  ]
}
```

| Field | Notes |
|-------|-------|
| `parseErrors[].line` | Line in the source file. |
| `parseErrors[].column` | Only when known. |
| `parseErrors[].message` | `Could not parse: <statement>`. |
| `parseErrors[].detail` | The parser's own text. Only when there is one. |
| `renderErrors[].type` | The kind of failure. |
| `renderErrors[].message` | What went wrong. |
| `renderErrors[].line` | Only when known. |
| `declaringClass` | On the test method, only when the test is inherited. Open this class's file for the `line` values. |

All of these keys are absent when empty.
