package android.util

/**
 * The Android logger, pointed at the console. Extensions call these methods while they
 * load and while they browse; the messages show up in the launcher window's output.
 */
object Log {
    @JvmStatic
    fun v(tag: String?, message: String?): Int = write("V", tag, message)

    @JvmStatic
    fun d(tag: String?, message: String?): Int = write("D", tag, message)

    @JvmStatic
    fun i(tag: String?, message: String?): Int = write("I", tag, message)

    @JvmStatic
    fun w(tag: String?, message: String?): Int = write("W", tag, message)

    @JvmStatic
    fun e(tag: String?, message: String?): Int = write("E", tag, message)

    @JvmStatic
    fun e(tag: String?, message: String?, throwable: Throwable?): Int {
        write("E", tag, message)
        throwable?.printStackTrace()
        return 0
    }

    @JvmStatic
    fun wtf(tag: String?, message: String?): Int = write("W", tag, message)

    @JvmStatic
    fun isLoggable(tag: String?, level: Int): Boolean = true

    @JvmStatic
    fun getStackTraceString(throwable: Throwable?): String = throwable?.stackTraceToString() ?: ""

    private fun write(level: String, tag: String?, message: String?): Int {
        println("[extensions][$level] ${tag.orEmpty()}: ${message.orEmpty()}")
        return 0
    }
}
