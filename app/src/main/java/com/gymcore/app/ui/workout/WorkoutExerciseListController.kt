package com.gymcore.app.ui.workout

import android.animation.LayoutTransition
import android.app.AlertDialog
import android.content.ClipData
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.text.method.DigitsKeyListener
import android.util.TypedValue
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.WorkoutActivity
import com.gymcore.app.WorkoutViewModel
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.models.SetLog
import com.gymcore.app.ui.ExerciseGuideBottomSheet
import com.gymcore.app.ui.WorkoutDialogsHelper
import com.gymcore.app.ui.WorkoutTimerController
import com.gymcore.app.util.PrCalculator
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import java.util.UUID
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Builds and manages the dynamic exercise blocks of an active workout session:
 * - Exact column alignment between headers and set rows via shared [SetColumnSpec]
 *   (tested with large font scales via uniform auto-sizing headers).
 * - Per-exercise rest inputs formatted and editable as `mm:ss` (e.g. `1:30`)
 *   plus a quick `min : seg` picker.
 * - Live routine editing (rename, reorder, add, remove) by stable `blockId` without
 *   destroying views, completed Room sets, or unmarked typed values.
 * - Full draft export & restore for [ActiveWorkoutDraftStore].
 */
class WorkoutExerciseListController(
    private val activity: AppCompatActivity,
    private val viewModel: WorkoutViewModel,
    private val container: LinearLayout,
    private val host: Host
) {

    /**
     * Single source of truth for the 5 set-table columns so header labels
     * (`Serie / Ant. / kg / Reps / ✓`) and set row fields share identical
     * weights, horizontal row padding and per-cell horizontal margins.
     */
    object SetColumnSpec {
        const val WEIGHT_SET = 0.80f
        const val WEIGHT_PREV = 0.96f
        const val WEIGHT_LOAD = 0.99f
        const val WEIGHT_REPS = 0.90f
        const val WEIGHT_CHECK = 0.65f

        const val ROW_PADDING_H_DP = 4
        const val CELL_MARGIN_H_DP = 2

        @JvmStatic
        fun cellParams(heightPx: Int, weight: Float, marginHPx: Int): LinearLayout.LayoutParams {
            return LinearLayout.LayoutParams(0, heightPx, weight).apply {
                setMargins(marginHPx, 0, marginHPx, 0)
            }
        }
    }

    /** Callbacks into the hosting activity (session state, timers, draft persistence and PR celebration). */
    interface Host {
        fun getSessionId(): Long
        fun getCurrentUnit(): String
        fun onStructureModified()
        fun onDraftChanged()
        fun onPersonalRecord(records: PrCalculator.PersonalRecords)
        fun startRestForExercise(restText: String, exerciseName: String)
    }

    private fun interface UnitRefreshListener {
        fun onUnitChanged(oldUnit: String, newUnit: String)
    }

    private class SetRowHandle(
        val row: LinearLayout,
        val tvPrev: TextView,
        val etWeight: EditText,
        val etReps: EditText,
        var isCompleted: Boolean,
        var setType: SetType,
        var notes: String,
        var previousSet: SetLog?
    ) {
        val setLogId: Long
            get() = row.tag as? Long ?: -1L

        fun toDraft(): ActiveWorkoutDraftStore.SetRowDraft {
            return ActiveWorkoutDraftStore.SetRowDraft(
                setLogId,
                isCompleted,
                etWeight.text?.toString() ?: "",
                etReps.text?.toString() ?: "",
                setType.name,
                notes
            )
        }
    }

    private class ExerciseBlockHandle(
        val blockId: String,
        var exerciseName: String,
        val targetReps: String,
        val targetWeightKg: Double,
        val card: LinearLayout,
        val tvTitle: TextView,
        val etRest: EditText,
        val setsContainer: LinearLayout,
        val restoredFromDraft: Boolean
    ) {
        val rows = ArrayList<SetRowHandle>()
        val blockUnitListeners = ArrayList<UnitRefreshListener>()

        fun countCompletedSets(): Int = rows.count { it.isCompleted }
    }

    private val previousSetsByExercise = HashMap<String, List<SetLog>>()
    private val unitRefreshListeners = ArrayList<UnitRefreshListener>()
    private val blocksById = HashMap<String, ExerciseBlockHandle>()

    private var suppressDraftCallbacks = false
    private var draggedExerciseView: View? = null
    private var draggedSetView: View? = null
    private var draggedSetParent: LinearLayout? = null

    private fun notifyDraftChanged() {
        if (!suppressDraftCallbacks) {
            host.onDraftChanged()
        }
    }

    /** Converts every visible weight/header after the global KG/LB unit toggle. */
    fun onUnitChanged(oldUnit: String, newUnit: String) {
        suppressDraftCallbacks = true
        try {
            for (listener in ArrayList(unitRefreshListeners)) {
                listener.onUnitChanged(oldUnit, newUnit)
            }
        } finally {
            suppressDraftCallbacks = false
        }
        notifyDraftChanged()
    }

    /**
     * Rebuilds exercise blocks from Room sets when no rich local draft exists
     * (e.g. legacy session recovery).
     */
    fun restoreExerciseBlocks(
        sets: List<SetLogEntity>,
        fallbackExercises: List<String>?,
        fallbackRests: List<String>?
    ) {
        val setsByExerciseKey = LinkedHashMap<String, MutableList<SetLogEntity>>()
        val displayNameByKey = LinkedHashMap<String, String>()
        val restByKey = HashMap<String, String>()

        if (fallbackExercises != null) {
            for (i in fallbackExercises.indices) {
                val ex = fallbackExercises[i]
                if (ex.trim().isEmpty()) continue
                val key = ex.trim().lowercase(Locale.US)
                displayNameByKey[key] = ex.trim()
                setsByExerciseKey[key] = ArrayList()
                if (fallbackRests != null && i < fallbackRests.size) {
                    val rest = fallbackRests[i]
                    restByKey[key] = rest
                }
            }
        }

        for (entity in sets) {
            if (entity.isDeleted || entity.exerciseName == null || entity.exerciseName.trim().isEmpty()) {
                continue
            }
            val clean = entity.exerciseName.trim()
            val key = clean.lowercase(Locale.US)
            if (!displayNameByKey.containsKey(key)) {
                displayNameByKey[key] = clean
            }
            setsByExerciseKey.getOrPut(key) { ArrayList() }.add(entity)
        }

        suppressDraftCallbacks = true
        try {
            clearAllBlocks()
            for ((key, displayName) in displayNameByKey) {
                val rest = restByKey[key] ?: "1:30"
                val restoredSets = setsByExerciseKey[key]
                val rowDrafts = restoredSets?.map { setLogEntityToDraft(it) } ?: emptyList()
                addExerciseBlockInternal(
                    UUID.randomUUID().toString(),
                    displayName,
                    WorkoutTimerController.parseRestToSeconds(rest, 90),
                    rowDrafts,
                    rowDrafts.isNotEmpty(),
                    -1
                )
            }
        } finally {
            suppressDraftCallbacks = false
        }
    }

    /**
     * Restores exact ordered exercises, rest durations, completed Room sets AND unmarked typed
     * values from [ActiveWorkoutDraftStore], reconciling with Room `roomSets` so no
     * persisted set is ever lost or stale.
     */
    fun restoreFromDraft(
        drafts: List<ActiveWorkoutDraftStore.ExerciseDraft>,
        roomSets: List<SetLogEntity>,
        draftUnit: String
    ) {
        val roomById = HashMap<Long, SetLogEntity>()
        for (s in roomSets) {
            if (!s.isDeleted && s.id > 0L) {
                roomById[s.id] = s
            }
        }
        val matchedRoomIds = HashSet<Long>()
        val activeUnit = host.getCurrentUnit()
        val needsUnitConversion = !draftUnit.equals(activeUnit, ignoreCase = true)

        suppressDraftCallbacks = true
        try {
            clearAllBlocks()
            for (exDraft in drafts) {
                val reconciledRows = ArrayList<ActiveWorkoutDraftStore.SetRowDraft>()
                for (rowDraft in exDraft.rows) {
                    if (rowDraft.completed && rowDraft.setLogId > 0L) {
                        val roomEntity = roomById[rowDraft.setLogId]
                        if (roomEntity != null) {
                            matchedRoomIds.add(roomEntity.id)
                            reconciledRows.add(setLogEntityToDraft(roomEntity))
                            continue
                        }
                    }
                    var weightText = rowDraft.weightText
                    if (needsUnitConversion && weightText.trim().isNotEmpty()) {
                        try {
                            val value = weightText.trim().toDouble()
                            val kg = UnitConverter.toStorageKg(value, draftUnit)
                            val converted = UnitConverter.fromStorageKg(kg, activeUnit)
                            weightText = String.format(Locale.US, "%.1f", converted)
                        } catch (_: NumberFormatException) {
                        }
                    }
                    reconciledRows.add(
                        ActiveWorkoutDraftStore.SetRowDraft(
                            if (rowDraft.completed) rowDraft.setLogId else -1L,
                            rowDraft.completed,
                            weightText,
                            rowDraft.repsText,
                            rowDraft.setType,
                            rowDraft.notes
                        )
                    )
                }
                addExerciseBlockInternal(
                    exDraft.blockId,
                    exDraft.name,
                    exDraft.restSeconds,
                    reconciledRows,
                    true,
                    -1
                )
            }

            // Append any Room completed sets that weren't in the draft yet (crash right after DB write)
            val orphanByEx = LinkedHashMap<String, MutableList<SetLogEntity>>()
            for (s in roomSets) {
                if (s.isDeleted || s.id <= 0L || matchedRoomIds.contains(s.id)) {
                    continue
                }
                if (s.exerciseName == null || s.exerciseName.trim().isEmpty()) {
                    continue
                }
                orphanByEx.getOrPut(s.exerciseName.trim()) { ArrayList() }.add(s)
            }
            for ((exName, orphans) in orphanByEx) {
                val target = findBlockByNameIgnoreCase(exName)
                if (target != null) {
                    for (orphan in orphans) {
                        addSetInputRow(target, setLogEntityToDraft(orphan))
                    }
                } else {
                    val orphanDrafts = orphans.map { setLogEntityToDraft(it) }
                    addExerciseBlockInternal(
                        UUID.randomUUID().toString(),
                        exName,
                        90,
                        orphanDrafts,
                        true,
                        -1
                    )
                }
            }
        } finally {
            suppressDraftCallbacks = false
        }
    }

    /**
     * Applies edits from [LiveRoutineEditorDialog] in-place:
     * - Surviving exercises keep their exact live [LinearLayout] cards and set rows,
     *   preserving 100% of completed sets AND unmarked typed inputs.
     * - Renamed exercises update their title and propagate rename in Room.
     * - Removed exercises delete any completed Room sets cleanly and detach their cards.
     * - Newly added exercises are inserted at their exact target indices.
     *
     * @return `true` if the routine exercise list/order/names changed structurally.
     */
    fun applyLiveEdits(items: List<ActiveWorkoutDraftStore.LiveEditItem>): Boolean {
        val before = exportExerciseDrafts()
        val existing = HashMap(blocksById)
        val keptIds = HashSet<String>()

        val finalOrder = ArrayList<ExerciseBlockHandle>()
        var structureChanged = false

        suppressDraftCallbacks = true
        try {
            // 1. Identify surviving vs new items, rename surviving in-place
            for (item in items) {
                val cleanName = item.name.trim()
                if (cleanName.isEmpty()) {
                    continue
                }
                val block = item.blockId?.let { existing[it] }
                if (block != null) {
                    keptIds.add(block.blockId)
                    if (block.exerciseName != cleanName) {
                        val oldName = block.exerciseName
                        block.exerciseName = cleanName
                        block.tvTitle.text = cleanName
                        block.tvTitle.contentDescription =
                            activity.getString(R.string.cd_edit_exercise_name, cleanName)
                        val prev = previousSetsByExercise.remove(oldName)
                        if (prev != null) {
                            previousSetsByExercise[cleanName] = prev
                        }
                        if (host.getSessionId() > 0L) {
                            viewModel.renameSessionExercise(host.getSessionId(), oldName, cleanName)
                        }
                        structureChanged = true
                    }
                    finalOrder.add(block)
                } else {
                    // Create new exercise card detached first, then place at exact target order
                    val created = buildExerciseBlockHandle(
                        UUID.randomUUID().toString(),
                        cleanName,
                        if (item.restSeconds > 0) item.restSeconds else 90,
                        emptyList(),
                        false
                    )
                    finalOrder.add(created)
                    structureChanged = true
                }
            }

            // 2. Delete removed exercises and their completed Room sets
            for (oldBlock in existing.values) {
                if (!keptIds.contains(oldBlock.blockId)) {
                    structureChanged = true
                    deleteBlockCompletedSetsInRoom(oldBlock)
                    unregisterBlock(oldBlock)
                }
            }

            // 3. Detect pure reorder if size matches
            if (!structureChanged) {
                if (finalOrder.size != before.size) {
                    structureChanged = true
                } else {
                    for (i in finalOrder.indices) {
                        if (finalOrder[i].blockId != before[i].blockId) {
                            structureChanged = true
                            break
                        }
                    }
                }
            }

            // 4. Re-arrange live card views in container without recreating them
            val savedTransition: LayoutTransition? = container.layoutTransition
            container.layoutTransition = null
            container.removeAllViews()
            for (block in finalOrder) {
                (block.card.parent as? ViewGroup)?.removeView(block.card)
                container.addView(block.card)
            }
            container.layoutTransition = savedTransition
        } finally {
            suppressDraftCallbacks = false
        }

        if (structureChanged) {
            host.onStructureModified()
        }
        notifyDraftChanged()
        return structureChanged
    }

    fun exportExerciseDrafts(): List<ActiveWorkoutDraftStore.ExerciseDraft> {
        val result = ArrayList<ActiveWorkoutDraftStore.ExerciseDraft>()
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            val block = child.tag as? ExerciseBlockHandle ?: continue
            val name = block.exerciseName.trim()
            if (name.isEmpty()) {
                continue
            }
            val restSec = WorkoutTimerController.parseRestToSeconds(
                block.etRest.text?.toString() ?: "",
                90
            )
            val rowDrafts = ArrayList<ActiveWorkoutDraftStore.SetRowDraft>()
            for (r in 0 until block.setsContainer.childCount) {
                val rowView = block.setsContainer.getChildAt(r)
                val handle = findRowHandle(block, rowView)
                if (handle != null) {
                    rowDrafts.add(handle.toDraft())
                }
            }
            result.add(ActiveWorkoutDraftStore.ExerciseDraft(block.blockId, name, restSec, rowDrafts))
        }
        return result
    }

    private fun clearAllBlocks() {
        container.removeAllViews()
        blocksById.clear()
        unitRefreshListeners.clear()
        previousSetsByExercise.clear()
    }

    private fun findBlockByNameIgnoreCase(name: String): ExerciseBlockHandle? {
        return blocksById.values.firstOrNull { it.exerciseName.equals(name, ignoreCase = true) }
    }

    private fun findRowHandle(block: ExerciseBlockHandle, rowView: View): SetRowHandle? {
        return block.rows.firstOrNull { it.row === rowView }
    }

    private fun deleteBlockCompletedSetsInRoom(block: ExerciseBlockHandle) {
        for (row in block.rows) {
            val setId = row.setLogId
            if (row.isCompleted && setId > 0L) {
                viewModel.deleteSet(setId)
            }
        }
    }

    private fun unregisterBlock(block: ExerciseBlockHandle) {
        blocksById.remove(block.blockId)
        unitRefreshListeners.removeAll(block.blockUnitListeners.toSet())
        block.blockUnitListeners.clear()
    }

    private fun setLogEntityToDraft(entity: SetLogEntity): ActiveWorkoutDraftStore.SetRowDraft {
        val weightStr = String.format(
            Locale.US,
            "%.1f",
            UnitConverter.fromStorageKg(entity.weightKg, host.getCurrentUnit())
        )
        return ActiveWorkoutDraftStore.SetRowDraft(
            entity.id,
            entity.isCompleted,
            weightStr,
            entity.reps.toString(),
            entity.setType,
            entity.notes
        )
    }

    private fun dp(value: Int): Int {
        return (value * activity.resources.displayMetrics.density).roundToInt()
    }

    private fun showEditExerciseNameDialog(block: ExerciseBlockHandle) {
        val oldName = block.exerciseName
        val input = EditText(activity).apply {
            isSingleLine = true
            setText(oldName)
            setSelection(length())
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val containerBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(4))
            addView(
                input,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val btnMuscle = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.custom_muscle_picker_button)
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(10)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.accent_analytics))
            setStrokeColorResource(R.color.accent_analytics)
            strokeWidth = dp(1)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)).apply {
                setMargins(0, dp(10), 0, 0)
            }
            setOnClickListener {
                UiHelper.vibrateClick(activity)
                var candidate = input.text.toString().trim()
                if (candidate.isEmpty()) candidate = oldName
                val targetName = candidate
                CustomExerciseMusclePickerDialog.show(activity, targetName) { primary, _ ->
                    UiHelper.showToast(
                        activity,
                        activity.getString(
                            R.string.custom_muscle_picker_saved_toast,
                            targetName,
                            activity.getString(primary.labelRes)
                        )
                    )
                }
            }
        }
        containerBox.addView(btnMuscle)

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.dialog_edit_exercise_title)
            .setView(containerBox)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updatedName = input.text.toString().trim()
                if (updatedName.isEmpty()) {
                    input.error = activity.getString(R.string.error_enter_name)
                    return@setOnClickListener
                }
                dialog.dismiss()
                if (updatedName == oldName) {
                    return@setOnClickListener
                }
                block.exerciseName = updatedName
                block.tvTitle.text = updatedName
                block.tvTitle.contentDescription =
                    activity.getString(R.string.cd_edit_exercise_name, updatedName)
                val previous = previousSetsByExercise.remove(oldName)
                if (previous != null) {
                    previousSetsByExercise[updatedName] = previous
                }
                host.onStructureModified()
                if (host.getSessionId() > 0L) {
                    viewModel.renameSessionExercise(host.getSessionId(), oldName, updatedName)
                }
                notifyDraftChanged()
            }
        }
        dialog.show()
    }

    // ================= ARRASTRAR Y SOLTAR (LONG PRESS) =================

    private fun enableExerciseDrag(handleView: View, exerciseCard: LinearLayout) {
        handleView.setOnLongClickListener {
            HapticFeedbackHelper.dragStarted(activity)
            draggedExerciseView = exerciseCard
            val data = ClipData.newPlainText("exercise", "move")
            val shadowBuilder = View.DragShadowBuilder(exerciseCard)
            exerciseCard.alpha = 0.6f
            exerciseCard.startDragAndDrop(data, shadowBuilder, exerciseCard, 0)
            true
        }

        exerciseCard.setOnDragListener { targetView, event ->
            val dragged = draggedExerciseView
            if (dragged == null || dragged === targetView) {
                return@setOnDragListener event.action == DragEvent.ACTION_DRAG_STARTED
            }
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> true
                DragEvent.ACTION_DRAG_ENTERED -> {
                    val fromIdx = container.indexOfChild(dragged)
                    val toIdx = container.indexOfChild(targetView)
                    if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                        container.removeViewAt(fromIdx)
                        container.addView(dragged, toIdx)
                        host.onStructureModified()
                        notifyDraftChanged()
                    }
                    true
                }
                DragEvent.ACTION_DROP, DragEvent.ACTION_DRAG_ENDED -> {
                    dragged.alpha = 1.0f
                    if (event.action == DragEvent.ACTION_DRAG_ENDED) {
                        draggedExerciseView = null
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun enableSetDrag(
        handleView: View,
        setRow: LinearLayout,
        block: ExerciseBlockHandle
    ) {
        val setsContainer = block.setsContainer
        handleView.setOnLongClickListener {
            HapticFeedbackHelper.dragStarted(activity)
            draggedSetView = setRow
            draggedSetParent = setsContainer
            val data = ClipData.newPlainText("set", "move")
            val shadowBuilder = View.DragShadowBuilder(setRow)
            setRow.alpha = 0.55f
            setRow.startDragAndDrop(data, shadowBuilder, setRow, 0)
            true
        }

        setRow.setOnDragListener { targetView, event ->
            val dragged = draggedSetView
            if (dragged == null || draggedSetParent !== setsContainer || dragged === targetView) {
                return@setOnDragListener event.action == DragEvent.ACTION_DRAG_STARTED
            }
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> true
                DragEvent.ACTION_DRAG_ENTERED -> {
                    val fromIdx = setsContainer.indexOfChild(dragged)
                    val toIdx = setsContainer.indexOfChild(targetView)
                    if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                        setsContainer.removeViewAt(fromIdx)
                        setsContainer.addView(dragged, toIdx)
                        if (fromIdx < block.rows.size && toIdx < block.rows.size) {
                            val moved = block.rows.removeAt(fromIdx)
                            block.rows.add(toIdx, moved)
                        }
                        renumberSets(setsContainer)
                        notifyDraftChanged()
                    }
                    true
                }
                DragEvent.ACTION_DROP, DragEvent.ACTION_DRAG_ENDED -> {
                    dragged.alpha = 1.0f
                    renumberSets(setsContainer)
                    if (event.action == DragEvent.ACTION_DRAG_ENDED) {
                        draggedSetView = null
                        draggedSetParent = null
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun renumberSets(setsContainer: LinearLayout) {
        for (i in 0 until setsContainer.childCount) {
            val child = setsContainer.getChildAt(i)
            val tvNum = child.findViewWithTag<TextView>("set_number_tv")
            if (tvNum != null) {
                tvNum.text = (i + 1).toString()
            }
        }
    }

    // ================= EJERCICIOS Y SERIES =================

    fun loadExerciseBlock(
        exerciseName: String,
        initialRest: String,
        restoredSets: List<SetLogEntity>
    ) {
        loadExerciseBlock(
            exerciseName,
            initialRest,
            RoutineExerciseConfig.DEFAULT_TARGET_SETS,
            RoutineExerciseConfig.DEFAULT_TARGET_REPS,
            restoredSets
        )
    }

    fun loadConfiguredExerciseBlock(config: RoutineExerciseConfig) {
        loadExerciseBlock(
            config.name,
            config.formattedRestMmSs,
            config.targetSets,
            config.targetReps,
            config.targetWeightKg,
            emptyList()
        )
    }

    fun loadExerciseBlock(
        exerciseName: String,
        initialRest: String,
        targetSets: Int,
        targetReps: String?,
        restoredSets: List<SetLogEntity>
    ) {
        loadExerciseBlock(exerciseName, initialRest, targetSets, targetReps, 0.0, restoredSets)
    }

    fun loadExerciseBlock(
        exerciseName: String,
        initialRest: String,
        targetSets: Int,
        targetReps: String?,
        targetWeightKg: Double,
        restoredSets: List<SetLogEntity>
    ) {
        val rowDrafts = restoredSets.map { setLogEntityToDraft(it) }
        val restSec = WorkoutTimerController.parseRestToSeconds(initialRest, 90)
        addExerciseBlockInternal(
            UUID.randomUUID().toString(),
            exerciseName,
            restSec,
            RoutineExerciseConfig.clampSets(targetSets),
            RoutineExerciseConfig.sanitizeReps(targetReps),
            targetWeightKg,
            rowDrafts,
            rowDrafts.isNotEmpty(),
            -1
        )
        notifyDraftChanged()
    }

    private fun addExerciseBlockInternal(
        blockId: String,
        exerciseName: String,
        initialRestSeconds: Int,
        initialRowsData: List<ActiveWorkoutDraftStore.SetRowDraft>,
        restoredFromDraft: Boolean,
        insertIndex: Int
    ) {
        addExerciseBlockInternal(
            blockId,
            exerciseName,
            initialRestSeconds,
            RoutineExerciseConfig.DEFAULT_TARGET_SETS,
            RoutineExerciseConfig.DEFAULT_TARGET_REPS,
            0.0,
            initialRowsData,
            restoredFromDraft,
            insertIndex
        )
    }

    private fun addExerciseBlockInternal(
        blockId: String,
        exerciseName: String,
        initialRestSeconds: Int,
        targetSets: Int,
        targetReps: String,
        targetWeightKg: Double,
        initialRowsData: List<ActiveWorkoutDraftStore.SetRowDraft>,
        restoredFromDraft: Boolean,
        insertIndex: Int
    ) {
        val block = buildExerciseBlockHandle(
            blockId,
            exerciseName,
            initialRestSeconds,
            targetSets,
            targetReps,
            targetWeightKg,
            initialRowsData,
            restoredFromDraft
        )
        if (insertIndex in 0..container.childCount) {
            container.addView(block.card, insertIndex)
        } else {
            container.addView(block.card)
        }
    }

    private fun buildExerciseBlockHandle(
        blockId: String,
        exerciseName: String,
        initialRestSeconds: Int,
        initialRowsData: List<ActiveWorkoutDraftStore.SetRowDraft>,
        restoredFromDraft: Boolean
    ): ExerciseBlockHandle {
        return buildExerciseBlockHandle(
            blockId,
            exerciseName,
            initialRestSeconds,
            RoutineExerciseConfig.DEFAULT_TARGET_SETS,
            RoutineExerciseConfig.DEFAULT_TARGET_REPS,
            0.0,
            initialRowsData,
            restoredFromDraft
        )
    }

    private fun buildExerciseBlockHandle(
        blockId: String,
        exerciseName: String,
        initialRestSeconds: Int,
        targetSets: Int,
        targetReps: String,
        targetWeightKg: Double,
        initialRowsData: List<ActiveWorkoutDraftStore.SetRowDraft>,
        restoredFromDraft: Boolean
    ): ExerciseBlockHandle {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded)
            setPadding(dp(10), dp(12), dp(10), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(12))
            }
        }

        val titleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }

        val tvDragHandle = TextView(activity).apply {
            text = "☰"
            textSize = 15f
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            setPadding(dp(4), 0, dp(6), 0)
        }

        val tvExName = TextView(activity).apply {
            text = exerciseName
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            contentDescription = activity.getString(R.string.cd_edit_exercise_name, exerciseName)
        }
        UiHelper.attachPressAnimation(tvExName)

        val btnExerciseGuide = ImageButton(activity).apply {
            setImageResource(R.drawable.ic_info)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            contentDescription = activity.getString(R.string.cd_exercise_guide)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                setMargins(dp(4), 0, dp(6), 0)
            }
        }
        UiHelper.attachPressAnimation(btnExerciseGuide)

        val btnDeleteExercise = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.btn_remove_short)
            textSize = 12f
            setPadding(dp(8), 0, dp(8), 0)
            cornerRadius = dp(12)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.negative_drop))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(1)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32))
        }

        enableExerciseDrag(tvDragHandle, card)

        titleRow.addView(tvDragHandle)
        titleRow.addView(tvExName)
        titleRow.addView(btnExerciseGuide)
        titleRow.addView(btnDeleteExercise)
        card.addView(titleRow)

        // Rest row: label (without "(seg)"/"(sec)") + mm:ss EditText + quick min:sec picker button
        val restRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }

        val tvRestLabel = TextView(activity).apply {
            setText(R.string.label_exercise_rest_seconds)
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val formattedRest = WorkoutTimerController.formatRestSecondsMmSs(initialRestSeconds)
        val etExerciseRest = EditText(activity).apply {
            tag = "exercise_rest_et"
            setText(formattedRest)
            hint = "1:30"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
            keyListener = DigitsKeyListener.getInstance("0123456789:")
            filters = arrayOf(InputFilter.LengthFilter(5))
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            textSize = 13f
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(38))
            setOnClickListener { UiHelper.vibrateClick(activity) }
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) {
                    UiHelper.vibrateClick(activity)
                } else {
                    val parsedSec = WorkoutTimerController.parseRestToSeconds(text.toString(), 90)
                    val normalized = WorkoutTimerController.formatRestSecondsMmSs(parsedSec)
                    if (normalized != text.toString()) {
                        setText(normalized)
                    }
                    notifyDraftChanged()
                }
            }
            addTextChangedListener(simpleTextWatcher { notifyDraftChanged() })
        }

        val btnRestPicker = MaterialButton(activity).apply {
            isAllCaps = false
            text = "⏱"
            textSize = 15f
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            cornerRadius = dp(10)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(1)
            contentDescription = activity.getString(R.string.workout_rest_picker_cd)
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                setMargins(dp(6), 0, 0, 0)
            }
            setOnClickListener {
                UiHelper.vibrateClick(activity)
                val curSec = WorkoutTimerController.parseRestToSeconds(etExerciseRest.text.toString(), 90)
                WorkoutDialogsHelper.showRestDurationPickerDialog(activity, curSec) { pickedSec ->
                    etExerciseRest.setText(WorkoutTimerController.formatRestSecondsMmSs(pickedSec))
                    notifyDraftChanged()
                }
            }
        }
        UiHelper.attachPressAnimation(btnRestPicker)

        restRow.addView(tvRestLabel)
        restRow.addView(etExerciseRest)
        restRow.addView(btnRestPicker)
        card.addView(restRow)

        // Table header row sharing exact SetColumnSpec horizontal padding & cell margins with set rows
        val rowPadH = dp(SetColumnSpec.ROW_PADDING_H_DP)
        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(rowPadH, 0, rowPadH, dp(4))
        }

        val tvUnitHeader = makeHeaderText(
            host.getCurrentUnit().lowercase(Locale.US),
            SetColumnSpec.WEIGHT_LOAD
        ).apply {
            setTextColor(ContextCompat.getColor(activity, R.color.accent_workout))
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(4), dp(2), dp(4), dp(2))
            isClickable = true
            isFocusable = true
            contentDescription = activity.getString(R.string.cd_toggle_weight_unit)
            setOnClickListener {
                (activity as? WorkoutActivity)?.toggleWorkoutUnitFromChild()
            }
        }
        UiHelper.attachPressAnimation(tvUnitHeader)
        headerRow.addView(makeHeaderText(activity.getString(R.string.col_set), SetColumnSpec.WEIGHT_SET))
        headerRow.addView(makeHeaderText(activity.getString(R.string.col_previous_short), SetColumnSpec.WEIGHT_PREV))
        headerRow.addView(tvUnitHeader)
        headerRow.addView(makeHeaderText(activity.getString(R.string.col_reps), SetColumnSpec.WEIGHT_REPS))
        headerRow.addView(makeHeaderText("✓", SetColumnSpec.WEIGHT_CHECK))
        card.addView(headerRow)

        val setsContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        UiHelper.enableSmoothLayoutTransitions(setsContainer)
        card.addView(setsContainer)

        val block = ExerciseBlockHandle(
            blockId,
            exerciseName,
            RoutineExerciseConfig.sanitizeReps(targetReps),
            RoutineExerciseConfig.sanitizeWeightKg(targetWeightKg),
            card,
            tvExName,
            etExerciseRest,
            setsContainer,
            restoredFromDraft
        )
        card.tag = block
        blocksById[blockId] = block

        btnExerciseGuide.setOnClickListener {
            UiHelper.vibrateClick(activity)
            ExerciseGuideBottomSheet.newInstance(block.exerciseName)
                .show(activity.supportFragmentManager, "exercise_guide")
        }

        val headerUnitListener = UnitRefreshListener { _, newUnit ->
            tvUnitHeader.text = newUnit.lowercase(Locale.US)
        }
        unitRefreshListeners.add(headerUnitListener)
        block.blockUnitListeners.add(headerUnitListener)

        tvExName.setOnClickListener {
            UiHelper.vibrateClick(activity)
            showEditExerciseNameDialog(block)
        }

        btnDeleteExercise.setOnClickListener {
            UiHelper.vibrateClick(activity)
            val logged = block.countCompletedSets()
            val performDelete = Runnable {
                deleteBlockCompletedSetsInRoom(block)
                unregisterBlock(block)
                container.removeView(card)
                host.onStructureModified()
                notifyDraftChanged()
            }
            if (logged > 0) {
                AlertDialog.Builder(activity)
                    .setTitle(R.string.workout_live_edit_remove_logged_title)
                    .setMessage(
                        activity.getString(
                            R.string.workout_live_edit_remove_logged_msg,
                            block.exerciseName,
                            logged
                        )
                    )
                    .setPositiveButton(R.string.common_remove) { _, _ ->
                        UiHelper.vibrateSuccess(activity)
                        performDelete.run()
                    }
                    .setNegativeButton(R.string.common_cancel) { _, _ ->
                        UiHelper.vibrateClick(activity)
                    }
                    .show()
            } else {
                WorkoutDialogsHelper.showRemoveExerciseDialog(activity, block.exerciseName, performDelete)
            }
        }

        val initialRows = maxOf(RoutineExerciseConfig.clampSets(targetSets), initialRowsData.size)
        for (i in 0 until initialRows) {
            val rowDraft = if (i < initialRowsData.size) initialRowsData[i] else null
            addSetInputRow(block, rowDraft)
            if (i < block.rows.size) {
                bindPrevAndHints(block.rows[i], null, host.getCurrentUnit(), block.targetReps)
            }
        }

        val actionsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }

        val btnAddSet = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.btn_add_set)
            textSize = 13f
            cornerRadius = dp(12)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(1)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                setMargins(0, 0, dp(6), 0)
            }
            setOnClickListener {
                UiHelper.vibrateClick(activity)
                addSetInputRow(block, null)
                notifyDraftChanged()
            }
        }

        val btnRemoveSet = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.btn_remove_short)
            textSize = 13f
            cornerRadius = dp(12)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.negative_drop))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(1)
            layoutParams = LinearLayout.LayoutParams(dp(106), dp(38))
            setOnClickListener {
                UiHelper.vibrateClick(activity)
                val count = setsContainer.childCount
                if (count <= 1) {
                    return@setOnClickListener
                }
                showSelectSetToRemoveDialog(block, setsContainer)
            }
        }

        UiHelper.attachPressAnimation(btnAddSet, btnRemoveSet)
        actionsRow.addView(btnAddSet)
        actionsRow.addView(btnRemoveSet)
        card.addView(actionsRow)

        // Asynchronously hydrate previous-session comparison (ANT.) without disrupting block order
        hydratePreviousSetsAsync(block)
        return block
    }

    private fun showSelectSetToRemoveDialog(
        block: ExerciseBlockHandle,
        setsContainer: LinearLayout
    ) {
        val count = setsContainer.childCount
        val unitLower = host.getCurrentUnit().lowercase(Locale.US)
        val labels = Array(count) { i ->
            val child = setsContainer.getChildAt(i)
            val handle = findRowHandle(block, child)
            val wText = handle?.etWeight?.text?.toString()?.trim() ?: ""
            val rText = handle?.etReps?.text?.toString()?.trim() ?: ""
            if (wText.isEmpty() && rText.isEmpty()) {
                activity.getString(R.string.workout_remove_set_row_empty, i + 1)
            } else {
                val safeW = wText.ifEmpty { "0" }
                val safeR = rText.ifEmpty { "0" }
                activity.getString(R.string.workout_remove_set_row_format, i + 1, safeW, unitLower, safeR)
            }
        }
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.workout_remove_set_dialog_title, block.exerciseName))
            .setItems(labels) { _, which ->
                if (which < 0 || which >= setsContainer.childCount) {
                    return@setItems
                }
                val targetRow = setsContainer.getChildAt(which)
                val tag = targetRow.tag
                if (tag is Long && tag > 0L) {
                    viewModel.deleteSet(tag)
                }
                val removed = findRowHandle(block, targetRow)
                setsContainer.removeViewAt(which)
                if (removed != null) {
                    block.rows.remove(removed)
                }
                renumberSets(setsContainer)
                notifyDraftChanged()
                UiHelper.vibrateSuccess(activity)
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun hydratePreviousSetsAsync(block: ExerciseBlockHandle) {
        if (host.getSessionId() <= 0L) {
            return
        }
        val queryName = block.exerciseName
        val liveData: LiveData<List<SetLog>> =
            viewModel.observePreviousSessionSets(queryName, host.getSessionId())
        liveData.observe(
            activity,
            object : Observer<List<SetLog>> {
                override fun onChanged(value: List<SetLog>) {
                    liveData.removeObserver(this)
                    if (activity.isFinishing || activity.isDestroyed || !blocksById.containsKey(block.blockId)) {
                        return
                    }
                    previousSetsByExercise[block.exerciseName] = value

                    val wasSuppressed = suppressDraftCallbacks
                    suppressDraftCallbacks = true
                    try {
                        if (!block.restoredFromDraft && value.size > block.rows.size) {
                            val extra = value.size - block.rows.size
                            repeat(extra) {
                                addSetInputRow(block, null)
                            }
                        }
                        val unit = host.getCurrentUnit()
                        for (i in block.rows.indices) {
                            val row = block.rows[i]
                            val prev = if (i < value.size) value[i] else null
                            row.previousSet = prev
                            bindPrevAndHints(row, prev, unit, block.targetReps)
                        }
                    } finally {
                        suppressDraftCallbacks = wasSuppressed
                    }
                }
            }
        )
    }

    private fun bindPrevAndHints(
        row: SetRowHandle,
        prevSet: SetLog?,
        unit: String,
        targetReps: String = ""
    ) {
        if (prevSet != null) {
            val prevW = UnitConverter.fromStorageKg(prevSet.weightKg, unit)
            row.tvPrev.text = String.format(Locale.US, "%.1f×%d", prevW, prevSet.reps)
            row.tvPrev.setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray))
            row.etWeight.hint = String.format(Locale.US, "%.1f", prevW)
            row.etReps.hint = prevSet.reps.toString()
        } else {
            row.tvPrev.text = "-"
            row.tvPrev.setTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            row.etWeight.hint = "0"
            row.etReps.hint = targetReps.ifEmpty { "0" }
        }
    }

    fun exportCurrentRoutineConfigs(): List<RoutineExerciseConfig> {
        val drafts = exportExerciseDrafts()
        val configs = ArrayList<RoutineExerciseConfig>(drafts.size)
        for (d in drafts) {
            val block = blocksById[d.blockId]
            val targetReps = block?.targetReps ?: RoutineExerciseConfig.DEFAULT_TARGET_REPS
            var weightKg = block?.targetWeightKg ?: 0.0
            for (r in d.rows) {
                val rawWeight = r.weightText
                if (rawWeight != null && rawWeight.trim().isNotEmpty()) {
                    try {
                        val disp = rawWeight.trim().replace(',', '.').toDouble()
                        if (disp.isFinite() && disp > 0.0) {
                            weightKg = UnitConverter.toStorageKg(disp, host.getCurrentUnit())
                            break
                        }
                    } catch (_: NumberFormatException) {
                    }
                }
            }
            val setsCount = maxOf(1, d.rows.size)
            configs.add(RoutineExerciseConfig(d.name, setsCount, targetReps, d.restSeconds, weightKg))
        }
        return configs
    }

    private fun makeHeaderText(text: String, weight: Float): TextView {
        return TextView(activity).apply {
            this.text = text
            gravity = Gravity.CENTER
            maxLines = 1
            isSingleLine = true
            includeFontPadding = false
            setTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = SetColumnSpec.cellParams(
                dp(24),
                weight,
                dp(SetColumnSpec.CELL_MARGIN_H_DP)
            )
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this,
                8,
                11,
                1,
                TypedValue.COMPLEX_UNIT_SP
            )
        }
    }

    private fun addSetInputRow(
        block: ExerciseBlockHandle,
        restoredRow: ActiveWorkoutDraftStore.SetRowDraft?
    ) {
        val setsContainer = block.setsContainer
        val etExerciseRest = block.etRest

        val initialSetNumber = setsContainer.childCount + 1
        val marginHPx = dp(SetColumnSpec.CELL_MARGIN_H_DP)
        val rowPadHPx = dp(SetColumnSpec.ROW_PADDING_H_DP)

        val prevList = previousSetsByExercise[block.exerciseName]
        val prevSet = if (prevList != null && initialSetNumber - 1 < prevList.size) {
            prevList[initialSetNumber - 1]
        } else {
            null
        }

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(rowPadHPx, dp(4), rowPadHPx, dp(4))
            tag = if (restoredRow != null && restoredRow.completed) restoredRow.setLogId else -1L
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(4))
            }
            background = ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded)
        }

        val setColContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = SetColumnSpec.cellParams(dp(38), SetColumnSpec.WEIGHT_SET, marginHPx)
        }

        val tvSetNum = TextView(activity).apply {
            tag = "set_number_tv"
            text = initialSetNumber.toString()
            gravity = Gravity.CENTER
            maxLines = 1
            includeFontPadding = false
            setTextColor(ContextCompat.getColor(activity, R.color.text_white))
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
        }

        val tvSetType = TextView(activity).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            isSingleLine = true
            includeFontPadding = false
            textSize = 8.5f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(1), 0, dp(1), 0)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this,
                6,
                9,
                1,
                TypedValue.COMPLEX_UNIT_SP
            )
        }

        setColContainer.addView(tvSetNum)
        setColContainer.addView(tvSetType)
        enableSetDrag(setColContainer, row, block)

        val tvPrev = TextView(activity).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            isSingleLine = true
            includeFontPadding = false
            layoutParams = SetColumnSpec.cellParams(dp(38), SetColumnSpec.WEIGHT_PREV, marginHPx)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this,
                8,
                11,
                1,
                TypedValue.COMPLEX_UNIT_SP
            )
        }

        val etWeight = createDarkInput(
            "0",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            SetColumnSpec.WEIGHT_LOAD,
            marginHPx
        ).apply {
            contentDescription = activity.getString(R.string.cd_weight_plate_hint)
            setOnLongClickListener {
                var targetWeight = 0.0
                try {
                    targetWeight = text.toString().trim().toDouble()
                } catch (_: NumberFormatException) {
                }
                val unitCallback: Consumer<String>? = (activity as? WorkoutActivity)?.let { act ->
                    Consumer { newUnit -> act.applyUnitChange(newUnit) }
                }
                WorkoutDialogsHelper.showPlateCalculatorDialog(
                    activity,
                    host.getCurrentUnit(),
                    targetWeight,
                    unitCallback
                )
                true
            }
        }

        val etReps = createDarkInput(
            "0",
            InputType.TYPE_CLASS_NUMBER,
            SetColumnSpec.WEIGHT_REPS,
            marginHPx
        )

        val checkTapContainer = FrameLayout(activity).apply {
            layoutParams = SetColumnSpec.cellParams(dp(38), SetColumnSpec.WEIGHT_CHECK, marginHPx)
            isClickable = true
            isFocusable = true
            contentDescription = activity.getString(R.string.cd_complete_set)
        }

        val checkBoxView = View(activity).apply {
            background = ContextCompat.getDrawable(activity, R.drawable.bg_checkbox_selector)
            layoutParams = FrameLayout.LayoutParams(dp(26), dp(26)).apply {
                gravity = Gravity.CENTER
            }
        }
        checkTapContainer.addView(checkBoxView)

        var rowPersonalRecords = PrCalculator.PersonalRecords.NONE

        val rowHandle = SetRowHandle(
            row,
            tvPrev,
            etWeight,
            etReps,
            false,
            if (restoredRow != null) SetType.fromValue(restoredRow.setType) else SetType.NORMAL,
            restoredRow?.notes ?: "",
            prevSet
        )
        block.rows.add(rowHandle)

        bindPrevAndHints(rowHandle, prevSet, host.getCurrentUnit())

        val rowUnitListener = UnitRefreshListener { oldUnit, newUnit ->
            val currentPrev = rowHandle.previousSet
            if (currentPrev != null) {
                bindPrevAndHints(rowHandle, currentPrev, newUnit)
            }
            val typed = etWeight.text.toString().trim()
            if (typed.isNotEmpty()) {
                try {
                    val value = typed.toDouble()
                    val kg = UnitConverter.toStorageKg(value, oldUnit)
                    val converted = UnitConverter.fromStorageKg(kg, newUnit)
                    etWeight.setText(String.format(Locale.US, "%.1f", converted))
                } catch (_: NumberFormatException) {
                }
            }
        }
        unitRefreshListeners.add(rowUnitListener)
        block.blockUnitListeners.add(rowUnitListener)

        val statusRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(dp(4), dp(2), dp(4), 0)
            visibility = View.GONE
        }

        val tvPrBadge = TextView(activity).apply {
            setText(R.string.pr_badge)
            setTextColor(ContextCompat.getColor(activity, R.color.accent_pro))
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            visibility = View.GONE
        }

        val applySetTypeStyle = {
            tvSetType.setText(shortSetTypeLabel(rowHandle.setType))
            val colorRes = when (rowHandle.setType) {
                SetType.WARMUP -> R.color.text_muted
                SetType.FAILURE -> R.color.negative_drop
                SetType.DROPSET -> R.color.accent_pro
                SetType.NORMAL -> R.color.accent_workout
            }
            tvSetType.setTextColor(ContextCompat.getColor(activity, colorRes))
        }
        applySetTypeStyle()

        setColContainer.setOnClickListener {
            UiHelper.vibrateClick(activity)
            WorkoutDialogsHelper.showSetTypePickerDialog(activity, rowHandle.setType) { pickedType ->
                rowHandle.setType = pickedType
                applySetTypeStyle()
                val showPr = rowPersonalRecords.hasAny() && rowHandle.setType != SetType.WARMUP
                tvPrBadge.visibility = if (showPr) View.VISIBLE else View.GONE
                statusRow.visibility = if (showPr) View.VISIBLE else View.GONE
                val tag = row.tag
                if (rowHandle.isCompleted && tag is Long && tag > 0L) {
                    viewModel.updateSetType(tag, rowHandle.setType.name)
                }
                notifyDraftChanged()
            }
        }

        // Restore saved text values (both completed sets and unmarked draft values)
        if (restoredRow != null) {
            if (restoredRow.weightText.isNotEmpty()) {
                etWeight.setText(restoredRow.weightText)
            }
            if (restoredRow.repsText.isNotEmpty()) {
                etReps.setText(restoredRow.repsText)
            }
            if (restoredRow.completed) {
                rowHandle.isCompleted = true
                etWeight.isEnabled = false
                etReps.isEnabled = false
                applyCompletedRowStyle(row)
                checkBoxView.isSelected = true
            }
        } else if (!block.restoredFromDraft && block.targetWeightKg > 0.0) {
            val displayWeight = UnitConverter.fromStorageKg(block.targetWeightKg, host.getCurrentUnit())
            if (displayWeight > 0.0) {
                val rounded = Math.round(displayWeight * 10.0) / 10.0
                val formatted = if (abs(rounded - Math.rint(rounded)) < 0.05) {
                    Math.rint(rounded).toLong().toString()
                } else {
                    String.format(Locale.US, "%.1f", rounded)
                }
                etWeight.setText(formatted)
            }
        }

        // Watch text edits to persist unmarked typed values live
        etWeight.addTextChangedListener(simpleTextWatcher { notifyDraftChanged() })
        etReps.addTextChangedListener(simpleTextWatcher { notifyDraftChanged() })

        checkTapContainer.setOnClickListener {
            if (!rowHandle.isCompleted) {
                val wStr = etWeight.text.toString().trim()
                val rStr = etReps.text.toString().trim()
                if (wStr.isEmpty() || rStr.isEmpty()) {
                    UiHelper.vibrateClick(activity)
                    UiHelper.showToast(activity, activity.getString(R.string.toast_enter_weight_reps))
                    return@setOnClickListener
                }
                val inputWeight: Double
                val reps: Int
                try {
                    inputWeight = wStr.toDouble()
                    reps = rStr.toInt()
                } catch (_: NumberFormatException) {
                    UiHelper.vibrateClick(activity)
                    UiHelper.showToast(activity, activity.getString(R.string.toast_invalid_number))
                    return@setOnClickListener
                }
                if (inputWeight <= 0 || reps <= 0) {
                    UiHelper.vibrateClick(activity)
                    UiHelper.showToast(activity, activity.getString(R.string.toast_must_be_positive))
                    return@setOnClickListener
                }

                HapticFeedbackHelper.setCompleted(activity)
                val currentSetNum = tvSetNum.text.toString().toInt()
                val weightKg = UnitConverter.toStorageKg(inputWeight, host.getCurrentUnit())
                viewModel.logSet(
                    host.getSessionId(),
                    block.exerciseName,
                    currentSetNum,
                    weightKg,
                    reps,
                    rowHandle.setType.name
                ) { result ->
                    if (rowHandle.isCompleted) {
                        row.tag = result.id
                        rowPersonalRecords = result.personalRecords
                        if (result.id > 0L && result.personalRecords.hasAny()
                            && rowHandle.setType != SetType.WARMUP
                        ) {
                            tvPrBadge.visibility = View.VISIBLE
                            statusRow.visibility = View.VISIBLE
                            host.onPersonalRecord(result.personalRecords)
                        }
                        notifyDraftChanged()
                    } else if (result.id > 0L) {
                        viewModel.deleteSet(result.id)
                    }
                }

                rowHandle.isCompleted = true
                etWeight.isEnabled = false
                etReps.isEnabled = false
                applyCompletedRowStyle(row)
                checkBoxView.isSelected = true
                checkBoxView.animate()
                    .scaleX(1.18f)
                    .scaleY(1.18f)
                    .setDuration(90L)
                    .withEndAction {
                        checkBoxView.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(140L)
                            .setInterpolator(OvershootInterpolator(1.4f))
                            .start()
                    }
                    .start()

                notifyDraftChanged()
                host.startRestForExercise(etExerciseRest.text.toString(), block.exerciseName)
            } else {
                UiHelper.vibrateClick(activity)
                val tag = row.tag
                if (tag is Long && tag > 0L) {
                    viewModel.deleteSet(tag)
                }
                row.tag = -1L
                rowHandle.isCompleted = false
                etWeight.isEnabled = true
                etReps.isEnabled = true
                row.background = ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded)
                checkBoxView.isSelected = false
                checkBoxView.animate()
                    .scaleX(0.9f)
                    .scaleY(0.9f)
                    .setDuration(80L)
                    .withEndAction {
                        checkBoxView.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(120L)
                            .start()
                    }
                    .start()
                notifyDraftChanged()
            }
        }

        row.setOnClickListener {
            val tag = row.tag
            if (rowHandle.isCompleted && tag is Long && tag > 0L) {
                val setId = tag
                val setNum = tvSetNum.text.toString().toInt()
                UiHelper.vibrateClick(activity)
                WorkoutDialogsHelper.showEditOrDeleteCompletedSetDialog(
                    activity,
                    host.getCurrentUnit(),
                    block.exerciseName,
                    setNum,
                    etWeight.text.toString(),
                    etReps.text.toString(),
                    rowHandle.notes,
                    object : WorkoutDialogsHelper.CompletedSetEditCallback {
                        override fun onSave(newWeightDisplay: Double, newReps: Int, newNotes: String) {
                            val kg = UnitConverter.toStorageKg(newWeightDisplay, host.getCurrentUnit())
                            rowHandle.notes = newNotes
                            viewModel.updateSetWithNotes(setId, kg, newReps, setNum, newNotes)
                            etWeight.setText(String.format(Locale.US, "%.1f", newWeightDisplay))
                            etReps.setText(newReps.toString())
                            notifyDraftChanged()
                            Toast.makeText(
                                activity,
                                activity.getString(R.string.toast_set_updated),
                                Toast.LENGTH_SHORT
                            ).show()
                        }

                        override fun onDelete() {
                            viewModel.deleteSet(setId)
                            row.tag = -1L
                            rowHandle.isCompleted = false
                            etWeight.isEnabled = true
                            etReps.isEnabled = true
                            row.background = ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded)
                            checkBoxView.isSelected = false
                            etWeight.setText("")
                            etReps.setText("")
                            notifyDraftChanged()
                            Toast.makeText(
                                activity,
                                activity.getString(R.string.toast_set_deleted),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }
        }

        val inputRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(setColContainer)
            addView(tvPrev)
            addView(etWeight)
            addView(etReps)
            addView(checkTapContainer)
        }
        statusRow.addView(tvPrBadge)
        row.addView(inputRow)
        row.addView(statusRow)
        setsContainer.addView(row)
    }

    private fun applyCompletedRowStyle(row: LinearLayout) {
        val completedBackground = GradientDrawable().apply {
            setColor(ContextCompat.getColor(activity, R.color.completed_set_bg))
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), ContextCompat.getColor(activity, R.color.completed_set_border))
        }
        row.background = completedBackground
    }

    private fun createDarkInput(hint: String, inputType: Int, weight: Float, marginHPx: Int): EditText {
        return EditText(activity).apply {
            this.hint = hint
            this.inputType = inputType
            isSingleLine = true
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(activity, R.color.text_white))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            textSize = 13f
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(2), dp(2), dp(2), dp(2))
            setOnClickListener { UiHelper.vibrateClick(activity) }
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) UiHelper.vibrateClick(activity)
            }
            layoutParams = SetColumnSpec.cellParams(dp(38), weight, marginHPx)
        }
    }

    fun getCurrentExerciseNames(): List<String> {
        val names = ArrayList<String>()
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            val block = child.tag as? ExerciseBlockHandle ?: continue
            val name = block.exerciseName.trim()
            if (name.isNotEmpty()) {
                names.add(name)
            }
        }
        return names
    }

    fun getCurrentExerciseRests(): List<String> {
        val rests = ArrayList<String>()
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            val block = child.tag as? ExerciseBlockHandle ?: continue
            val sec = WorkoutTimerController.parseRestToSeconds(
                block.etRest.text?.toString() ?: "",
                90
            )
            rests.add(WorkoutTimerController.formatRestSecondsMmSs(sec))
        }
        return rests
    }

    private fun shortSetTypeLabel(type: SetType): Int {
        return when (type) {
            SetType.WARMUP -> R.string.set_type_short_warmup
            SetType.FAILURE -> R.string.set_type_short_failure
            SetType.DROPSET -> R.string.set_type_short_dropset
            SetType.NORMAL -> R.string.set_type_short_normal
        }
    }

    companion object {
        /**
         * Pure JVM-testable helper: removes the set at `indexToRemove` and returns
         * the remaining sets in their exact original order (ready for 1..N renumbering).
         */
        @JvmStatic
        fun removeSetAtAndKeepOrder(
            rows: List<ActiveWorkoutDraftStore.SetRowDraft>,
            indexToRemove: Int
        ): List<ActiveWorkoutDraftStore.SetRowDraft> {
            return rows.filterIndexed { index, _ -> index != indexToRemove }
        }

        private fun simpleTextWatcher(onChange: () -> Unit): TextWatcher {
            return object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    onChange()
                }
            }
        }
    }
}
