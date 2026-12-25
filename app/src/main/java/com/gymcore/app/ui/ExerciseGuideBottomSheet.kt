package com.gymcore.app.ui

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.fragment.app.Fragment
import androidx.lifecycle.MutableLiveData
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieDrawable
import com.airbnb.lottie.RenderMode
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.R
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.models.ExerciseGuide
import com.gymcore.app.ui.view.ExerciseVectorMotionView
import com.gymcore.app.ui.workout.CustomExerciseMusclePickerDialog
import com.gymcore.app.ui.workout.ExerciseGuideActions
import com.gymcore.app.ui.workout.ExerciseGuideComposeHost
import com.gymcore.app.ui.workout.ExerciseGuideUiState
import com.gymcore.app.util.ExerciseCatalogMatcher
import com.gymcore.app.util.ExerciseMediaLoader
import com.gymcore.app.util.ExerciseMuscleResolver
import com.gymcore.app.utils.GymBottomSheetHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper

class ExerciseGuideBottomSheet : BottomSheetDialogFragment() {

    private val uiStateLiveData = MutableLiveData<ExerciseGuideUiState>()
    private var lottieMedia: LottieAnimationView? = null
    private var ivAnimatedMedia: ImageView? = null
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
        }
        motionView = motion
        frame.addView(motion)

        val lottie = LottieAnimationView(context).apply {
            layoutParams = match
            visibility = View.GONE
        }
        lottieMedia = lottie
        frame.addView(lottie)

        val image = ImageView(context).apply {
            layoutParams = match
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        ivAnimatedMedia = image
        frame.addView(image)

        val progress = ProgressBar(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER
            }
            visibility = View.GONE
        }
        frame.addView(progress)

        bindExerciseMediaPlayer(
            this, context, matchedGuide, resolvedMovement,
            lottie, image, motion, progress
        )
        return frame
    }

    private fun toggleMediaPlayback() {
        val current = uiStateLiveData.value
        val nextPaused = current == null || !current.isMediaPaused
        if (current != null) {
            uiStateLiveData.value = current.copy(isMediaPaused = nextPaused)
        }
        val lottie = lottieMedia
        val image = ivAnimatedMedia
        val motion = motionView
        when {
            lottie != null && lottie.visibility == View.VISIBLE -> {
                if (nextPaused) lottie.pauseAnimation() else lottie.resumeAnimation()
            }
            image != null && image.visibility == View.VISIBLE -> {
                val d = image.drawable
                if (d is Animatable) {
                    if (nextPaused) d.stop() else d.start()
                }
            }
            motion != null && motion.visibility == View.VISIBLE -> {
                if (nextPaused) motion.stopAnimation() else motion.startAnimation()
            }
        }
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
         * Universal media player shared by [ExerciseGuideBottomSheet] and
         * [ExerciseFullscreenDialogFragment].
         */
        @JvmStatic
        fun bindExerciseMediaPlayer(
            fragment: Fragment,
            context: Context,
            guide: ExerciseGuide?,
            resolvedMovement: ExerciseVectorMotionView.MovementType,
            lottieView: LottieAnimationView,
            imageView: ImageView,
            motionView: ExerciseVectorMotionView,
            progressBar: ProgressBar
        ) {
            val showVectorFallback = Runnable {
                if (!fragment.isAdded) return@Runnable
                progressBar.visibility = View.GONE
                lottieView.cancelAnimation()
                lottieView.visibility = View.GONE
                imageView.visibility = View.GONE
                motionView.visibility = View.VISIBLE
                motionView.refreshLocalizedLegend(context)
                motionView.setMovementType(resolvedMovement)
                motionView.startAnimation()
            }

            val media = ExerciseMediaLoader.resolve(context, guide)
            if (media == null) {
                showVectorFallback.run()
                return
            }

            motionView.stopAnimation()
            motionView.visibility = View.GONE

            if (media.format == ExerciseMediaLoader.MediaFormat.LOTTIE_JSON) {
                progressBar.visibility = View.GONE
                imageView.visibility = View.GONE
                lottieView.visibility = View.VISIBLE
                lottieView.renderMode = RenderMode.HARDWARE
                lottieView.repeatCount = LottieDrawable.INFINITE
                lottieView.setFailureListener { showVectorFallback.run() }
                lottieView.setAnimation(media.assetRelativePath)
                lottieView.playAnimation()
                return
            }

            lottieView.cancelAnimation()
            lottieView.visibility = View.GONE
            imageView.visibility = View.VISIBLE
            progressBar.visibility = View.VISIBLE

            Glide.with(fragment)
                .load(media.assetUri)
                .override(Target.SIZE_ORIGINAL, Target.SIZE_ORIGINAL)
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .dontTransform()
                .listener(object : RequestListener<Drawable> {
                    override fun onLoadFailed(
                        e: GlideException?,
                        model: Any?,
                        target: Target<Drawable>,
                        isFirstResource: Boolean
                    ): Boolean {
                        showVectorFallback.run()
                        return true
                    }

                    override fun onResourceReady(
                        resource: Drawable,
                        model: Any,
                        target: Target<Drawable>?,
                        dataSource: DataSource,
                        isFirstResource: Boolean
                    ): Boolean {
                        if (media.format == ExerciseMediaLoader.MediaFormat.ANIMATED_WEBP &&
                            resource !is Animatable &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                        ) {
                            promoteAnimatedWebpViaImageDecoder(
                                fragment, context, media, imageView, progressBar, showVectorFallback
                            )
                            return true
                        }
                        progressBar.visibility = View.GONE
                        if (resource is Animatable) {
                            resource.start()
                        }
                        return false
                    }
                })
                .into(imageView)
        }

        private fun promoteAnimatedWebpViaImageDecoder(
            fragment: Fragment,
            context: Context,
            media: ExerciseMediaLoader.ResolvedMedia,
            imageView: ImageView,
            progressBar: ProgressBar,
            showVectorFallback: Runnable
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                progressBar.visibility = View.GONE
                return
            }
            val appContext = context.applicationContext
            val mainHandler = Handler(Looper.getMainLooper())
            AppDatabase.databaseWriteExecutor.execute {
                try {
                    val src = ImageDecoder.createSource(appContext.assets, media.assetRelativePath)
                    val drawable = ImageDecoder.decodeDrawable(src) { decoder, _, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
                    }
                    mainHandler.post {
                        if (!fragment.isAdded || fragment.view == null) return@post
                        progressBar.visibility = View.GONE
                        imageView.setImageDrawable(drawable)
                        if (drawable is AnimatedImageDrawable) {
                            drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                            drawable.start()
                        }
                    }
                } catch (_: Exception) {
                    mainHandler.post(showVectorFallback)
                }
            }
        }
    }
}
