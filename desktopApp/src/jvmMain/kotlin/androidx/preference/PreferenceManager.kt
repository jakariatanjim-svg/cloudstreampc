package androidx.preference

import android.content.Context
import android.content.SharedPreferences

/** The one call extension code makes to the preference library. */
object PreferenceManager {
    @JvmStatic
    fun getDefaultSharedPreferences(context: Context): SharedPreferences =
        context.getSharedPreferences("${context.getPackageName()}_preferences", Context.MODE_PRIVATE)
}
