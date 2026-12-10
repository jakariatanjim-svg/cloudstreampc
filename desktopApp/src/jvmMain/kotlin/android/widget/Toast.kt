package android.widget

/**
 * Extensions sometimes announce something with a toast; there is no window to put it
 * in here, so the message goes to the console instead of being lost.
 */
class Toast private constructor(private var text: CharSequence?) {
    fun show() {
        println("[extensions][toast] ${text?.toString().orEmpty()}")
    }

    fun cancel() = Unit

    fun setText(value: CharSequence?) {
        text = value
    }

    fun setDuration(duration: Int) = Unit

    companion object {
        const val LENGTH_SHORT: Int = 0
        const val LENGTH_LONG: Int = 1

        @JvmStatic
        fun makeText(context: Any?, text: CharSequence?, duration: Int): Toast = Toast(text)
    }
}
