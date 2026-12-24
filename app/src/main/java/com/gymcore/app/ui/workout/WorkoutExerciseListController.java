package com.gymcore.app.ui.workout;

import android.app.AlertDialog;
import android.content.ClipData;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.DigitsKeyListener;
import android.util.TypedValue;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.WorkoutViewModel;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.ui.ExerciseGuideBottomSheet;
import com.gymcore.app.ui.WorkoutDialogsHelper;
import com.gymcore.app.ui.WorkoutTimerController;
import com.gymcore.app.util.PrCalculator;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Builds and manages the dynamic exercise blocks of an active workout session:
 * - Exact column alignment between headers and set rows via shared {@link SetColumnSpec}
 *   (tested with large font scales via uniform auto-sizing headers).
 * - Per-exercise rest inputs formatted and editable as {@code mm:ss} (e.g. {@code 1:30})
 *   plus a quick {@code min : seg} picker.
 * - Live routine editing (rename, reorder, add, remove) by stable {@code blockId} without
 *   destroying views, completed Room sets, or unmarked typed values.
 * - Full draft export &amp; restore for {@link ActiveWorkoutDraftStore}.
 */
public final class WorkoutExerciseListController {

    /**
     * Single source of truth for the 5 set-table columns so header labels
     * ({@code Serie / Ant. / kg / Reps / ✓}) and set row fields share identical
     * weights, horizontal row padding and per-cell horizontal margins.
     */
    public static final class SetColumnSpec {
        public static final float WEIGHT_SET = 0.80f;
        public static final float WEIGHT_PREV = 0.96f;
        public static final float WEIGHT_LOAD = 0.99f;
        public static final float WEIGHT_REPS = 0.90f;
        public static final float WEIGHT_CHECK = 0.65f;

        public static final int ROW_PADDING_H_DP = 4;
        public static final int CELL_MARGIN_H_DP = 2;

        private SetColumnSpec() {
        }

