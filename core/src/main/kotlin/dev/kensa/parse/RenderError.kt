package dev.kensa.parse

internal data class RenderError(val type: String, val message: String, val line: Int? = null)
