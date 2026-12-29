package dev.kensa.example

class KotlinWithRawStrings {
    private val name = "a name"

    fun oneLine() {
        thenItIs("""Hello, World!""")
    }

    fun quotes() {
        thenItIs("""{"greeting": "Hello, "World""}""")
    }

    fun quotesNextToDelimiters() {
        thenItIs(""""quoted"""")
    }

    fun delimitersOnTheirOwnLines() {
        thenItIs("""
            {
              "greeting": "Hello"
            }
        """)
    }

    fun textNextToDelimiters() {
        thenItIs("""first
second""")
    }

    fun reference() {
        thenItIs("""say "$name" twice""")
    }

    fun referenceBeforeClosingQuote() {
        thenItIs("""say "$name"""")
    }

    fun referenceOnItsOwnLine() {
        thenItIs("""
            one ${name} two
        """)
    }

    fun empty() {
        thenItIs("""""")
    }

    private fun thenItIs(value: String) {}
}
