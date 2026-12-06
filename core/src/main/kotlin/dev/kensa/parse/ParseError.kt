package dev.kensa.parse

internal data class ParseError(
    val lineNumber: Int,
    val message: String,
    val column: Int? = null,
    val detail: String? = null
)
