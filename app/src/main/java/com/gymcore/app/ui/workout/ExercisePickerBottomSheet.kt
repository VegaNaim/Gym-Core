package com.gymcore.app.ui.workout

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LiveData
import com.google.firebase.auth.FirebaseAuth
import com.gymcore.app.R
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.data.local.ExerciseCatalogEntity
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.ui.components.ClearFocusOnImeCloseAndUserDrag
import com.gymcore.app.ui.components.GymComposeModalSheetHelper
import com.gymcore.app.ui.components.GymComposeModalSheetScaffold
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.util.CustomExerciseMuscleStore
import com.gymcore.app.util.ExerciseCatalogSeeder
import com.gymcore.app.util.ExerciseMuscleResolver
import com.gymcore.app.utils.UiHelper
import java.text.Collator
import java.util.Locale

/**
 * Hevy-style exercise catalog picker BottomSheet.
 * Features real-time Room search, primary muscle & equipment filter chips,
 * and a guided "Crear ejercicio: <nombre>" flow that requires muscle assignment before inserting.
 */
class ExercisePickerBottomSheet : DialogFragment() {

    fun interface OnExercisePickedListener {
        fun onExercisePicked(exerciseId: Long, exerciseName: String)
    }

    private var listener: OnExercisePickedListener? = null

    fun setOnExercisePickedListener(callback: OnExercisePickedListener) {
        this.listener = callback
    }

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_ComposeModalSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "guest"
        val db = AppDatabase.getInstance(ctx, uid)
        ExerciseCatalogSeeder.seedAsyncIfNeeded(ctx, db)
        val catalogLiveData: LiveData<List<ExerciseCatalogEntity>> = db.exerciseCatalogDao().observeAll()

