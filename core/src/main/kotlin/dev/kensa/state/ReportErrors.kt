package dev.kensa.state

import dev.kensa.context.TestContainer
import dev.kensa.parse.RenderError

internal object ReportErrors {

    fun summaryOf(container: TestContainer): String? {
        val failing = container.orderedMethodContainers.filter { it.hasErrors }
        if (failing.isEmpty()) return null

        val lines = failing.flatMap { method -> lines(method, method.invocations.flatMap { it.renderErrors }) }
        return message(container.testClass, failing.size, lines)
    }

    fun summaryOf(testClass: Class<*>, method: TestMethodContainer, invocation: TestInvocation): String? {
        val lines = lines(method, invocation.renderErrors)
        return lines.takeIf { it.isNotEmpty() }?.let { message(testClass, 1, it) }
    }

    private fun lines(method: TestMethodContainer, renderErrors: List<RenderError>): List<String> {
        val name = method.method.name
        val parse = method.parseErrors.map { "$name  ${if (it.lineNumber < 1) "" else "line ${it.lineNumber}: "}${it.message}" }
        val render = renderErrors.distinct().map { "$name  render error (${it.type}): ${it.message}" }
        return parse + render
    }

    private fun message(testClass: Class<*>, tests: Int, lines: List<String>): String {
        val noun = if (tests == 1) "test" else "tests"
        return "Kensa report has errors in $tests $noun of ${testClass.simpleName}:\n" + lines.joinToString("\n") { "  $it" }
    }
}