        @NonNull
        public static LinearLayout.LayoutParams cellParams(int heightPx, float weight, int marginHPx) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, heightPx, weight);
            params.setMargins(marginHPx, 0, marginHPx, 0);
            return params;
        }
    }

    /** Callbacks into the hosting activity (session state, timers, draft persistence and PR celebration). */
    public interface Host {
        long getSessionId();

        @NonNull
        String getCurrentUnit();

        void onStructureModified();

        void onDraftChanged();

        void onPersonalRecord(@NonNull PrCalculator.PersonalRecords records);

        void startRestForExercise(@NonNull String restText, @NonNull String exerciseName);
    }

    private interface UnitRefreshListener {
        void onUnitChanged(String oldUnit, String newUnit);
    }

    private static final class SetRowHandle {
        final LinearLayout row;
        final TextView tvPrev;
        final EditText etWeight;
        final EditText etReps;
        final boolean[] isCompleted;
        final SetType[] setType;
        final String[] notes;
        @Nullable
        SetLog previousSet;

        SetRowHandle(@NonNull LinearLayout row,
                     @NonNull TextView tvPrev,
                     @NonNull EditText etWeight,
                     @NonNull EditText etReps,
                     @NonNull boolean[] isCompleted,
                     @NonNull SetType[] setType,
                     @NonNull String[] notes,
                     @Nullable SetLog previousSet) {
            this.row = row;
            this.tvPrev = tvPrev;
            this.etWeight = etWeight;
            this.etReps = etReps;
            this.isCompleted = isCompleted;
            this.setType = setType;
            this.notes = notes;
            this.previousSet = previousSet;
        }

        long getSetLogId() {
            Object tag = row.getTag();
            return tag instanceof Long ? (Long) tag : -1L;
        }

        @NonNull
        ActiveWorkoutDraftStore.SetRowDraft toDraft() {
            return new ActiveWorkoutDraftStore.SetRowDraft(
                    getSetLogId(),
                    isCompleted[0],
                    etWeight.getText() == null ? "" : etWeight.getText().toString(),
                    etReps.getText() == null ? "" : etReps.getText().toString(),
                    setType[0].name(),
                    notes[0]
            );
        }
    }

    private static final class ExerciseBlockHandle {
        final String blockId;
        final String[] exerciseName;
        final String targetReps;
        final double targetWeightKg;
        final LinearLayout card;
        final TextView tvTitle;
        final EditText etRest;
        final LinearLayout setsContainer;
        final List<SetRowHandle> rows = new ArrayList<>();
        final List<UnitRefreshListener> blockUnitListeners = new ArrayList<>();
        final boolean restoredFromDraft;

        ExerciseBlockHandle(@NonNull String blockId,
                            @NonNull String[] exerciseName,
                            @NonNull String targetReps,
                            double targetWeightKg,
                            @NonNull LinearLayout card,
                            @NonNull TextView tvTitle,
                            @NonNull EditText etRest,
                            @NonNull LinearLayout setsContainer,
                            boolean restoredFromDraft) {
            this.blockId = blockId;
            this.exerciseName = exerciseName;
            this.targetReps = targetReps;
            this.targetWeightKg = targetWeightKg;
            this.card = card;
            this.tvTitle = tvTitle;
            this.etRest = etRest;
            this.setsContainer = setsContainer;
            this.restoredFromDraft = restoredFromDraft;
        }

        int countCompletedSets() {
            int count = 0;
            for (SetRowHandle row : rows) {
                if (row.isCompleted[0]) {
                    count++;
                }
            }
            return count;
        }
    }

    private final AppCompatActivity activity;
    private final WorkoutViewModel viewModel;
    private final LinearLayout container;
    private final Host host;
    private final Map<String, List<SetLog>> previousSetsByExercise = new HashMap<>();
    private final List<UnitRefreshListener> unitRefreshListeners = new ArrayList<>();
    private final Map<String, ExerciseBlockHandle> blocksById = new HashMap<>();

    private boolean suppressDraftCallbacks = false;
    private View draggedExerciseView;
    private View draggedSetView;
    private LinearLayout draggedSetParent;

    public WorkoutExerciseListController(@NonNull AppCompatActivity activity,
                                         @NonNull WorkoutViewModel viewModel,
                                         @NonNull LinearLayout container,
                                         @NonNull Host host) {
        this.activity = activity;
        this.viewModel = viewModel;
        this.container = container;
        this.host = host;
    }

    private void notifyDraftChanged() {
        if (!suppressDraftCallbacks) {
            host.onDraftChanged();
        }
    }

    /** Converts every visible weight/header after the global KG/LB unit toggle. */
    public void onUnitChanged(@NonNull String oldUnit, @NonNull String newUnit) {
        suppressDraftCallbacks = true;
        try {
            for (UnitRefreshListener listener : new ArrayList<>(unitRefreshListeners)) {
                listener.onUnitChanged(oldUnit, newUnit);
            }
        } finally {
            suppressDraftCallbacks = false;
        }
        notifyDraftChanged();
    }

    /**
     * Rebuilds exercise blocks from Room sets when no rich local draft exists
     * (e.g. legacy session recovery).
     */
    public void restoreExerciseBlocks(@NonNull List<SetLogEntity> sets,
                                      @Nullable List<String> fallbackExercises,
                                      @Nullable List<String> fallbackRests) {
        LinkedHashMap<String, List<SetLogEntity>> setsByExerciseKey = new LinkedHashMap<>();
        LinkedHashMap<String, String> displayNameByKey = new LinkedHashMap<>();
        Map<String, String> restByKey = new HashMap<>();

        if (fallbackExercises != null) {
            for (int i = 0; i < fallbackExercises.size(); i++) {
                String ex = fallbackExercises.get(i);
                if (ex == null || ex.trim().isEmpty()) continue;
                String key = ex.trim().toLowerCase(Locale.US);
                displayNameByKey.put(key, ex.trim());
                setsByExerciseKey.put(key, new ArrayList<>());
                if (fallbackRests != null && i < fallbackRests.size() && fallbackRests.get(i) != null) {
                    restByKey.put(key, fallbackRests.get(i));
                }
            }
        }

        for (SetLogEntity entity : sets) {
            if (entity.isDeleted || entity.exerciseName == null || entity.exerciseName.trim().isEmpty()) {
                continue;
            }
            String clean = entity.exerciseName.trim();
            String key = clean.toLowerCase(Locale.US);
            if (!displayNameByKey.containsKey(key)) {
                displayNameByKey.put(key, clean);
            }
            setsByExerciseKey.computeIfAbsent(key, k -> new ArrayList<>()).add(entity);
        }

        suppressDraftCallbacks = true;
        try {
            clearAllBlocks();
            for (Map.Entry<String, String> entry : displayNameByKey.entrySet()) {
                String key = entry.getKey();
                String rest = restByKey.containsKey(key) ? restByKey.get(key) : "1:30";
                List<SetLogEntity> restoredSets = setsByExerciseKey.get(key);
                List<ActiveWorkoutDraftStore.SetRowDraft> rowDrafts = new ArrayList<>();
                if (restoredSets != null) {
                    for (SetLogEntity s : restoredSets) {
                        rowDrafts.add(setLogEntityToDraft(s));
                    }
                }
                addExerciseBlockInternal(
                        UUID.randomUUID().toString(),
                        entry.getValue(),
                        WorkoutTimerController.parseRestToSeconds(rest, 90),
                        rowDrafts,
                        !rowDrafts.isEmpty(),
                        -1
                );
            }
        } finally {
            suppressDraftCallbacks = false;
        }
    }

    /**
     * Restores exact ordered exercises, rest durations, completed Room sets AND unmarked typed
     * values from {@link ActiveWorkoutDraftStore}, reconciling with Room {@code roomSets} so no
     * persisted set is ever lost or stale.
     */
    public void restoreFromDraft(@NonNull List<ActiveWorkoutDraftStore.ExerciseDraft> drafts,
                                 @NonNull List<SetLogEntity> roomSets,
                                 @NonNull String draftUnit) {
        Map<Long, SetLogEntity> roomById = new HashMap<>();
        for (SetLogEntity s : roomSets) {
            if (s != null && !s.isDeleted && s.id > 0L) {
                roomById.put(s.id, s);
            }
        }
        Set<Long> matchedRoomIds = new HashSet<>();
        String activeUnit = host.getCurrentUnit();
        boolean needsUnitConversion = !draftUnit.equalsIgnoreCase(activeUnit);

        suppressDraftCallbacks = true;
        try {
            clearAllBlocks();
            for (ActiveWorkoutDraftStore.ExerciseDraft exDraft : drafts) {
                List<ActiveWorkoutDraftStore.SetRowDraft> reconciledRows = new ArrayList<>();
                for (ActiveWorkoutDraftStore.SetRowDraft rowDraft : exDraft.rows) {
                    if (rowDraft.completed && rowDraft.setLogId > 0L) {
                        SetLogEntity roomEntity = roomById.get(rowDraft.setLogId);
                        if (roomEntity != null) {
                            matchedRoomIds.add(roomEntity.id);
                            reconciledRows.add(setLogEntityToDraft(roomEntity));
                            continue;
                        }
                    }
                    String weightText = rowDraft.weightText;
                    if (needsUnitConversion && !weightText.trim().isEmpty()) {
                        try {
                            double val = Double.parseDouble(weightText.trim());
                            double kg = UnitConverter.toStorageKg(val, draftUnit);
                            double converted = UnitConverter.fromStorageKg(kg, activeUnit);
                            weightText = String.format(Locale.US, "%.1f", converted);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    reconciledRows.add(new ActiveWorkoutDraftStore.SetRowDraft(
                            rowDraft.completed ? rowDraft.setLogId : -1L,
                            rowDraft.completed,
                            weightText,
                            rowDraft.repsText,
                            rowDraft.setType,
                            rowDraft.notes
                    ));
                }
                addExerciseBlockInternal(
                        exDraft.blockId,
                        exDraft.name,
                        exDraft.restSeconds,
                        reconciledRows,
                        true,
                        -1
                );
            }

            // Append any Room completed sets that weren't in the draft yet (crash right after DB write)
            LinkedHashMap<String, List<SetLogEntity>> orphanByEx = new LinkedHashMap<>();
            for (SetLogEntity s : roomSets) {
                if (s == null || s.isDeleted || s.id <= 0L || matchedRoomIds.contains(s.id)) {
                    continue;
                }
                if (s.exerciseName == null || s.exerciseName.trim().isEmpty()) {
                    continue;
                }
                orphanByEx.computeIfAbsent(s.exerciseName.trim(), k -> new ArrayList<>()).add(s);
            }
            for (Map.Entry<String, List<SetLogEntity>> entry : orphanByEx.entrySet()) {
                ExerciseBlockHandle target = findBlockByNameIgnoreCase(entry.getKey());
                if (target != null) {
                    for (SetLogEntity orphan : entry.getValue()) {
                        addSetInputRow(target, setLogEntityToDraft(orphan));
                    }
                } else {
                    List<ActiveWorkoutDraftStore.SetRowDraft> orphanDrafts = new ArrayList<>();
                    for (SetLogEntity orphan : entry.getValue()) {
                        orphanDrafts.add(setLogEntityToDraft(orphan));
                    }
                    addExerciseBlockInternal(
                            UUID.randomUUID().toString(),
                            entry.getKey(),
                            90,
                            orphanDrafts,
                            true,
                            -1
                    );
                }
            }
        } finally {
            suppressDraftCallbacks = false;
        }
    }

    /**
     * Applies edits from {@link LiveRoutineEditorDialog} in-place:
     * - Surviving exercises keep their exact live {@link LinearLayout} cards and set rows,
     *   preserving 100% of completed sets AND unmarked typed inputs.
     * - Renamed exercises update their title and propagate rename in Room.
     * - Removed exercises delete any completed Room sets cleanly and detach their cards.
     * - Newly added exercises are inserted at their exact target indices.
     *
     * @return {@code true} if the routine exercise list/order/names changed structurally.
     */
    public boolean applyLiveEdits(@NonNull List<ActiveWorkoutDraftStore.LiveEditItem> items) {
        List<ActiveWorkoutDraftStore.ExerciseDraft> before = exportExerciseDrafts();
        Map<String, ExerciseBlockHandle> existing = new HashMap<>(blocksById);
        Set<String> keptIds = new HashSet<>();

        List<ExerciseBlockHandle> finalOrder = new ArrayList<>();
        boolean structureChanged = false;

        suppressDraftCallbacks = true;
        try {
            // 1. Identify surviving vs new items, rename surviving in-place
            for (ActiveWorkoutDraftStore.LiveEditItem item : items) {
                String cleanName = item.name.trim();
                if (cleanName.isEmpty()) {
                    continue;
                }
                ExerciseBlockHandle block = item.blockId != null ? existing.get(item.blockId) : null;
                if (block != null) {
                    keptIds.add(block.blockId);
                    if (!block.exerciseName[0].equals(cleanName)) {
                        String oldName = block.exerciseName[0];
                        block.exerciseName[0] = cleanName;
                        block.tvTitle.setText(cleanName);
                        block.tvTitle.setContentDescription(
                                activity.getString(R.string.cd_edit_exercise_name, cleanName));
                        List<SetLog> prev = previousSetsByExercise.remove(oldName);
                        if (prev != null) {
                            previousSetsByExercise.put(cleanName, prev);
                        }
                        if (host.getSessionId() > 0L) {
                            viewModel.renameSessionExercise(host.getSessionId(), oldName, cleanName);
                        }
                        structureChanged = true;
                    }
                    finalOrder.add(block);
                } else {
                    // Create new exercise card detached first, then place at exact target order
                    ExerciseBlockHandle created = buildExerciseBlockHandle(
                            UUID.randomUUID().toString(),
                            cleanName,
                            item.restSeconds > 0 ? item.restSeconds : 90,
                            Collections.emptyList(),
                            false
                    );
                    finalOrder.add(created);
                    structureChanged = true;
                }
            }

            // 2. Delete removed exercises and their completed Room sets
            for (ExerciseBlockHandle oldBlock : existing.values()) {
                if (!keptIds.contains(oldBlock.blockId)) {
                    structureChanged = true;
                    deleteBlockCompletedSetsInRoom(oldBlock);
                    unregisterBlock(oldBlock);
                }
            }

            // 3. Detect pure reorder if size matches
            if (!structureChanged) {
                if (finalOrder.size() != before.size()) {
                    structureChanged = true;
                } else {
                    for (int i = 0; i < finalOrder.size(); i++) {
                        if (!finalOrder.get(i).blockId.equals(before.get(i).blockId)) {
                            structureChanged = true;
                            break;
                        }
                    }
                }
            }

            // 4. Re-arrange live card views in container without recreating them
            android.animation.LayoutTransition savedTransition = container.getLayoutTransition();
            container.setLayoutTransition(null);
            container.removeAllViews();
            for (ExerciseBlockHandle block : finalOrder) {
                if (block.card.getParent() instanceof ViewGroup) {
                    ((ViewGroup) block.card.getParent()).removeView(block.card);
                }
                container.addView(block.card);
            }
            container.setLayoutTransition(savedTransition);
        } finally {
            suppressDraftCallbacks = false;
        }

        if (structureChanged) {
            host.onStructureModified();
        }
        notifyDraftChanged();
        return structureChanged;
    }

    @NonNull
    public List<ActiveWorkoutDraftStore.ExerciseDraft> exportExerciseDrafts() {
        List<ActiveWorkoutDraftStore.ExerciseDraft> result = new ArrayList<>();
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            Object tag = child.getTag();
            if (!(tag instanceof ExerciseBlockHandle)) {
                continue;
            }
            ExerciseBlockHandle block = (ExerciseBlockHandle) tag;
            String name = block.exerciseName[0] == null ? "" : block.exerciseName[0].trim();
            if (name.isEmpty()) {
                continue;
            }
            int restSec = WorkoutTimerController.parseRestToSeconds(
                    block.etRest.getText() == null ? "" : block.etRest.getText().toString(), 90);
            List<ActiveWorkoutDraftStore.SetRowDraft> rowDrafts = new ArrayList<>();
            for (int r = 0; r < block.setsContainer.getChildCount(); r++) {
                View rowView = block.setsContainer.getChildAt(r);
                SetRowHandle handle = findRowHandle(block, rowView);
                if (handle != null) {
                    rowDrafts.add(handle.toDraft());
                }
            }
            result.add(new ActiveWorkoutDraftStore.ExerciseDraft(
                    block.blockId, name, restSec, rowDrafts));
        }
        return result;
    }

    private void clearAllBlocks() {
        container.removeAllViews();
        blocksById.clear();
        unitRefreshListeners.clear();
        previousSetsByExercise.clear();
    }

    @Nullable
    private ExerciseBlockHandle findBlockByNameIgnoreCase(@NonNull String name) {
        for (ExerciseBlockHandle block : blocksById.values()) {
            if (block.exerciseName[0].equalsIgnoreCase(name)) {
                return block;
            }
        }
        return null;
    }

    @Nullable
    private SetRowHandle findRowHandle(@NonNull ExerciseBlockHandle block, @NonNull View rowView) {
        for (SetRowHandle handle : block.rows) {
            if (handle.row == rowView) {
                return handle;
            }
        }
        return null;
    }

    private void deleteBlockCompletedSetsInRoom(@NonNull ExerciseBlockHandle block) {
        for (SetRowHandle row : block.rows) {
            long setId = row.getSetLogId();
            if (row.isCompleted[0] && setId > 0L) {
                viewModel.deleteSet(setId);
            }
        }
    }

    private void unregisterBlock(@NonNull ExerciseBlockHandle block) {
        blocksById.remove(block.blockId);
        unitRefreshListeners.removeAll(block.blockUnitListeners);
        block.blockUnitListeners.clear();
    }

    @NonNull
    private ActiveWorkoutDraftStore.SetRowDraft setLogEntityToDraft(@NonNull SetLogEntity entity) {
        String weightStr = String.format(Locale.US, "%.1f",
                UnitConverter.fromStorageKg(entity.weightKg, host.getCurrentUnit()));
        return new ActiveWorkoutDraftStore.SetRowDraft(
                entity.id,
                entity.isCompleted,
                weightStr,
                String.valueOf(entity.reps),
                entity.setType,
                entity.notes
        );
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private void showEditExerciseNameDialog(@NonNull ExerciseBlockHandle block) {
        String oldName = block.exerciseName[0];
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setText(oldName);
        input.setSelection(input.length());
        input.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout containerBox = new LinearLayout(activity);
        containerBox.setOrientation(LinearLayout.VERTICAL);
        containerBox.setPadding(dp(24), dp(8), dp(24), dp(4));
        containerBox.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        MaterialButton btnMuscle = new MaterialButton(activity);
        btnMuscle.setAllCaps(false);
        btnMuscle.setText(R.string.custom_muscle_picker_button);
        btnMuscle.setTextSize(12.5f);
        btnMuscle.setInsetTop(0);
        btnMuscle.setInsetBottom(0);
        btnMuscle.setCornerRadius(dp(10));
        btnMuscle.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnMuscle.setTextColor(ContextCompat.getColor(activity, R.color.accent_analytics));
        btnMuscle.setStrokeColorResource(R.color.accent_analytics);
        btnMuscle.setStrokeWidth(dp(1));
        LinearLayout.LayoutParams muscleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        muscleLp.setMargins(0, dp(10), 0, 0);
        btnMuscle.setLayoutParams(muscleLp);
        btnMuscle.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            String candidate = input.getText().toString().trim();
            if (candidate.isEmpty()) candidate = oldName;
            final String targetName = candidate;
            CustomExerciseMusclePickerDialog.show(activity, targetName, (primary, sec) ->
                    UiHelper.showToast(activity, activity.getString(
                            R.string.custom_muscle_picker_saved_toast,
                            targetName, activity.getString(primary.labelRes))));
        });
        containerBox.addView(btnMuscle);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.dialog_edit_exercise_title)
                .setView(containerBox)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String updatedName = input.getText().toString().trim();
                    if (updatedName.isEmpty()) {
                        input.setError(activity.getString(R.string.error_enter_name));
                        return;
                    }
                    dialog.dismiss();
                    if (updatedName.equals(oldName)) {
                        return;
                    }
                    block.exerciseName[0] = updatedName;
                    block.tvTitle.setText(updatedName);
                    block.tvTitle.setContentDescription(
                            activity.getString(R.string.cd_edit_exercise_name, updatedName));
                    List<SetLog> previous = previousSetsByExercise.remove(oldName);
                    if (previous != null) {
                        previousSetsByExercise.put(updatedName, previous);
                    }
                    host.onStructureModified();
                    if (host.getSessionId() > 0) {
                        viewModel.renameSessionExercise(host.getSessionId(), oldName, updatedName);
                    }
                    notifyDraftChanged();
                }));
        dialog.show();
    }

    // ================= ARRASTRAR Y SOLTAR (LONG PRESS) =================

    private void enableExerciseDrag(View handleView, final LinearLayout exerciseCard) {
        handleView.setOnLongClickListener(v -> {
            HapticFeedbackHelper.dragStarted(activity);
            draggedExerciseView = exerciseCard;
            ClipData data = ClipData.newPlainText("exercise", "move");
            View.DragShadowBuilder shadowBuilder = new View.DragShadowBuilder(exerciseCard);
            exerciseCard.setAlpha(0.6f);
            exerciseCard.startDragAndDrop(data, shadowBuilder, exerciseCard, 0);
            return true;
        });

        exerciseCard.setOnDragListener((targetView, event) -> {
            if (draggedExerciseView == null || draggedExerciseView == targetView) {
                return event.getAction() == DragEvent.ACTION_DRAG_STARTED;
            }
            int action = event.getAction();
            if (action == DragEvent.ACTION_DRAG_STARTED) {
                return true;
            } else if (action == DragEvent.ACTION_DRAG_ENTERED) {
                int fromIdx = container.indexOfChild(draggedExerciseView);
                int toIdx = container.indexOfChild(targetView);
                if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                    container.removeViewAt(fromIdx);
                    container.addView(draggedExerciseView, toIdx);
                    host.onStructureModified();
                    notifyDraftChanged();
                }
                return true;
            } else if (action == DragEvent.ACTION_DROP || action == DragEvent.ACTION_DRAG_ENDED) {
                draggedExerciseView.setAlpha(1.0f);
                if (action == DragEvent.ACTION_DRAG_ENDED) {
                    draggedExerciseView = null;
                }
                return true;
            }
            return false;
        });
    }

    private void enableSetDrag(View handleView, final LinearLayout setRow,
                               final ExerciseBlockHandle block) {
        final LinearLayout setsContainer = block.setsContainer;
        handleView.setOnLongClickListener(v -> {
            HapticFeedbackHelper.dragStarted(activity);
            draggedSetView = setRow;
            draggedSetParent = setsContainer;
            ClipData data = ClipData.newPlainText("set", "move");
            View.DragShadowBuilder shadowBuilder = new View.DragShadowBuilder(setRow);
            setRow.setAlpha(0.55f);
            setRow.startDragAndDrop(data, shadowBuilder, setRow, 0);
            return true;
        });

        setRow.setOnDragListener((targetView, event) -> {
            if (draggedSetView == null || draggedSetParent != setsContainer || draggedSetView == targetView) {
                return event.getAction() == DragEvent.ACTION_DRAG_STARTED;
            }
            int action = event.getAction();
            if (action == DragEvent.ACTION_DRAG_STARTED) {
                return true;
            } else if (action == DragEvent.ACTION_DRAG_ENTERED) {
                int fromIdx = setsContainer.indexOfChild(draggedSetView);
                int toIdx = setsContainer.indexOfChild(targetView);
                if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                    setsContainer.removeViewAt(fromIdx);
                    setsContainer.addView(draggedSetView, toIdx);
                    if (fromIdx < block.rows.size() && toIdx < block.rows.size()) {
                        SetRowHandle moved = block.rows.remove(fromIdx);
                        block.rows.add(toIdx, moved);
                    }
                    renumberSets(setsContainer);
                    notifyDraftChanged();
                }
                return true;
            } else if (action == DragEvent.ACTION_DROP || action == DragEvent.ACTION_DRAG_ENDED) {
                draggedSetView.setAlpha(1.0f);
                renumberSets(setsContainer);
                if (action == DragEvent.ACTION_DRAG_ENDED) {
                    draggedSetView = null;
                    draggedSetParent = null;
                }
                return true;
            }
            return false;
        });
    }

    /**
     * Pure JVM-testable helper: removes the set at {@code indexToRemove} and returns
     * the remaining sets in their exact original order (ready for 1..N renumbering).
     */
    @NonNull
    public static List<ActiveWorkoutDraftStore.SetRowDraft> removeSetAtAndKeepOrder(
            @NonNull List<ActiveWorkoutDraftStore.SetRowDraft> rows, int indexToRemove) {
        List<ActiveWorkoutDraftStore.SetRowDraft> result = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            if (i != indexToRemove) {
                result.add(rows.get(i));
            }
        }
        return result;
    }

    private void renumberSets(LinearLayout setsContainer) {
        for (int i = 0; i < setsContainer.getChildCount(); i++) {
            View child = setsContainer.getChildAt(i);
            TextView tvNum = child.findViewWithTag("set_number_tv");
            if (tvNum != null) {
                tvNum.setText(String.valueOf(i + 1));
            }
        }
    }

    // ================= EJERCICIOS Y SERIES =================

    public void loadExerciseBlock(String exerciseName, String initialRest,
                                  @NonNull List<SetLogEntity> restoredSets) {
        loadExerciseBlock(
                exerciseName,
                initialRest,
                RoutineExerciseConfig.DEFAULT_TARGET_SETS,
                RoutineExerciseConfig.DEFAULT_TARGET_REPS,
                restoredSets
        );
    }

    public void loadConfiguredExerciseBlock(@NonNull RoutineExerciseConfig config) {
        loadExerciseBlock(
                config.name,
                config.getFormattedRestMmSs(),
                config.targetSets,
                config.targetReps,
                config.targetWeightKg,
                Collections.emptyList()
        );
    }

    public void loadExerciseBlock(String exerciseName, String initialRest,
                                  int targetSets, @Nullable String targetReps,
                                  @NonNull List<SetLogEntity> restoredSets) {
        loadExerciseBlock(exerciseName, initialRest, targetSets, targetReps, 0.0, restoredSets);
    }

    public void loadExerciseBlock(String exerciseName, String initialRest,
                                  int targetSets, @Nullable String targetReps,
                                  double targetWeightKg,
                                  @NonNull List<SetLogEntity> restoredSets) {
        List<ActiveWorkoutDraftStore.SetRowDraft> rowDrafts = new ArrayList<>();
        for (SetLogEntity s : restoredSets) {
            rowDrafts.add(setLogEntityToDraft(s));
        }
        int restSec = WorkoutTimerController.parseRestToSeconds(initialRest, 90);
        addExerciseBlockInternal(
                UUID.randomUUID().toString(),
                exerciseName,
                restSec,
                RoutineExerciseConfig.clampSets(targetSets),
                RoutineExerciseConfig.sanitizeReps(targetReps),
                targetWeightKg,
                rowDrafts,
                !rowDrafts.isEmpty(),
                -1
        );
        notifyDraftChanged();
    }

    private void addExerciseBlockInternal(@NonNull String blockId,
                                          @NonNull String exerciseName,
                                          int initialRestSeconds,
                                          @NonNull List<ActiveWorkoutDraftStore.SetRowDraft> initialRowsData,
                                          boolean restoredFromDraft,
                                          int insertIndex) {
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
        );
    }

    private void addExerciseBlockInternal(@NonNull String blockId,
                                          @NonNull String exerciseName,
                                          int initialRestSeconds,
                                          int targetSets,
                                          @NonNull String targetReps,
                                          double targetWeightKg,
                                          @NonNull List<ActiveWorkoutDraftStore.SetRowDraft> initialRowsData,
                                          boolean restoredFromDraft,
                                          int insertIndex) {
        ExerciseBlockHandle block = buildExerciseBlockHandle(
                blockId, exerciseName, initialRestSeconds, targetSets, targetReps, targetWeightKg,
                initialRowsData, restoredFromDraft);
        if (insertIndex >= 0 && insertIndex <= container.getChildCount()) {
            container.addView(block.card, insertIndex);
        } else {
            container.addView(block.card);
        }
    }

    @NonNull
    private ExerciseBlockHandle buildExerciseBlockHandle(
            @NonNull String blockId,
            @NonNull String exerciseName,
            int initialRestSeconds,
            @NonNull List<ActiveWorkoutDraftStore.SetRowDraft> initialRowsData,
            boolean restoredFromDraft
    ) {
        return buildExerciseBlockHandle(
                blockId,
                exerciseName,
                initialRestSeconds,
                RoutineExerciseConfig.DEFAULT_TARGET_SETS,
                RoutineExerciseConfig.DEFAULT_TARGET_REPS,
                0.0,
                initialRowsData,
                restoredFromDraft
        );
    }

    @NonNull
    private ExerciseBlockHandle buildExerciseBlockHandle(
            @NonNull String blockId,
            @NonNull String exerciseName,
            int initialRestSeconds,
            int targetSets,
            @NonNull String targetReps,
            double targetWeightKg,
            @NonNull List<ActiveWorkoutDraftStore.SetRowDraft> initialRowsData,
            boolean restoredFromDraft
    ) {
        final String[] activeExerciseName = {exerciseName};
        final LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded));
        card.setPadding(dp(10), dp(12), dp(10), dp(12));

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        cardParams.setMargins(0, 0, 0, dp(12));
        card.setLayoutParams(cardParams);

        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(0, 0, 0, dp(6));

        TextView tvDragHandle = new TextView(activity);
        tvDragHandle.setText("☰");
        tvDragHandle.setTextSize(15f);
        tvDragHandle.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        tvDragHandle.setPadding(dp(4), 0, dp(6), 0);

        TextView tvExName = new TextView(activity);
        tvExName.setText(activeExerciseName[0]);
        tvExName.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        tvExName.setTextSize(16f);
        tvExName.setTypeface(tvExName.getTypeface(), Typeface.BOLD);
        tvExName.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvExName.setContentDescription(activity.getString(R.string.cd_edit_exercise_name, exerciseName));
        UiHelper.attachPressAnimation(tvExName);

        ImageButton btnExerciseGuide = new ImageButton(activity);
        btnExerciseGuide.setImageResource(R.drawable.ic_info);
        btnExerciseGuide.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        btnExerciseGuide.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        btnExerciseGuide.setPadding(dp(6), dp(6), dp(6), dp(6));
        btnExerciseGuide.setContentDescription(activity.getString(R.string.cd_exercise_guide));
        LinearLayout.LayoutParams guideParams = new LinearLayout.LayoutParams(dp(32), dp(32));
        guideParams.setMargins(dp(4), 0, dp(6), 0);
        btnExerciseGuide.setLayoutParams(guideParams);
        UiHelper.attachPressAnimation(btnExerciseGuide);
        btnExerciseGuide.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            ExerciseGuideBottomSheet.newInstance(activeExerciseName[0])
                    .show(activity.getSupportFragmentManager(), "exercise_guide");
        });

        MaterialButton btnDeleteExercise = new MaterialButton(activity);
        btnDeleteExercise.setAllCaps(false);
        btnDeleteExercise.setText(R.string.btn_remove_short);
        btnDeleteExercise.setTextSize(12f);
        btnDeleteExercise.setPadding(dp(8), 0, dp(8), 0);
        btnDeleteExercise.setCornerRadius(dp(12));
        btnDeleteExercise.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnDeleteExercise.setTextColor(ContextCompat.getColor(activity, R.color.negative_drop));
        btnDeleteExercise.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnDeleteExercise.setStrokeWidth(dp(1));
        btnDeleteExercise.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));

        enableExerciseDrag(tvDragHandle, card);

        titleRow.addView(tvDragHandle);
        titleRow.addView(tvExName);
        titleRow.addView(btnExerciseGuide);
        titleRow.addView(btnDeleteExercise);
        card.addView(titleRow);

        // Rest row: label (without "(seg)"/"(sec)") + mm:ss EditText + quick min:sec picker button
        LinearLayout restRow = new LinearLayout(activity);
        restRow.setOrientation(LinearLayout.HORIZONTAL);
        restRow.setGravity(Gravity.CENTER_VERTICAL);
        restRow.setPadding(0, 0, 0, dp(8));

        TextView tvRestLabel = new TextView(activity);
        tvRestLabel.setText(R.string.label_exercise_rest_seconds);
        tvRestLabel.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        tvRestLabel.setTextSize(12f);
        tvRestLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String formattedRest = WorkoutTimerController.formatRestSecondsMmSs(initialRestSeconds);
        final EditText etExerciseRest = new EditText(activity);
        etExerciseRest.setTag("exercise_rest_et");
        etExerciseRest.setText(formattedRest);
        etExerciseRest.setHint("1:30");
        etExerciseRest.setSingleLine(true);
        etExerciseRest.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        etExerciseRest.setKeyListener(DigitsKeyListener.getInstance("0123456789:"));
        etExerciseRest.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        etExerciseRest.setGravity(Gravity.CENTER);
        etExerciseRest.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        etExerciseRest.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        etExerciseRest.setTextSize(13f);
        etExerciseRest.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        etExerciseRest.setLayoutParams(new LinearLayout.LayoutParams(dp(72), dp(38)));
        etExerciseRest.setOnClickListener(v -> UiHelper.vibrateClick(activity));
        etExerciseRest.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                UiHelper.vibrateClick(activity);
            } else {
                int parsedSec = WorkoutTimerController.parseRestToSeconds(
                        etExerciseRest.getText().toString(), 90);
                String normalized = WorkoutTimerController.formatRestSecondsMmSs(parsedSec);
                if (!normalized.equals(etExerciseRest.getText().toString())) {
                    etExerciseRest.setText(normalized);
                }
                notifyDraftChanged();
            }
        });
        etExerciseRest.addTextChangedListener(simpleTextWatcher(this::notifyDraftChanged));

        MaterialButton btnRestPicker = new MaterialButton(activity);
        btnRestPicker.setAllCaps(false);
        btnRestPicker.setText("⏱");
        btnRestPicker.setTextSize(15f);
        btnRestPicker.setInsetTop(0);
        btnRestPicker.setInsetBottom(0);
        btnRestPicker.setMinWidth(0);
        btnRestPicker.setMinHeight(0);
        btnRestPicker.setPadding(0, 0, 0, 0);
        btnRestPicker.setCornerRadius(dp(10));
        btnRestPicker.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnRestPicker.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        btnRestPicker.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnRestPicker.setStrokeWidth(dp(1));
        btnRestPicker.setContentDescription(activity.getString(R.string.workout_rest_picker_cd));
        LinearLayout.LayoutParams pickParams = new LinearLayout.LayoutParams(dp(38), dp(38));
        pickParams.setMargins(dp(6), 0, 0, 0);
        btnRestPicker.setLayoutParams(pickParams);
        UiHelper.attachPressAnimation(btnRestPicker);
        btnRestPicker.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            int curSec = WorkoutTimerController.parseRestToSeconds(
                    etExerciseRest.getText().toString(), 90);
            WorkoutDialogsHelper.showRestDurationPickerDialog(activity, curSec, pickedSec -> {
                etExerciseRest.setText(WorkoutTimerController.formatRestSecondsMmSs(pickedSec));
                notifyDraftChanged();
            });
        });

        restRow.addView(tvRestLabel);
        restRow.addView(etExerciseRest);
        restRow.addView(btnRestPicker);
        card.addView(restRow);

        // Table header row sharing exact SetColumnSpec horizontal padding & cell margins with set rows
        int rowPadH = dp(SetColumnSpec.ROW_PADDING_H_DP);
        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(rowPadH, 0, rowPadH, dp(4));

        final TextView tvUnitHeader = makeHeaderText(
                host.getCurrentUnit().toLowerCase(Locale.US), SetColumnSpec.WEIGHT_LOAD);
        tvUnitHeader.setTextColor(ContextCompat.getColor(activity, R.color.accent_workout));
        tvUnitHeader.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        tvUnitHeader.setPadding(dp(4), dp(2), dp(4), dp(2));
        tvUnitHeader.setClickable(true);
        tvUnitHeader.setFocusable(true);
        tvUnitHeader.setContentDescription(activity.getString(R.string.cd_toggle_weight_unit));
        tvUnitHeader.setOnClickListener(v -> {
            if (activity instanceof com.gymcore.app.WorkoutActivity) {
                ((com.gymcore.app.WorkoutActivity) activity).toggleWorkoutUnitFromChild();
            }
        });
        UiHelper.attachPressAnimation(tvUnitHeader);
        headerRow.addView(makeHeaderText(activity.getString(R.string.col_set), SetColumnSpec.WEIGHT_SET));
        headerRow.addView(makeHeaderText(activity.getString(R.string.col_previous_short), SetColumnSpec.WEIGHT_PREV));
        headerRow.addView(tvUnitHeader);
        headerRow.addView(makeHeaderText(activity.getString(R.string.col_reps), SetColumnSpec.WEIGHT_REPS));
        headerRow.addView(makeHeaderText("✓", SetColumnSpec.WEIGHT_CHECK));
        card.addView(headerRow);

        LinearLayout setsContainer = new LinearLayout(activity);
        setsContainer.setOrientation(LinearLayout.VERTICAL);
        UiHelper.enableSmoothLayoutTransitions(setsContainer);
        card.addView(setsContainer);

        ExerciseBlockHandle block = new ExerciseBlockHandle(
                blockId, activeExerciseName, RoutineExerciseConfig.sanitizeReps(targetReps),
                RoutineExerciseConfig.sanitizeWeightKg(targetWeightKg),
                card, tvExName, etExerciseRest, setsContainer, restoredFromDraft);
        card.setTag(block);
        blocksById.put(blockId, block);

        UnitRefreshListener headerUnitListener = (oldUnit, newUnit) ->
                tvUnitHeader.setText(newUnit.toLowerCase(Locale.US));
        unitRefreshListeners.add(headerUnitListener);
        block.blockUnitListeners.add(headerUnitListener);

        tvExName.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            showEditExerciseNameDialog(block);
        });

        btnDeleteExercise.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            int logged = block.countCompletedSets();
            Runnable performDelete = () -> {
                deleteBlockCompletedSetsInRoom(block);
                unregisterBlock(block);
                container.removeView(card);
                host.onStructureModified();
                notifyDraftChanged();
            };
            if (logged > 0) {
                new AlertDialog.Builder(activity)
                        .setTitle(R.string.workout_live_edit_remove_logged_title)
                        .setMessage(activity.getString(
                                R.string.workout_live_edit_remove_logged_msg,
                                block.exerciseName[0], logged))
                        .setPositiveButton(R.string.common_remove, (d, w) -> {
                            UiHelper.vibrateSuccess(activity);
                            performDelete.run();
                        })
                        .setNegativeButton(R.string.common_cancel,
                                (d, w) -> UiHelper.vibrateClick(activity))
                        .show();
            } else {
                WorkoutDialogsHelper.showRemoveExerciseDialog(activity, block.exerciseName[0], performDelete);
            }
        });

        int initialRows = Math.max(RoutineExerciseConfig.clampSets(targetSets), initialRowsData.size());
        for (int i = 0; i < initialRows; i++) {
            ActiveWorkoutDraftStore.SetRowDraft rowDraft =
                    i < initialRowsData.size() ? initialRowsData.get(i) : null;
            addSetInputRow(block, rowDraft);
            if (i < block.rows.size()) {
                bindPrevAndHints(block.rows.get(i), null, host.getCurrentUnit(), block.targetReps);
            }
        }

        LinearLayout actionsRow = new LinearLayout(activity);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setPadding(0, dp(6), 0, 0);

        MaterialButton btnAddSet = new MaterialButton(activity);
        btnAddSet.setAllCaps(false);
        btnAddSet.setText(R.string.btn_add_set);
        btnAddSet.setTextSize(13f);
        btnAddSet.setCornerRadius(dp(12));
        btnAddSet.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnAddSet.setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text));
        btnAddSet.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnAddSet.setStrokeWidth(dp(1));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(0, dp(38), 1f);
        addParams.setMargins(0, 0, dp(6), 0);
        btnAddSet.setLayoutParams(addParams);
        btnAddSet.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            addSetInputRow(block, null);
            notifyDraftChanged();
        });

        MaterialButton btnRemoveSet = new MaterialButton(activity);
        btnRemoveSet.setAllCaps(false);
        btnRemoveSet.setText(R.string.btn_remove_short);
        btnRemoveSet.setTextSize(13f);
        btnRemoveSet.setCornerRadius(dp(12));
        btnRemoveSet.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnRemoveSet.setTextColor(ContextCompat.getColor(activity, R.color.negative_drop));
        btnRemoveSet.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnRemoveSet.setStrokeWidth(dp(1));
        btnRemoveSet.setLayoutParams(new LinearLayout.LayoutParams(dp(106), dp(38)));
        btnRemoveSet.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            int count = setsContainer.getChildCount();
            if (count <= 1) {
                return;
            }
            showSelectSetToRemoveDialog(block, setsContainer);
        });

        UiHelper.attachPressAnimation(btnAddSet, btnRemoveSet);
        actionsRow.addView(btnAddSet);
        actionsRow.addView(btnRemoveSet);
        card.addView(actionsRow);

        // Asynchronously hydrate previous-session comparison (ANT.) without disrupting block order
        hydratePreviousSetsAsync(block);
        return block;
    }

    private void showSelectSetToRemoveDialog(@NonNull ExerciseBlockHandle block,
                                             @NonNull LinearLayout setsContainer) {
        int count = setsContainer.getChildCount();
        String[] labels = new String[count];
        String unitLower = host.getCurrentUnit().toLowerCase(Locale.US);
        for (int i = 0; i < count; i++) {
            View child = setsContainer.getChildAt(i);
            SetRowHandle handle = findRowHandle(block, child);
            String wText = handle != null && handle.etWeight != null
                    ? handle.etWeight.getText().toString().trim() : "";
            String rText = handle != null && handle.etReps != null
                    ? handle.etReps.getText().toString().trim() : "";
            if (wText.isEmpty() && rText.isEmpty()) {
                labels[i] = activity.getString(R.string.workout_remove_set_row_empty, i + 1);
            } else {
                String safeW = wText.isEmpty() ? "0" : wText;
                String safeR = rText.isEmpty() ? "0" : rText;
                labels[i] = activity.getString(
                        R.string.workout_remove_set_row_format, i + 1, safeW, unitLower, safeR);
            }
        }
        new AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.workout_remove_set_dialog_title, block.exerciseName[0]))
                .setItems(labels, (dialog, which) -> {
                    if (which < 0 || which >= setsContainer.getChildCount()) {
                        return;
                    }
                    View targetRow = setsContainer.getChildAt(which);
                    Object tag = targetRow.getTag();
                    if (tag instanceof Long && ((Long) tag) > 0L) {
                        viewModel.deleteSet((Long) tag);
                    }
                    SetRowHandle removed = findRowHandle(block, targetRow);
                    setsContainer.removeViewAt(which);
                    if (removed != null) {
                        block.rows.remove(removed);
                    }
                    renumberSets(setsContainer);
                    notifyDraftChanged();
                    UiHelper.vibrateSuccess(activity);
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void hydratePreviousSetsAsync(@NonNull ExerciseBlockHandle block) {
        if (host.getSessionId() <= 0L) {
            return;
        }
        String queryName = block.exerciseName[0];
        LiveData<List<SetLog>> liveData = viewModel.observePreviousSessionSets(queryName, host.getSessionId());
        liveData.observe(activity, new Observer<List<SetLog>>() {
            @Override
            public void onChanged(List<SetLog> previousSets) {
                liveData.removeObserver(this);
                if (activity.isFinishing() || activity.isDestroyed() || !blocksById.containsKey(block.blockId)) {
                    return;
                }
                List<SetLog> safePrev = previousSets == null ? Collections.emptyList() : previousSets;
                previousSetsByExercise.put(block.exerciseName[0], safePrev);

                boolean wasSuppressed = suppressDraftCallbacks;
                suppressDraftCallbacks = true;
                try {
                    if (!block.restoredFromDraft && safePrev.size() > block.rows.size()) {
                        int extra = safePrev.size() - block.rows.size();
                        for (int i = 0; i < extra; i++) {
                            addSetInputRow(block, null);
                        }
                    }
                    String unit = host.getCurrentUnit();
                    for (int i = 0; i < block.rows.size(); i++) {
                        SetRowHandle row = block.rows.get(i);
                        SetLog prev = i < safePrev.size() ? safePrev.get(i) : null;
                        row.previousSet = prev;
                        bindPrevAndHints(row, prev, unit, block.targetReps);
                    }
                } finally {
                    suppressDraftCallbacks = wasSuppressed;
                }
            }
        });
    }

    private void bindPrevAndHints(@NonNull SetRowHandle row,
                                  @Nullable SetLog prevSet,
                                  @NonNull String unit) {
        bindPrevAndHints(row, prevSet, unit, "");
    }

    private void bindPrevAndHints(@NonNull SetRowHandle row,
                                  @Nullable SetLog prevSet,
                                  @NonNull String unit,
                                  @NonNull String targetReps) {
        if (prevSet != null) {
            double prevW = UnitConverter.fromStorageKg(prevSet.weightKg, unit);
            row.tvPrev.setText(String.format(Locale.US, "%.1f×%d", prevW, prevSet.reps));
            row.tvPrev.setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray));
            row.etWeight.setHint(String.format(Locale.US, "%.1f", prevW));
            row.etReps.setHint(String.valueOf(prevSet.reps));
        } else {
            row.tvPrev.setText("-");
            row.tvPrev.setTextColor(ContextCompat.getColor(activity, R.color.text_muted));
            row.etWeight.setHint("0");
            row.etReps.setHint(targetReps.isEmpty() ? "0" : targetReps);
        }
    }

    @NonNull
    public List<RoutineExerciseConfig> exportCurrentRoutineConfigs() {
        List<ActiveWorkoutDraftStore.ExerciseDraft> drafts = exportExerciseDrafts();
        List<RoutineExerciseConfig> configs = new ArrayList<>(drafts.size());
        for (ActiveWorkoutDraftStore.ExerciseDraft d : drafts) {
            ExerciseBlockHandle block = blocksById.get(d.blockId);
            String targetReps = block != null
                    ? block.targetReps : RoutineExerciseConfig.DEFAULT_TARGET_REPS;
            double weightKg = block != null ? block.targetWeightKg : 0.0;
            for (ActiveWorkoutDraftStore.SetRowDraft r : d.rows) {
                if (r.weightText != null && !r.weightText.trim().isEmpty()) {
                    try {
                        double disp = Double.parseDouble(r.weightText.trim().replace(',', '.'));
                        if (Double.isFinite(disp) && disp > 0.0) {
                            weightKg = UnitConverter.toStorageKg(disp, host.getCurrentUnit());
                            break;
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            int setsCount = Math.max(1, d.rows.size());
            configs.add(new RoutineExerciseConfig(d.name, setsCount, targetReps, d.restSeconds, weightKg));
        }
        return configs;
    }

    private TextView makeHeaderText(String text, float weight) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        tv.setTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setLayoutParams(SetColumnSpec.cellParams(
                dp(24), weight, dp(SetColumnSpec.CELL_MARGIN_H_DP)));
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                tv, 8, 11, 1, TypedValue.COMPLEX_UNIT_SP);
        return tv;
    }

    private void addSetInputRow(@NonNull ExerciseBlockHandle block,
                                @Nullable ActiveWorkoutDraftStore.SetRowDraft restoredRow) {
        LinearLayout setsContainer = block.setsContainer;
        String[] exerciseName = block.exerciseName;
        EditText etExerciseRest = block.etRest;

        int initialSetNumber = setsContainer.getChildCount() + 1;
        int marginHPx = dp(SetColumnSpec.CELL_MARGIN_H_DP);
        int rowPadHPx = dp(SetColumnSpec.ROW_PADDING_H_DP);

        List<SetLog> prevList = previousSetsByExercise.get(exerciseName[0]);
        SetLog prevSet = (prevList != null && initialSetNumber - 1 < prevList.size())
                ? prevList.get(initialSetNumber - 1)
                : null;

        final LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(rowPadHPx, dp(4), rowPadHPx, dp(4));
        row.setTag(restoredRow != null && restoredRow.completed ? restoredRow.setLogId : -1L);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.setMargins(0, 0, 0, dp(4));
        row.setLayoutParams(rowParams);
        row.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded));

        final LinearLayout setColContainer = new LinearLayout(activity);
        setColContainer.setOrientation(LinearLayout.VERTICAL);
        setColContainer.setGravity(Gravity.CENTER);
        setColContainer.setLayoutParams(SetColumnSpec.cellParams(
                dp(38), SetColumnSpec.WEIGHT_SET, marginHPx));

        final TextView tvSetNum = new TextView(activity);
        tvSetNum.setTag("set_number_tv");
        tvSetNum.setText(String.valueOf(initialSetNumber));
        tvSetNum.setGravity(Gravity.CENTER);
        tvSetNum.setMaxLines(1);
        tvSetNum.setIncludeFontPadding(false);
        tvSetNum.setTextColor(ContextCompat.getColor(activity, R.color.text_white));
        tvSetNum.setTextSize(12.5f);
        tvSetNum.setTypeface(tvSetNum.getTypeface(), Typeface.BOLD);

        final TextView tvSetType = new TextView(activity);
        tvSetType.setGravity(Gravity.CENTER);
        tvSetType.setMaxLines(1);
        tvSetType.setSingleLine(true);
        tvSetType.setIncludeFontPadding(false);
        tvSetType.setTextSize(8.5f);
        tvSetType.setTypeface(tvSetType.getTypeface(), Typeface.BOLD);
        tvSetType.setPadding(dp(1), 0, dp(1), 0);
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                tvSetType, 6, 9, 1, TypedValue.COMPLEX_UNIT_SP);

        setColContainer.addView(tvSetNum);
        setColContainer.addView(tvSetType);
        enableSetDrag(setColContainer, row, block);

        final TextView tvPrev = new TextView(activity);
        tvPrev.setGravity(Gravity.CENTER);
        tvPrev.setMaxLines(1);
        tvPrev.setSingleLine(true);
        tvPrev.setIncludeFontPadding(false);
        tvPrev.setLayoutParams(SetColumnSpec.cellParams(
                dp(38), SetColumnSpec.WEIGHT_PREV, marginHPx));
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                tvPrev, 8, 11, 1, TypedValue.COMPLEX_UNIT_SP);

        final EditText etWeight = createDarkInput(
                "0",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                SetColumnSpec.WEIGHT_LOAD,
                marginHPx
        );
        etWeight.setContentDescription(activity.getString(R.string.cd_weight_plate_hint));
        etWeight.setOnLongClickListener(v -> {
            double targetWeight = 0.0;
            try {
                targetWeight = Double.parseDouble(etWeight.getText().toString().trim());
            } catch (NumberFormatException ignored) {
            }
            WorkoutDialogsHelper.showPlateCalculatorDialog(activity, host.getCurrentUnit(), targetWeight,
                    (activity instanceof com.gymcore.app.WorkoutActivity)
                            ? newUnit -> ((com.gymcore.app.WorkoutActivity) activity).applyUnitChange(newUnit)
                            : null);
            return true;
        });

        final EditText etReps = createDarkInput(
                "0",
                InputType.TYPE_CLASS_NUMBER,
                SetColumnSpec.WEIGHT_REPS,
                marginHPx
        );

        final FrameLayout checkTapContainer = new FrameLayout(activity);
        checkTapContainer.setLayoutParams(SetColumnSpec.cellParams(
                dp(38), SetColumnSpec.WEIGHT_CHECK, marginHPx));
        checkTapContainer.setClickable(true);
        checkTapContainer.setFocusable(true);
        checkTapContainer.setContentDescription(activity.getString(R.string.cd_complete_set));

        final View checkBoxView = new View(activity);
        checkBoxView.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_checkbox_selector));
        FrameLayout.LayoutParams checkIconParams = new FrameLayout.LayoutParams(dp(26), dp(26));
        checkIconParams.gravity = Gravity.CENTER;
        checkBoxView.setLayoutParams(checkIconParams);
        checkTapContainer.addView(checkBoxView);

        final boolean[] isCompleted = {false};
        final SetType[] selectedSetType = {restoredRow != null
                ? SetType.fromValue(restoredRow.setType) : SetType.NORMAL};
        final String[] setNotes = {restoredRow != null ? restoredRow.notes : ""};
        final PrCalculator.PersonalRecords[] rowPersonalRecords = {
                PrCalculator.PersonalRecords.NONE
        };

        SetRowHandle rowHandle = new SetRowHandle(
                row, tvPrev, etWeight, etReps, isCompleted, selectedSetType, setNotes, prevSet);
        block.rows.add(rowHandle);

        bindPrevAndHints(rowHandle, prevSet, host.getCurrentUnit());

        UnitRefreshListener rowUnitListener = (oldUnit, newUnit) -> {
            if (rowHandle.previousSet != null) {
                bindPrevAndHints(rowHandle, rowHandle.previousSet, newUnit);
            }
            String typed = etWeight.getText().toString().trim();
            if (!typed.isEmpty()) {
                try {
                    double val = Double.parseDouble(typed);
                    double kg = UnitConverter.toStorageKg(val, oldUnit);
                    double converted = UnitConverter.fromStorageKg(kg, newUnit);
                    etWeight.setText(String.format(Locale.US, "%.1f", converted));
                } catch (NumberFormatException ignored) {
                }
            }
        };
        unitRefreshListeners.add(rowUnitListener);
        block.blockUnitListeners.add(rowUnitListener);

        LinearLayout statusRow = new LinearLayout(activity);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        statusRow.setPadding(dp(4), dp(2), dp(4), 0);
        statusRow.setVisibility(View.GONE);

        TextView tvPrBadge = new TextView(activity);
        tvPrBadge.setText(R.string.pr_badge);
        tvPrBadge.setTextColor(ContextCompat.getColor(activity, R.color.accent_pro));
        tvPrBadge.setTextSize(11.5f);
        tvPrBadge.setTypeface(tvPrBadge.getTypeface(), Typeface.BOLD);
        tvPrBadge.setVisibility(View.GONE);

        Runnable applySetTypeStyle = () -> {
            tvSetType.setText(shortSetTypeLabel(selectedSetType[0]));
            int colorRes;
            switch (selectedSetType[0]) {
                case WARMUP:
                    colorRes = R.color.text_muted;
                    break;
                case FAILURE:
                    colorRes = R.color.negative_drop;
                    break;
                case DROPSET:
                    colorRes = R.color.accent_pro;
                    break;
                case NORMAL:
                default:
                    colorRes = R.color.accent_workout;
                    break;
            }
            tvSetType.setTextColor(ContextCompat.getColor(activity, colorRes));
        };
        applySetTypeStyle.run();

        setColContainer.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            WorkoutDialogsHelper.showSetTypePickerDialog(activity, selectedSetType[0], pickedType -> {
                selectedSetType[0] = pickedType;
                applySetTypeStyle.run();
                boolean showPr = rowPersonalRecords[0].hasAny() && selectedSetType[0] != SetType.WARMUP;
                tvPrBadge.setVisibility(showPr ? View.VISIBLE : View.GONE);
                statusRow.setVisibility(showPr ? View.VISIBLE : View.GONE);
                Object tag = row.getTag();
                if (isCompleted[0] && tag instanceof Long && (Long) tag > 0) {
                    viewModel.updateSetType((Long) tag, selectedSetType[0].name());
                }
                notifyDraftChanged();
            });
        });

        // Restore saved text values (both completed sets and unmarked draft values)
        if (restoredRow != null) {
            if (!restoredRow.weightText.isEmpty()) {
                etWeight.setText(restoredRow.weightText);
            }
            if (!restoredRow.repsText.isEmpty()) {
                etReps.setText(restoredRow.repsText);
            }
            if (restoredRow.completed) {
                isCompleted[0] = true;
                etWeight.setEnabled(false);
                etReps.setEnabled(false);
                applyCompletedRowStyle(row);
                checkBoxView.setSelected(true);
            }
        } else if (!block.restoredFromDraft && block.targetWeightKg > 0.0) {
            double displayWeight = UnitConverter.fromStorageKg(block.targetWeightKg, host.getCurrentUnit());
            if (displayWeight > 0.0) {
                double rounded = Math.round(displayWeight * 10.0) / 10.0;
                String formatted = Math.abs(rounded - Math.rint(rounded)) < 0.05
                        ? String.valueOf((long) Math.rint(rounded))
                        : String.format(Locale.US, "%.1f", rounded);
                etWeight.setText(formatted);
            }
        }

        // Watch text edits to persist unmarked typed values live
        etWeight.addTextChangedListener(simpleTextWatcher(this::notifyDraftChanged));
        etReps.addTextChangedListener(simpleTextWatcher(this::notifyDraftChanged));

        checkTapContainer.setOnClickListener(v -> {
            if (!isCompleted[0]) {
                String wStr = etWeight.getText().toString().trim();
                String rStr = etReps.getText().toString().trim();
                if (wStr.isEmpty() || rStr.isEmpty()) {
                    UiHelper.vibrateClick(activity);
                    UiHelper.showToast(activity, activity.getString(R.string.toast_enter_weight_reps));
                    return;
                }
                double inputWeight;
                int reps;
                try {
                    inputWeight = Double.parseDouble(wStr);
                    reps = Integer.parseInt(rStr);
                } catch (NumberFormatException e) {
                    UiHelper.vibrateClick(activity);
                    UiHelper.showToast(activity, activity.getString(R.string.toast_invalid_number));
                    return;
                }
                if (inputWeight <= 0 || reps <= 0) {
                    UiHelper.vibrateClick(activity);
                    UiHelper.showToast(activity, activity.getString(R.string.toast_must_be_positive));
                    return;
                }

                HapticFeedbackHelper.setCompleted(activity);
                int currentSetNum = Integer.parseInt(tvSetNum.getText().toString());
                double weightKg = UnitConverter.toStorageKg(inputWeight, host.getCurrentUnit());
                viewModel.logSet(host.getSessionId(), exerciseName[0], currentSetNum, weightKg, reps,
                        selectedSetType[0].name(), result -> {
                            if (isCompleted[0]) {
                                row.setTag(result.id);
                                rowPersonalRecords[0] = result.personalRecords;
                                if (result.id > 0 && result.personalRecords.hasAny()
                                        && selectedSetType[0] != SetType.WARMUP) {
                                    tvPrBadge.setVisibility(View.VISIBLE);
                                    statusRow.setVisibility(View.VISIBLE);
                                    host.onPersonalRecord(result.personalRecords);
                                }
                                notifyDraftChanged();
                            } else if (result.id > 0) {
                                viewModel.deleteSet(result.id);
                            }
                        });

                isCompleted[0] = true;
                etWeight.setEnabled(false);
                etReps.setEnabled(false);
                applyCompletedRowStyle(row);
                checkBoxView.setSelected(true);
                checkBoxView.animate()
                        .scaleX(1.18f)
                        .scaleY(1.18f)
                        .setDuration(90L)
                        .withEndAction(() -> checkBoxView.animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .setDuration(140L)
                                .setInterpolator(new OvershootInterpolator(1.4f))
                                .start())
                        .start();

                notifyDraftChanged();
                host.startRestForExercise(etExerciseRest.getText().toString(), exerciseName[0]);
            } else {
                UiHelper.vibrateClick(activity);
                Object tag = row.getTag();
                if (tag instanceof Long && (Long) tag > 0) {
                    viewModel.deleteSet((Long) tag);
                }
                row.setTag(-1L);
                isCompleted[0] = false;
                etWeight.setEnabled(true);
                etReps.setEnabled(true);
                row.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded));
                checkBoxView.setSelected(false);
                checkBoxView.animate()
                        .scaleX(0.9f)
                        .scaleY(0.9f)
                        .setDuration(80L)
                        .withEndAction(() -> checkBoxView.animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .setDuration(120L)
                                .start())
                        .start();
                notifyDraftChanged();
            }
        });

        row.setOnClickListener(v -> {
            Object tag = row.getTag();
            if (isCompleted[0] && tag instanceof Long && (Long) tag > 0) {
                long setId = (Long) tag;
                int setNum = Integer.parseInt(tvSetNum.getText().toString());
                UiHelper.vibrateClick(activity);
                WorkoutDialogsHelper.showEditOrDeleteCompletedSetDialog(
                        activity, host.getCurrentUnit(), exerciseName[0], setNum,
                        etWeight.getText().toString(), etReps.getText().toString(), setNotes[0],
                        new WorkoutDialogsHelper.CompletedSetEditCallback() {
                            @Override
                            public void onSave(double newWeightDisplay, int newReps, String newNotes) {
                                double kg = UnitConverter.toStorageKg(newWeightDisplay, host.getCurrentUnit());
                                setNotes[0] = newNotes;
                                viewModel.updateSetWithNotes(setId, kg, newReps, setNum, newNotes);
                                etWeight.setText(String.format(Locale.US, "%.1f", newWeightDisplay));
                                etReps.setText(String.valueOf(newReps));
                                notifyDraftChanged();
                                Toast.makeText(activity,
                                        activity.getString(R.string.toast_set_updated), Toast.LENGTH_SHORT).show();
                            }

                            @Override
                            public void onDelete() {
                                viewModel.deleteSet(setId);
                                row.setTag(-1L);
                                isCompleted[0] = false;
                                etWeight.setEnabled(true);
                                etReps.setEnabled(true);
                                row.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded));
                                checkBoxView.setSelected(false);
                                etWeight.setText("");
                                etReps.setText("");
                                notifyDraftChanged();
                                Toast.makeText(activity,
                                        activity.getString(R.string.toast_set_deleted), Toast.LENGTH_SHORT).show();
                            }
                        }
                );
            }
        });

        LinearLayout inputRow = new LinearLayout(activity);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.addView(setColContainer);
        inputRow.addView(tvPrev);
        inputRow.addView(etWeight);
        inputRow.addView(etReps);
        inputRow.addView(checkTapContainer);
        statusRow.addView(tvPrBadge);
        row.addView(inputRow);
        row.addView(statusRow);
        setsContainer.addView(row);
    }

    private void applyCompletedRowStyle(LinearLayout row) {
        GradientDrawable completedBackground = new GradientDrawable();
        completedBackground.setColor(ContextCompat.getColor(activity, R.color.completed_set_bg));
        completedBackground.setCornerRadius(dp(12));
        completedBackground.setStroke(dp(1), ContextCompat.getColor(activity, R.color.completed_set_border));
        row.setBackground(completedBackground);
    }

    private EditText createDarkInput(String hint, int inputType, float weight, int marginHPx) {
        EditText et = new EditText(activity);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setGravity(Gravity.CENTER);
        et.setTextColor(ContextCompat.getColor(activity, R.color.text_white));
        et.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        et.setTextSize(13f);
        et.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        et.setPadding(dp(2), dp(2), dp(2), dp(2));

        et.setOnClickListener(v -> UiHelper.vibrateClick(activity));
        et.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) UiHelper.vibrateClick(activity);
        });

        et.setLayoutParams(SetColumnSpec.cellParams(dp(38), weight, marginHPx));
        return et;
    }

    private static TextWatcher simpleTextWatcher(@NonNull Runnable onChange) {
        return new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                onChange.run();
            }
        };
    }

    public List<String> getCurrentExerciseNames() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof ExerciseBlockHandle) {
                String name = ((ExerciseBlockHandle) tag).exerciseName[0];
                if (name != null && !name.trim().isEmpty()) {
                    names.add(name.trim());
                }
            }
        }
        return names;
    }

    public List<String> getCurrentExerciseRests() {
        List<String> rests = new ArrayList<>();
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof ExerciseBlockHandle) {
                EditText etRest = ((ExerciseBlockHandle) tag).etRest;
                int sec = WorkoutTimerController.parseRestToSeconds(
                        etRest.getText() == null ? "" : etRest.getText().toString(), 90);
                rests.add(WorkoutTimerController.formatRestSecondsMmSs(sec));
            }
        }
        return rests;
    }

    private int shortSetTypeLabel(@NonNull SetType type) {
        switch (type) {
            case WARMUP:
                return R.string.set_type_short_warmup;
            case FAILURE:
                return R.string.set_type_short_failure;
            case DROPSET:
                return R.string.set_type_short_dropset;
            case NORMAL:
            default:
                return R.string.set_type_short_normal;
        }
    }
}