        return ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme(accentSelector = { it.workout }) {
                    val items by catalogLiveData.observeAsState(emptyList())
                    GymComposeModalSheetScaffold(onDismissRequest = { dismissAllowingStateLoss() }) {
                        ExercisePickerSheetContent(
                            catalog = items,
                            onSelectExercise = { entity ->
                                listener?.onExercisePicked(entity.id, entity.name)
                                dismissAllowingStateLoss()
                            },
                            onRequestCreateExercise = { rawName ->
                                openGuidedCreateExercise(ctx, db, rawName)
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        GymComposeModalSheetHelper.configureWindow(dialog, requireContext())
    }

    private fun openGuidedCreateExercise(
        context: Context,
        db: AppDatabase,
        rawName: String
    ) {
        val initialName = rawName.trim()
        CustomExerciseMusclePickerDialog.showFullWithName(
            context,
            initialExerciseName = initialName,
            allowEditName = true
        ) { finalName, primary, secondary, equipmentKey, notes ->
            val cleanName = finalName.trim()
            if (cleanName.isEmpty()) return@showFullWithName
            val mainHandler = Handler(Looper.getMainLooper())
            AppDatabase.databaseWriteExecutor.execute {
                val now = System.currentTimeMillis()
                val normalized = ExerciseMuscleResolver.normalizeName(cleanName)
                val dao = db.exerciseCatalogDao()
                val secondaryCsv = secondary
                    .filter { it != primary }
                    .distinct()
                    .joinToString(",") { it.key }
                val existing = dao.getByNormalizedNameSync(normalized)
                val savedId: Long = if (existing != null) {
                    existing.name = cleanName
                    existing.primaryMuscle = primary.key
                    existing.secondaryMuscles = secondaryCsv
                    if (equipmentKey.isNotBlank()) existing.equipment = equipmentKey.trim()
                    existing.updatedAt = now
                    dao.update(existing)
                    existing.id
                } else {
                    val entity = ExerciseCatalogEntity().apply {
                        this.name = cleanName
                        this.normalizedName = normalized
                        this.primaryMuscle = primary.key
                        this.secondaryMuscles = secondaryCsv
                        this.equipment = equipmentKey.trim()
                        this.isCustom = true
                        this.updatedAt = now
                    }
                    val inserted = dao.insert(entity)
                    if (inserted > 0L) inserted else dao.getByNormalizedNameSync(normalized)?.id ?: 0L
                }
                if (savedId > 0L) {
                    db.setLogDao().backfillExerciseIdByName(cleanName, savedId)
                }
                CustomExerciseMuscleStore.save(context, cleanName, primary, secondary, equipmentKey, notes)
                mainHandler.post {
                    UiHelper.showToast(
                        context,
                        context.getString(
                            R.string.custom_muscle_picker_saved_toast,
                            cleanName,
                            context.getString(primary.labelRes)
                        )
                    )
                    listener?.onExercisePicked(savedId, cleanName)
                    if (isAdded) dismissAllowingStateLoss()
                }
            }
        }
    }

    companion object {
        const val TAG = "exercise_picker_bottom_sheet"

        @JvmStatic
        fun show(
            fragmentManager: FragmentManager,
            listener: OnExercisePickedListener
        ) {
            val sheet = ExercisePickerBottomSheet()
            sheet.setOnExercisePickedListener(listener)
            sheet.show(fragmentManager, TAG)
        }
    }
}

private val PICKER_EQUIPMENT_OPTIONS = listOf(
    "" to R.string.exercise_picker_filter_all,
    "BARBELL" to R.string.custom_equip_barbell,
    "DUMBBELL" to R.string.custom_equip_dumbbell,
    "CABLE" to R.string.custom_equip_cable,
    "MACHINE" to R.string.custom_equip_machine,
    "BODYWEIGHT" to R.string.custom_equip_bodyweight
)

@Composable
private fun ExercisePickerSheetContent(
    catalog: List<ExerciseCatalogEntity>,
    onSelectExercise: (ExerciseCatalogEntity) -> Unit,
    onRequestCreateExercise: (String) -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val selectionColors = LocalTextSelectionColors.current
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    val isDark = colorScheme.background.luminance() < 0.5f
    val sheetBg = if (isDark) Color(0xFF0C0C0E) else Color(0xFFFFFFFF)
    val rowBg = if (isDark) Color(0xFF141418) else Color(0xFFF5F5F7)

    var query by remember { mutableStateOf("") }
    var selectedMuscle by remember { mutableStateOf<MuscleGroup?>(null) }
    var selectedEquipment by remember { mutableStateOf("") }

    ClearFocusOnImeCloseAndUserDrag(interactionSource = listState.interactionSource)

    val normQuery = remember(query) { ExerciseMuscleResolver.normalizeName(query) }

    val filtered = remember(catalog, normQuery, selectedMuscle, selectedEquipment) {
        catalog.filter { item ->
            val matchesQuery = normQuery.isEmpty() ||
                item.normalizedName.contains(normQuery) ||
                ExerciseMuscleResolver.normalizeName(item.name).contains(normQuery)
            val matchesMuscle = selectedMuscle == null ||
                item.primaryMuscle.equals(selectedMuscle!!.key, ignoreCase = true) ||
                item.primaryMuscle.equals(selectedMuscle!!.name, ignoreCase = true)
            val matchesEquip = selectedEquipment.isEmpty() ||
                item.equipment.equals(selectedEquipment, ignoreCase = true)
            matchesQuery && matchesMuscle && matchesEquip
        }
    }

    val hasExactMatch = remember(catalog, normQuery) {
        normQuery.isNotEmpty() && catalog.any { it.normalizedName == normQuery }
    }

    val muscleGroups = remember(context) {
        val collator = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }
        MuscleGroup.values().sortedWith { a, b ->
            collator.compare(context.getString(a.labelRes), context.getString(b.labelRes))
        }
    }

    Surface(
        color = sheetBg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            // Header: title + always-accessible "+ Crear" button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.exercise_picker_title),
                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 20.sp),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Surface(
                    onClick = {
                        focusManager.clearFocus(force = true)
                        onRequestCreateExercise(query.trim())
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = accents.workout.copy(alpha = if (isDark) 0.18f else 0.12f),
                    border = BorderStroke(1.dp, accents.workout.copy(alpha = 0.65f)),
                    modifier = Modifier.height(34.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.exercise_picker_create_short),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = accents.workout,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Search input
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.exercise_picker_search_hint),
                        color = accents.textMuted,
                        fontSize = 14.sp
                    )
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        tint = accents.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accents.workout,
                    cursorColor = accents.workout,
                    selectionColors = selectionColors,
                    unfocusedBorderColor = colorScheme.outlineVariant,
                    focusedContainerColor = colorScheme.surfaceVariant,
                    unfocusedContainerColor = colorScheme.surfaceVariant,
                    focusedTextColor = colorScheme.onSurface,
                    unfocusedTextColor = colorScheme.onSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp)
            )

