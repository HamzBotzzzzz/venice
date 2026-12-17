package com.venice.examhelper

object AnswerParser {
    data class Answer(val letter: String, val text: String)

    private val lineRe = Regex(
        """(?im)^\s*(?:jawaban\s*[:=]?\s*)?([A-E])\s*[.)\-:]\s*(.+?)\s*$"""
    )

    fun parse(raw: String): Answer? {
        lineRe.find(raw)?.let { m ->
            val letter = m.groupValues[1].uppercase()
            val text = m.groupValues[2].trim().trim('"', '*', '`')
            if (text.isNotEmpty()) return Answer(letter, text)
        }
        // fallback: huruf tunggal berdiri sendiri
        Regex("""(?m)^\s*([A-E])\s*$""").find(raw)?.let {
            return Answer(it.groupValues[1].uppercase(), "")
        }
        return null
    }
}