package dev.kensa.example;

public class JavaWithTextBlocks {

    void closingDelimiterOnItsOwnLine() {
        thenItIs("""
                first
                  second
                """);
    }

    void closingDelimiterAfterText() {
        thenItIs("""
                first
                  second""");
    }

    void oneLineOfText() {
        thenItIs("""
                Hello, World!""");
    }

    void doubleQuotes() {
        thenItIs("""
                {"greeting": "Hello, World!"}""");
    }

    void quotesNextToDelimiters() {
        thenItIs("""
                "an "" empty string, \""" and say \"""");
    }

    void escapes() {
        thenItIs("""
                one \
                line,\ttabbed""");
    }

    void joined() {
        thenItIs("""
                "a\"""" + """
                b""");
    }

    void spaceEscapeInAString() {
        thenItIs("a\sb");
    }

    private void thenItIs(String value) {
    }
}
