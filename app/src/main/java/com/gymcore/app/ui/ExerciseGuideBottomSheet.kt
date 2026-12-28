package com.gymcore.app.ui

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.lifecycle.MutableLiveData
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.R
import com.gymcore.app.models.ExerciseGuide
import com.gymcore.app.ui.view.ExerciseVectorMotionView
import com.gymcore.app.ui.workout.CustomExerciseMusclePickerDialog
import com.gymcore.app.ui.workout.ExerciseGuideActions
import com.gymcore.app.ui.workout.ExerciseGuideComposeHost
import com.gymcore.app.ui.workout.ExerciseGuideUiState
import com.gymcore.app.util.ExerciseCatalogMatcher
import com.gymcore.app.util.ExerciseMuscleResolver
import com.gymcore.app.utils.GymBottomSheetHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper

class ExerciseGuideBottomSheet : BottomSheetDialogFragment() {

    private val uiStateLiveData = MutableLiveData<ExerciseGuideUiState>()
    private var motionView: ExerciseVectorMotionView? = null
    private var matchedGuide: ExerciseGuide? = null
    private var queryName = ""
    private var resolvedMovement = ExerciseVectorMotionView.MovementType.GENERIC_DUMBBELL

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        queryName = arguments?.getString(ARG_EXERCISE_NAME, "") ?: ""
        val guide = ExerciseCatalogMatcher.findBestMatch(context, queryName)
        matchedGuide = guide
        val animAsset = guide?.animationAsset ?: FALLBACK_ANIMATION
        resolvedMovement = if (guide != null) {
            ExerciseVectorMotionView.MovementType.fromMotionTypeOrFallback(guide.motionType, animAsset)
        } else {
            ExerciseVectorMotionView.MovementType.GENERIC_DUMBBELL
        }

        uiStateLiveData.value = buildUiState(context, false)

