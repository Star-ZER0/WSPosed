package org.lsposed.manager.ui.screen.logs

private val logHeader = Regex("""^\[\s*([^]]+)]\s*(.*)$""")
private val timestamp = Regex("""^((?:\d{4}-)?\d\d-\d\d\s+\d\d:\d\d:\d\d[.,]?\d*)""")
private val source = Regex("""(?:^|\s)([VDIWEFA])/([^/]+)$""")
private val stackFrame = Regex("""^\s*(at)\s+(.+)$""")
private val logSection = Regex("""^-+\s+beginning of\s+(.+)$""", RegexOption.IGNORE_CASE)
private val logMarker = Regex("""^-{2,}\s*[^-\s].*-{2,}$""")

internal data class StackFrame(val target: String, val raw: String)

internal data class LogEntry(val line: String, val occurrence: Int, val verbose: Boolean) {
    val key = "$verbose:$occurrence:$line"
    private val match = logHeader.matchEntire(line)
    private val header = match?.groupValues?.get(1).orEmpty().trim()
    val time = timestamp.find(header)?.value.orEmpty()
    private val tag = source.find(header)
    val title = tag?.groupValues?.get(2) ?: header.ifEmpty { line }
    val level = tag?.groupValues?.get(1)
    val message = match?.groupValues?.get(2).orEmpty()
    val frame = stackFrame.matchEntire(message.ifEmpty { line })?.let {
        StackFrame(it.groupValues[2], message.ifEmpty { line })
    }
    val section: String? = run {
        val trimmed = line.trim()
        logSection.matchEntire(trimmed)?.let { "beginning of ${it.groupValues[1]}" }
            ?: trimmed.takeIf { logMarker.matches(it) }
    }
}

internal fun parseLogEntries(text: String, verbose: Boolean): List<LogEntry> {
    val seen = mutableMapOf<String, Int>()
    return text.lineSequence().filterNot(String::isBlank).map { line ->
        val occurrence = seen.getOrDefault(line, 0)
        seen[line] = occurrence + 1
        LogEntry(line, occurrence, verbose)
    }.toList()
}
