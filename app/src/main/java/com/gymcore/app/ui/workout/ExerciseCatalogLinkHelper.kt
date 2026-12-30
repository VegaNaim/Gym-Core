package com.gymcore.app.ui.workout

import android.app.AlertDialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.firebase.auth.FirebaseAuth
import com.gymcore.app.R
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.data.local.ExerciseCatalogEntity
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.util.CustomExerciseMuscleStore
import com.gymcore.app.util.ExerciseMuscleResolver
import com.gymcore.app.utils.UiHelper

/**
 * Automatic rename detection helper.
 * When a user renames an exercise:
 * - Normalizes the new text (ignoring case, diacritics, extra spaces).
 * - If it matches an existing entry in Room `exercise_catalog`, offers linking to inherit
 *   its `exerciseId`, primary/secondary muscles, and historical sets.
 * - If it does NOT exist in the catalog, opens [CustomExerciseMusclePickerDialog] so the user
 *   assigns primary + optional secondary muscles before saving it to Room `exercise_catalog`.
 */
object ExerciseCatalogLinkHelper {

    fun interface Callback {
        fun onResolved(exerciseId: Long, finalName: String)
    }

    @JvmStatic
    fun handleExerciseRename(
        context: Context,
        newRawName: String,
        callback: Callback
    ) {
        val cleanName = newRawName.trim()
        if (cleanName.isEmpty()) return
        val normalized = ExerciseMuscleResolver.normalizeName(cleanName)
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "guest"
        val db = AppDatabase.getInstance(context, uid)
        val mainHandler = Handler(Looper.getMainLooper())

        AppDatabase.databaseWriteExecutor.execute {
            val match = db.exerciseCatalogDao().getByNormalizedNameSync(normalized)
            mainHandler.post {
                if (match != null) {
                    val primaryGroup = MuscleGroup.fromKey(match.primaryMuscle)
                    val primaryLabel = primaryGroup?.let { context.getString(it.labelRes) } ?: ""
                    AlertDialog.Builder(context)
                        .setTitle(R.string.exercise_rename_link_title)
                        .setMessage(
                            context.getString(
                                R.string.exercise_rename_link_message,
                                match.name,
                                primaryLabel
                            )
                        )
                        .setPositiveButton(R.string.exercise_rename_link_confirm) { _, _ ->
                            callback.onResolved(match.id, match.name)
                        }
                        .setNegativeButton(R.string.exercise_rename_keep_text) { _, _ ->
                            callback.onResolved(match.id, cleanName)
                        }
                        .show()
                } else {
                    CustomExerciseMusclePickerDialog.showFull(context, cleanName) { primary, secondary, equipmentKey, notes ->
                        AppDatabase.databaseWriteExecutor.execute {
                            val now = System.currentTimeMillis()
                            val secondaryCsv = secondary
                                .filter { it != primary }
                                .distinct()
                                .joinToString(",") { it.key }
                            val entity = ExerciseCatalogEntity().apply {
                                this.name = cleanName
                                this.normalizedName = normalized
                                this.primaryMuscle = primary.key
                                this.secondaryMuscles = secondaryCsv
                                this.equipment = equipmentKey.trim()
                                this.isCustom = true
                                this.updatedAt = now
                            }
                            val inserted = db.exerciseCatalogDao().insert(entity)
                            val savedId = if (inserted > 0L) {
                                inserted
                            } else {
                                db.exerciseCatalogDao().getByNormalizedNameSync(normalized)?.id ?: 0L
                            }
                            if (savedId > 0L) {
                                db.setLogDao().backfillExerciseIdByName(cleanName, savedId)
                            }
                            CustomExerciseMuscleStore.save(
                                context, cleanName, primary, secondary, equipmentKey, notes
                            )
                            mainHandler.post {
                                UiHelper.showToast(
                                    context,
                                    context.getString(
                                        R.string.custom_muscle_picker_saved_toast,
                                        cleanName,
                                        context.getString(primary.labelRes)
                                    )
                                )
                                callback.onResolved(savedId, cleanName)
                            }
                        }
                    }
                }
            }
        }
    }
}
