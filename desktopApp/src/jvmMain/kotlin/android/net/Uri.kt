package android.net

/**
 * Enough of a URI for extension code that parses a link apart before asking for it.
 * The value is kept exactly as it was given, so `toString()` always returns it.
 */
class Uri private constructor(private val value: String) {
    fun getHost(): String? {
        val afterScheme = value.substringAfter("://", "")
        if (afterScheme.isEmpty()) return null
        return afterScheme.substringBefore('/').substringBefore('?').ifEmpty { null }
    }

    fun getPath(): String? {
        val afterScheme = value.substringAfter("://", "")
        val slash = afterScheme.indexOf('/')
        if (slash < 0) return null
        return afterScheme.substring(slash).substringBefore('?').ifEmpty { null }
    }

    fun getLastPathSegment(): String? = getPath()?.trimEnd('/')?.substringAfterLast('/')?.ifEmpty { null }

    fun getQuery(): String? = value.substringAfter('?', "").ifEmpty { null }

    fun getQueryParameter(key: String?): String? {
        if (key == null) return null
        return getQuery()?.split('&')
            ?.map { it.split('=', limit = 2) }
            ?.firstOrNull { it.firstOrNull() == key }
            ?.getOrNull(1)
    }

    override fun toString(): String = value

    override fun equals(other: Any?): Boolean = other is Uri && other.value == value

    override fun hashCode(): Int = value.hashCode()

    companion object {
        @JvmStatic
        fun parse(text: String?): Uri = Uri(text.orEmpty())
    }
}