        val composeView = ExerciseGuideComposeHost.createComposeView(
            context,
            uiStateLiveData,
            { ctx -> createEmbeddedMediaView(ctx) },
            object : ExerciseGuideActions {
                override fun onTogglePlay() {
                    UiHelper.vibrateClick(requireContext())
                    toggleMediaPlayback()
                }

                override fun onExpandFullscreen() {
                    UiHelper.vibrateClick(requireContext())
                    val st = uiStateLiveData.value
                    val titleStr = st?.title ?: queryName
                    val primaryStr = st?.primaryMuscle ?: ""
                    ExerciseFullscreenDialogFragment.newInstance(
                        titleStr, primaryStr, queryName, resolvedMovement.name
                    ).show(childFragmentManager, "exercise_fullscreen_viewer")
                }

                override fun onEditCustomMuscles() {
                    UiHelper.vibrateClick(requireContext())
                    CustomExerciseMusclePickerDialog.showFull(requireContext(), queryName) { primary, _, _, _ ->
                        if (!isAdded) return@showFull
                        val paused = uiStateLiveData.value?.isMediaPaused ?: false
                        uiStateLiveData.value = buildUiState(requireContext(), paused)
                        UiHelper.showToast(
                            requireContext(),
                            getString(
                                R.string.custom_muscle_picker_saved_toast,
                                queryName,
                                getString(primary.labelRes)
                            )
                        )
                    }
                }

                override fun onClose() {
                    UiHelper.vibrateClick(requireContext())
                    dismiss()
                }
            }
        )
        return GymBottomSheetHelper.wrapComposeWithDragHandle(requireContext(), composeView)
    }

    override fun onStart() {
        super.onStart()
        GymBottomSheetHelper.configure(dialog, null)
    }

    private fun buildUiState(context: Context, mediaPaused: Boolean): ExerciseGuideUiState {
        val english = LocaleHelper.isEnglish(context)
        val guide = matchedGuide
        if (guide != null) {
            val catalogName = guide.getLocalizedName(english) ?: ""
            val title = queryName.ifEmpty { catalogName }
            val subtitle = if (queryName.isNotEmpty() && !queryName.equals(catalogName, ignoreCase = true)) {
                getString(R.string.guide_matched_reference, catalogName)
            } else {
                ""
            }
            return ExerciseGuideUiState(
                title,
                subtitle,
                getString(R.string.guide_primary_muscle, guide.getLocalizedPrimaryMuscle(english) ?: ""),
                getString(R.string.guide_secondary_muscles, guide.getLocalizedSecondaryMuscles(english) ?: ""),
                getString(R.string.guide_equipment, guide.getLocalizedEquipment(english) ?: ""),
                guide.getLocalizedSteps(english),
                guide.getLocalizedTip(english) ?: "",
                false,
                mediaPaused
            )
        }

        val title = queryName.ifEmpty { getString(R.string.guide_generic_title) }
        val customMuscles = ExerciseMuscleResolver.resolve(context, queryName)
        val primaryText: String
        val secondaryText: String
        if (customMuscles != null) {
            primaryText = getString(R.string.guide_primary_muscle, getString(customMuscles.primary.labelRes))
            secondaryText = if (customMuscles.secondary.isEmpty()) {
                getString(R.string.guide_secondary_muscles, "—")
            } else {
                val secLabels = customMuscles.secondary.map { getString(it.labelRes) }
                getString(R.string.guide_secondary_muscles, secLabels.joinToString(", "))
            }
        } else {
            primaryText = getString(R.string.guide_primary_muscle, getString(R.string.guide_generic_primary))
            secondaryText = getString(R.string.guide_secondary_muscles, getString(R.string.guide_generic_secondary))
        }

        return ExerciseGuideUiState(
            title,
            getString(R.string.guide_generic_subtitle),
            primaryText,
            secondaryText,
            getString(R.string.guide_equipment, getString(R.string.guide_generic_equipment)),
            listOf(
                getString(R.string.guide_generic_step_1),
                getString(R.string.guide_generic_step_2),
                getString(R.string.guide_generic_step_3)
            ),
            getString(R.string.guide_generic_tip),
            queryName.trim().isNotEmpty(),
            mediaPaused
        )
    }

    private fun createEmbeddedMediaView(context: Context): View {
        val frame = FrameLayout(context)
        val match = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        val motion = ExerciseVectorMotionView(context).apply {
            layoutParams = match
            visibility = View.VISIBLE
        }
        motionView = motion
        frame.addView(motion)

        bindVectorMotion(context, resolvedMovement, motion)
        return frame
    }

    private fun toggleMediaPlayback() {
        val current = uiStateLiveData.value
        val nextPaused = current == null || !current.isMediaPaused
        if (current != null) {
            uiStateLiveData.value = current.copy(isMediaPaused = nextPaused)
        }
        motionView?.let { motion ->
            if (nextPaused) motion.stopAnimation() else motion.startAnimation()
        }
    }

    override fun onDestroyView() {
        motionView?.stopAnimation()
        motionView = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_EXERCISE_NAME = "arg_exercise_name"
        private const val FALLBACK_ANIMATION = "animations/anim_empty_routines.json"

        @JvmStatic
        fun newInstance(exerciseName: String?): ExerciseGuideBottomSheet =
            ExerciseGuideBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_EXERCISE_NAME, exerciseName)
                }
            }

        /**
         * Binds the proprietary biomechanical vector renderer ([ExerciseVectorMotionView])
         * shared by [ExerciseGuideBottomSheet] and [ExerciseFullscreenDialogFragment].
         */
        @JvmStatic
        fun bindVectorMotion(
            context: Context,
            resolvedMovement: ExerciseVectorMotionView.MovementType,
            motionView: ExerciseVectorMotionView
        ) {
            motionView.visibility = View.VISIBLE
            motionView.refreshLocalizedLegend(context)
            motionView.setMovementType(resolvedMovement)
            motionView.startAnimation()
        }
    }
}
