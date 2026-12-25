package com.gymcore.app.data.local

import androidx.annotation.StringRes
import com.gymcore.app.R
import java.util.Locale

enum class SetType(
    private val label: String,
    @StringRes val labelRes: Int
) {
    NORMAL("Efectiva", R.string.set_type_normal),
    WARMUP("Calentamiento", R.string.set_type_warmup),
    FAILURE("Al fallo", R.string.set_type_failure),
    DROPSET("Drop set", R.string.set_type_dropset);

    fun displayName(): String = label

    fun next(): SetType {
        val types = values()
        return types[(ordinal + 1) % types.size]
    }

    companion object {
        @JvmStatic
        fun fromValue(value: String?): SetType {
            if (value == null) return NORMAL
            return try {
                valueOf(value.trim().uppercase(Locale.US))
            } catch (_: IllegalArgumentException) {
                NORMAL
            }
        }
    }
}
