package com.gymcore.app.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.airbnb.lottie.LottieAnimationView
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.ui.view.ExerciseVectorMotionView
import com.gymcore.app.ui.view.ZoomableFrameLayout
import com.gymcore.app.util.ExerciseCatalogMatcher
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.UiHelper

/**
 * Fullscreen pinch-to-zoom viewer for exercise demonstrations.
 */
class ExerciseFullscreenDialogFragment : DialogFragment() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_FRAME, R.style.Theme_GymCore)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.dialog_exercise_fullscreen, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val context = requireContext()
        view.findViewById<View>(R.id.rootExerciseFullscreen)?.let { root ->
            val baseL = root.paddingLeft
            val baseT = root.paddingTop
            val baseR = root.paddingRight
            val baseB = root.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(root) { v, windowInsets ->
                val bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                v.setPadding(baseL + bars.left, baseT + bars.top, baseR + bars.right, baseB + bars.bottom)
                windowInsets
            }
            ViewCompat.requestApplyInsets(root)
        }

        val args = arguments
        val title = args?.getString(ARG_TITLE, "") ?: ""
        val subtitle = args?.getString(ARG_SUBTITLE, "") ?: ""
        val queryName = args?.getString(ARG_EXERCISE_QUERY, "") ?: ""
        val movementName = args?.getString(ARG_MOVEMENT_NAME, "") ?: ""

        val tvTitle = view.findViewById<TextView>(R.id.tvFullscreenTitle)
        val tvSubtitle = view.findViewById<TextView>(R.id.tvFullscreenSubtitle)
        val btnResetZoom = view.findViewById<MaterialButton>(R.id.btnFullscreenResetZoom)
        val btnClose = view.findViewById<MaterialButton>(R.id.btnFullscreenClose)
        val zoomContainer = view.findViewById<ZoomableFrameLayout>(R.id.zoomExerciseContainer)
        val motionView = view.findViewById<ExerciseVectorMotionView>(R.id.viewFullscreenVectorMotion)
        val lottieView = view.findViewById<LottieAnimationView>(R.id.lottieFullscreenMedia)
        val ivAnimated = view.findViewById<ImageView>(R.id.ivFullscreenAnimatedMedia)
        val progressBar = view.findViewById<ProgressBar>(R.id.progressFullscreenMedia)

        lottieView?.cancelAnimation()
        lottieView?.visibility = View.GONE
        ivAnimated?.visibility = View.GONE
        progressBar?.visibility = View.GONE

        tvTitle.text = title
        if (subtitle.isEmpty()) {
            tvSubtitle.visibility = View.GONE
        } else {
            tvSubtitle.text = subtitle
            tvSubtitle.visibility = View.VISIBLE
        }

        val guide = ExerciseCatalogMatcher.findBestMatch(context, queryName)
        val movementType = ExerciseVectorMotionView.MovementType.fromMotionTypeOrFallback(
            movementName, guide?.animationAsset
        )

        ExerciseGuideBottomSheet.bindVectorMotion(context, movementType, motionView)

        UiHelper.attachPressAnimation(btnResetZoom, btnClose)
        btnResetZoom.setOnClickListener {
            UiHelper.vibrateClick(context)
            zoomContainer.resetZoom()
        }
        btnClose.setOnClickListener {
            UiHelper.vibrateClick(context)
            dismiss()
        }
        HapticFeedbackHelper.enableGlobalTouchHaptics(view)
    }

    companion object {
        private const val ARG_TITLE = "arg_title"
        private const val ARG_SUBTITLE = "arg_subtitle"
        private const val ARG_EXERCISE_QUERY = "arg_exercise_query"
        private const val ARG_MOVEMENT_NAME = "arg_movement_name"

        @JvmStatic
        fun newInstance(
            title: String,
            subtitle: String,
            exerciseQuery: String,
            movementTypeName: String
        ): ExerciseFullscreenDialogFragment = ExerciseFullscreenDialogFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_TITLE, title)
                putString(ARG_SUBTITLE, subtitle)
                putString(ARG_EXERCISE_QUERY, exerciseQuery)
                putString(ARG_MOVEMENT_NAME, movementTypeName)
            }
        }
    }
}