            // Primary muscle filter chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp)
            ) {
                item(key = "muscle_all") {
                    PickerFilterChip(
                        label = stringResource(R.string.exercise_picker_filter_all),
                        selected = selectedMuscle == null,
                        accent = accents.workout,
                        onClick = { selectedMuscle = null }
                    )
                }
                items(items = muscleGroups, key = { it.name }) { group ->
                    PickerFilterChip(
                        label = stringResource(group.labelRes),
                        selected = selectedMuscle == group,
                        accent = accents.workout,
                        onClick = {
                            selectedMuscle = if (selectedMuscle == group) null else group
                        }
                    )
                }
            }

            // Equipment filter chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 8.dp)
            ) {
                items(items = PICKER_EQUIPMENT_OPTIONS, key = { it.first.ifEmpty { "ALL" } }) { (key, labelRes) ->
                    PickerFilterChip(
                        label = stringResource(labelRes),
                        selected = selectedEquipment == key,
                        accent = accents.workout,
                        onClick = {
                            selectedEquipment = if (selectedEquipment == key) "" else key
                        }
                    )
                }
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            val trimmedQuery = query.trim()
            val showInlineCreateCta = trimmedQuery.isNotEmpty() && !hasExactMatch

            // Exercise list
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 420.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filtered.isEmpty()) {
                    item(key = "empty_state") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.exercise_picker_empty_results),
                                fontSize = 13.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            if (showInlineCreateCta) {
                                Button(
                                    onClick = {
                                        focusManager.clearFocus(force = true)
                                        onRequestCreateExercise(trimmedQuery)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accents.workout,
                                        contentColor = colorScheme.onSecondary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.exercise_picker_create_cta, trimmedQuery),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(items = filtered, key = { "${it.id}_${it.normalizedName}" }) { entity ->
                        val primaryGroup = MuscleGroup.fromKey(entity.primaryMuscle)
                        val primaryLabel = primaryGroup?.let { context.getString(it.labelRes) } ?: ""
                        val equipLabel = equipmentLabelRes(entity.equipment)?.let { context.getString(it) } ?: ""
                        val meta = listOf(primaryLabel, equipLabel).filter { it.isNotBlank() }.joinToString(" · ")

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = rowBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    focusManager.clearFocus(force = true)
                                    onSelectExercise(entity)
                                }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = entity.name,
                                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 14.5.sp),
                                    color = colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (meta.isNotEmpty()) {
                                    Text(
                                        text = meta,
                                        fontSize = 12.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (showInlineCreateCta) {
                        item(key = "create_partial_cta") {
                            Button(
                                onClick = {
                                    focusManager.clearFocus(force = true)
                                    onRequestCreateExercise(trimmedQuery)
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accents.workout,
                                    contentColor = colorScheme.onSecondary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .height(48.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.exercise_picker_create_cta, trimmedQuery),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerFilterChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent else colorScheme.surfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.height(32.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) colorScheme.onSecondary else colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private fun equipmentLabelRes(key: String?): Int? = when (key?.trim()?.uppercase()) {
    "BARBELL" -> R.string.custom_equip_barbell
    "DUMBBELL" -> R.string.custom_equip_dumbbell
    "CABLE" -> R.string.custom_equip_cable
    "MACHINE" -> R.string.custom_equip_machine
    "BODYWEIGHT" -> R.string.custom_equip_bodyweight
    "OTHER" -> R.string.custom_equip_other
    else -> null
}
