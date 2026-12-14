package com.roopesh.pocketmedic.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/** Renders the bits of Markdown the model uses: **bold**, *italic*, headings and bullet lists. */
fun markdown(source: String): AnnotatedString = buildAnnotatedString {
    val lines = source.split("\n")
    lines.forEachIndexed { i, raw ->
        var line = raw
        val trimmed = line.trimStart()
        var heading = false
        when {
            trimmed.startsWith("#") -> {
                line = trimmed.trimStart('#').trimStart()
                heading = true
            }
            trimmed.startsWith("* ") || trimmed.startsWith("- ") -> {
                val indent = line.length - trimmed.length
                line = " ".repeat(indent) + "•  " + trimmed.drop(2)
            }
        }
        if (heading) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inline(line) } else inline(line)
        if (i < lines.lastIndex) append("\n")
    }
}

private fun AnnotatedString.Builder.inline(text: String) {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end < 0) { append(text.substring(i)); return }
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                i = end + 2
            }
            text[i] == '*' && i + 1 < text.length && text[i + 1] != ' ' -> {
                val end = text.indexOf('*', i + 1)
                if (end < 0) { append(text.substring(i)); return }
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(i + 1, end)) }
                i = end + 1
            }
            else -> {
                append(text[i])
                i++
            }
        }
    }
}

/** True when the answer tells the person to get emergency help. */
fun isUrgent(s: String): Boolean {
    val t = s.lowercase()
    return listOf("call 911", "emergency services", "call emergency", "go to the emergency", "seek emergency")
        .any { t.contains(it) }
}
