package com.lokeachess.app.update

enum class NotesBlockKind { HEADING, BULLET, PARAGRAPH }

enum class NotesSpanStyle { BOLD, ITALIC, CODE, LINK }

data class NotesSpan(
    val start: Int,
    val end: Int,
    val style: NotesSpanStyle,
    val url: String? = null,
)

data class NotesBlock(
    val kind: NotesBlockKind,
    val text: String,
    val spans: List<NotesSpan> = emptyList(),
)

data class ReleaseNotes(
    val blocks: List<NotesBlock> = emptyList(),
    val changelogUrl: String? = null,
) {
    val isEmpty: Boolean get() = blocks.isEmpty()

    fun plainText(): String = blocks.joinToString("\n") { block ->
        when (block.kind) {
            NotesBlockKind.BULLET -> "• ${block.text}"
            else -> block.text
        }
    }
}

/**
 * Small Markdown reader for GitHub release notes. GitHub appends an auto-generated
 * "Full Changelog" compare link, which is split out so the card can hide it or show a
 * compact "View changes" action instead of a raw URL line.
 */
object ReleaseNotesFormatter {
    private val HtmlComment = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val FullChangelog = Regex(
        "^[*_\\s]*full changelog[*_\\s]*:?\\s*(https?://\\S+)?\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val Heading = Regex("^\\s{0,3}(#{1,6})\\s+(.*)$")
    private val Bullet = Regex("^\\s*(?:[-*+]|\\d+[.)])\\s+(.*)$")
    private val Fence = Regex("^\\s*```.*$")
    private val HorizontalRule = Regex("^\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*$")
    private val Link = Regex("\\[([^\\]]+)]\\(([^)\\s]+)\\)")

    fun format(notes: String): ReleaseNotes {
        val text = HtmlComment.replace(notes.replace("\r\n", "\n").replace('\r', '\n'), "")
        if (text.isBlank()) return ReleaseNotes()

        val blocks = mutableListOf<NotesBlock>()
        val paragraph = mutableListOf<String>()
        var changelogUrl: String? = null
        var inFence = false

        fun flushParagraph() {
            if (paragraph.isEmpty()) return
            val joined = paragraph.joinToString(" ")
            paragraph.clear()
            if (joined.isNotBlank()) {
                val (plain, spans) = parseInline(joined)
                blocks += NotesBlock(NotesBlockKind.PARAGRAPH, plain, spans)
            }
        }

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd()
            if (Fence.matches(line)) {
                flushParagraph()
                inFence = !inFence
                return@forEach
            }
            if (inFence) {
                if (line.isNotBlank()) {
                    val (plain, spans) = parseInline(line.trim())
                    blocks += NotesBlock(
                        NotesBlockKind.PARAGRAPH,
                        plain,
                        spans + NotesSpan(0, plain.length, NotesSpanStyle.CODE),
                    )
                }
                return@forEach
            }
            if (line.isBlank() || HorizontalRule.matches(line)) {
                flushParagraph()
                return@forEach
            }
            FullChangelog.matchEntire(line.trim())?.let { match ->
                flushParagraph()
                changelogUrl = match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
                return@forEach
            }
            Heading.matchEntire(line)?.let { match ->
                flushParagraph()
                val (plain, spans) = parseInline(match.groupValues[2].trim())
                if (plain.isNotBlank()) blocks += NotesBlock(NotesBlockKind.HEADING, plain, spans)
                return@forEach
            }
            Bullet.matchEntire(line)?.let { match ->
                flushParagraph()
                val (plain, spans) = parseInline(match.groupValues[1].trim())
                if (plain.isNotBlank()) blocks += NotesBlock(NotesBlockKind.BULLET, plain, spans)
                return@forEach
            }
            val stripped = line.trim().removePrefix(">").trim()
            paragraph += stripped
        }
        flushParagraph()
        return ReleaseNotes(blocks = blocks, changelogUrl = changelogUrl)
    }

    fun preview(notes: String, maxBlocks: Int = 3): String =
        format(notes).blocks.take(maxBlocks).joinToString("\n") { block ->
            when (block.kind) {
                NotesBlockKind.BULLET -> "• ${block.text}"
                else -> block.text
            }
        }

    private fun parseInline(raw: String): Pair<String, List<NotesSpan>> {
        val out = StringBuilder()
        val spans = mutableListOf<NotesSpan>()
        var index = 0

        fun appendStyled(startMarker: String, endMarker: String, style: NotesSpanStyle) {
            val end = raw.indexOf(endMarker, index + startMarker.length)
            if (end < 0) {
                out.append(raw[index])
                index++
                return
            }
            val start = out.length
            val (inner, innerSpans) = parseInline(raw.substring(index + startMarker.length, end))
            out.append(inner)
            innerSpans.forEach { span ->
                spans += span.copy(start = span.start + start, end = span.end + start)
            }
            if (out.length > start) spans += NotesSpan(start, out.length, style)
            index = end + endMarker.length
        }

        while (index < raw.length) {
            when {
                raw.startsWith("**", index) -> appendStyled("**", "**", NotesSpanStyle.BOLD)
                raw.startsWith("__", index) -> appendStyled("__", "__", NotesSpanStyle.BOLD)
                raw[index] == '`' -> appendStyled("`", "`", NotesSpanStyle.CODE)
                raw[index] == '[' -> {
                    val match = Link.find(raw, index)
                    if (match != null && match.range.first == index) {
                        val start = out.length
                        val (label, labelSpans) = parseInline(match.groupValues[1])
                        out.append(label)
                        labelSpans.forEach { span ->
                            spans += span.copy(start = span.start + start, end = span.end + start)
                        }
                        spans += NotesSpan(start, out.length, NotesSpanStyle.LINK, match.groupValues[2])
                        index = match.range.last + 1
                    } else {
                        out.append(raw[index])
                        index++
                    }
                }
                raw[index] == '*' || raw[index] == '_' -> {
                    val marker = raw[index].toString()
                    val next = raw.indexOf(marker, index + 1)
                    if (next > index + 1) {
                        val start = out.length
                        val (inner, innerSpans) = parseInline(raw.substring(index + 1, next))
                        out.append(inner)
                        innerSpans.forEach { span ->
                            spans += span.copy(start = span.start + start, end = span.end + start)
                        }
                        if (out.length > start) spans += NotesSpan(start, out.length, NotesSpanStyle.ITALIC)
                        index = next + 1
                    } else {
                        out.append(raw[index])
                        index++
                    }
                }
                else -> {
                    out.append(raw[index])
                    index++
                }
            }
        }
        return out.toString() to spans
    }
}
