package android.os

/** The device description extensions read when they tailor a request. */
object Build {
    @JvmField
    val MANUFACTURER: String = "CloudStream"

    @JvmField
    val BRAND: String = "CloudStream"

    @JvmField
    val MODEL: String = "Desktop"

    @JvmField
    val DEVICE: String = "windows"

    @JvmField
    val PRODUCT: String = "cloudstream"

    @JvmField
    val HARDWARE: String = "desktop"

    @JvmField
    val FINGERPRINT: String = "cloudstream/desktop/desktop:14"

    /** Declared as its own class because Java code reads `Build.VERSION.SDK_INT`. */
    object VERSION {
        @JvmField
        val SDK_INT: Int = 34

        @JvmField
        val RELEASE: String = "14"

        @JvmField
        val CODENAME: String = "REL"

        @JvmField
        val INCREMENTAL: String = "1"
    }
}
