package com.mugiverse.community.party

/** Something a friend wants the host to do (they can't do it themselves in this party). */
data class PartyAsk(val id: Long, val from: String, val what: String)

/**
 * Chatting in a Watch Party without the keyboard over the show: which ready answers fit, the thumb keys, and small text
 * fixes. Pure logic; the screen is ui/PartyTalk.kt.
 */
object PartyTyping {
    const val MAX_LINE = 200
    const val ERASE = "\u232B"

    /** Half of the letters for each thumb. */
    val LETTERS_LEFT = listOf("qwert", "asdfg", "zxcv")
    val LETTERS_RIGHT = listOf("yuiop", "hjkl", "bnm?")
    val SIGNS_LEFT = listOf("12345", "@#&-(", ".,:'")
    val SIGNS_RIGHT = listOf("67890", ")\"/+", "!*=?")

    private val openQuestion = setOf("who", "whos", "what", "whats", "where", "wheres", "when", "whens", "why", "how", "hows", "which", "whose")
    private val yesNo = setOf("is", "are", "am", "was", "were", "do", "does", "did", "can", "could", "will", "would", "should", "have", "has", "had", "ready", "want", "wanna")

    private fun words(text: String) = text.lowercase().replace("’", "").replace("'", "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Each half of the keys: big under the thumbs on a wide screen, next to each other on a phone held upright. */
    fun halfOf(widthDp: Float): Float = ((widthDp - 26f) / 2f).coerceIn(120f, 246f)

    /** Room for the chat beside the show (wide), or below it (upright). */
    fun beside(widthDp: Float, heightDp: Float): Boolean = widthDp >= 560f && widthDp > heightDp

    /** Upright: what's left for the chat (or the keys) under the whole video, which starts below the camera ([topDp]). */
    fun below(widthDp: Float, heightDp: Float, topDp: Float): Float = (heightDp - topDp - widthDp * 9f / 16f - 10f).coerceIn(minOf(280f, heightDp * 0.6f), maxOf(280f, heightDp * 0.75f))

    /** Three short answers that fit what the friend just said. */
    fun answers(last: String?): List<String> {
        val text = last?.trim().orEmpty()
        val all = words(text)
        val asked = text.endsWith("?") || all.firstOrNull() in yesNo || all.firstOrNull().let { it in openQuestion } && all.size > 1
        if (!asked) return listOf("No way!", "Haha", "Omg")
        // "Wait, who is that?": the question word may come after a comma, so look at the last part
        val part = words(text.trimEnd('?', '!', '.', ' ').substringAfterLast(',').substringAfterLast('.'))
        return if ((part.ifEmpty { all }).firstOrNull() in openQuestion) listOf("No idea", "Wait and see", "Haha") else listOf("Yes", "No", "No way!")
    }

    /** One key: capital at the start and after a sentence, a lone "i" becomes "I", never two spaces or a too long line. */
    fun type(text: String, key: String): String {
        if (text.length + key.length > MAX_LINE) return text
        if (key == " ") {
            if (text.isEmpty() || text.endsWith(" ")) return text
            return loneI(text) + " "
        }
        val start = text.isBlank() || text.trimEnd().lastOrNull() in SENTENCE_END && text.endsWith(" ")
        return text + if (start && key.length == 1) key.uppercase() else key
    }

    private val SENTENCE_END = setOf('.', '!', '?')
    private fun loneI(text: String) = if (text == "i" || text.endsWith(" i")) text.dropLast(1) + "I" else text

    fun erase(text: String): String = when {
        text.length >= 2 && text[text.length - 1].isLowSurrogate() -> text.dropLast(2)
        else -> text.dropLast(1)
    }

    /** The word being typed (null after a space, or when it isn't a plain word). */
    fun wordAtEnd(text: String): String? =
        text.takeLastWhile { it.isLetter() || it == '\'' }.trim('\'').takeIf { it.length >= 2 && text.endsWith(it) }

    /** Swaps the word being typed and goes on with a space, keeping its capital. */
    fun swapWord(text: String, word: String): String {
        val old = wordAtEnd(text) ?: return text
        val new = if (old.first().isUpperCase()) word.replaceFirstChar { it.uppercase() } else word
        val out = text.dropLast(old.length) + new
        return if (out.length >= MAX_LINE) text else "$out "
    }

    /** What the phone heard, ready to send. */
    fun heard(text: String): String = text.trim().replaceFirstChar { it.uppercase() }.take(MAX_LINE)

    fun toSend(text: String): String = loneI(text.trim())

    /** How long a message stays over the show: longer ones a bit longer. */
    fun showsForMs(text: String): Long = (3_500L + text.length * 55L).coerceAtMost(8_000L)
}

/** How messages look over the show (the person's own choice, kept on this device). */
data class ChatLook(val over: Boolean = true, val back: Back = Back.Shade, val right: Boolean = false, val size: Size = Size.Normal, val keys: Int = GLASS) {
    enum class Back { Clear, Shade, Solid }
    enum class Size { Small, Normal, Big }

    fun save(): String = listOf(if (over) "1" else "0", back.name, if (right) "1" else "0", size.name, keys.toString()).joinToString(",")

    companion object {
        fun read(saved: String?): ChatLook {
            val p = saved?.split(",") ?: return ChatLook()
            if (p.size < 4) return ChatLook()
            return ChatLook(p[0] != "0", Back.entries.firstOrNull { it.name == p[1] } ?: Back.Shade, p[2] == "1", Size.entries.firstOrNull { it.name == p[3] } ?: Size.Normal, p.getOrNull(4)?.toIntOrNull()?.takeIf { it in 0..DARKEST } ?: GLASS)
        }

        /** How dark the thumb keys over the show are, in percent (0 = letters only). */
        const val GLASS = 45
        const val DARKEST = 80
    }
}
