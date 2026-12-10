package android.content.res

/**
 * Extensions that ship text alongside their code hold a Resources object. Nothing is
 * packaged here, so the lookups return empty values instead of failing the extension.
 */
class Resources {
    fun getString(id: Int): String = ""

    fun getText(id: Int): CharSequence = ""

    fun getStringArray(id: Int): Array<String> = emptyArray()

    fun getDimension(id: Int): Float = 0f

    fun getDimensionPixelSize(id: Int): Int = 0

    fun getIdentifier(name: String?, defType: String?, defPackage: String?): Int = 0
}
