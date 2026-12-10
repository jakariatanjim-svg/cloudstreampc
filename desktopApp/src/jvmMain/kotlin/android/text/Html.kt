package android.text

/** A char sequence that remembers it came out of markup. */
interface Spanned : CharSequence

class SpannedString(private val text: String) : Spanned {
    override val length: Int get() = text.length
    override fun get(index: Int): Char = text[index]
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = text.subSequence(startIndex, endIndex)
    override fun toString(): String = text
}

/** Markup handling for the descriptions extensions show: the tags are dropped. */
object Html {
    @JvmStatic
    fun fromHtml(source: String?): Spanned = SpannedString(strip(source.orEmpty()))

    @JvmStatic
    fun fromHtml(source: String?, flags: Int): Spanned = fromHtml(source)

    @JvmStatic
    fun toHtml(text: Spanned?): String = text?.toString().orEmpty()

    @JvmStatic
    fun escapeHtml(text: String?): String =
        text.orEmpty()
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    private fun strip(source: String): String {
        if (source.isEmpty()) return source
        val out = StringBuilder(source.length)
        var insideTag = false
        var skip = 0
        var index = 0
        while (index < source.length) {
            val c = source[index]
            when {
                c == '<' -> {
                    insideTag = true
                    // A break is a line break once the tag is gone.
                    if (source.startsWith("<br", index, ignoreCase = true)) out.append('\n')
                }

                c == '>' && insideTag -> {
                    insideTag = false
                    skip = 0
                }

                insideTag -> Unit
                c == '&' && source.startsWith("&amp;", index) -> {
                    out.append('&')
                    index += 4
                }

                c == '&' && source.startsWith("&lt;", index) -> {
                    out.append('<')
                    index += 3
                }

                c == '&' && source.startsWith("&gt;", index) -> {
                    out.append('>')
                    index += 3
                }

                c == '&' && source.startsWith("&quot;", index) -> {
                    out.append('"')
                    index += 5
                }

                c == '&' && source.startsWith("&#39;", index) -> {
                    out.append('\'')
                    index += 4
                }

                c == '&' && source.startsWith("&nbsp;", index) -> {
                    out.append(' ')
                    index += 5
                }

                else -> out.append(c)
            }
            if (skip > 0) skip = 0
            index++
        }
        return out.toString()
    }
}
