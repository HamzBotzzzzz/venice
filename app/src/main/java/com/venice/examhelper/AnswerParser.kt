package com.venice.examhelper

object AnswerParser {

    data class Answer(val letter: String, val text: String)

    private val strict = Regex(
        """(?im)^[\s*_>#•\-]*(?:jawaban\s*[:=]?\s*)?\(?([A-E])\)?\s*[.)\-:]\s*(.{2,140})$"""
    )
    private val loose = Regex("""(?i)\b([A-E])\s*[.)]\s*([^\n]{2,120})""")
    private val alone = Regex("""(?m)^\s*\(?([A-E])\)?\s*$""")

    fun parse(raw: String): Answer? {
        val s = raw.replace("**", "").replace("`", "").replace("__", "")
        strict.find(s)?.let { m ->
            val t = m.groupValues[2].trim().trim('"', '*')
            if (t.isNotEmpty()) return Answer(m.groupValues[1].uppercase(), t)
        }
        loose.find(s)?.let { m ->
            return Answer(m.groupValues[1].uppercase(), m.groupValues[2].trim())
        }
        alone.find(s)?.let { return Answer(it.groupValues[1].uppercase(), "") }
        return null
    }
}
