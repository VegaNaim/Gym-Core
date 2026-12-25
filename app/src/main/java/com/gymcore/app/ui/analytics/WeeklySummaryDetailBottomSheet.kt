package com.gymcore.app.ui.analytics

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.UiHelper
import kotlin.math.roundToInt

/**
 * Interactive bottom sheet displaying the complete ordered breakdown of the last-7-days
 * deterministic weekly summary (compared variables + exact missing data variables).
 */
class WeeklySummaryDetailBottomSheet : BottomSheetDialogFragment() {

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.bottom_sheet_weekly_summary_detail, container, false)

    override fun onStart() {
        super.onStart()
        val inner = view?.findViewById<View>(R.id.layoutWeeklyDetailInner)
        DialogInsetsHelper.configureBottomSheet(dialog, inner)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val context = requireContext()
        val args = arguments

        val title = args?.getString(ARG_TITLE, "") ?: ""
        val subtitle = args?.getString(ARG_SUBTITLE, "") ?: ""
        val emptyInsightsText = args?.getString(ARG_EMPTY_INSIGHTS, "") ?: ""
        val sessions = args?.getString(ARG_SESSIONS, "") ?: ""
        val weight = args?.getString(ARG_WEIGHT, "") ?: ""
        val insightTexts = args?.getStringArrayList(ARG_INSIGHT_TEXTS)
        val insightColors = args?.getIntArray(ARG_INSIGHT_COLORS)
        val missingItems = args?.getStringArrayList(ARG_MISSING_ITEMS)

        val tvTitle = view.findViewById<TextView?>(R.id.tvWeeklyDetailTitle)
        val tvSubtitle = view.findViewById<TextView?>(R.id.tvWeeklyDetailSubtitle)
        val tvSessions = view.findViewById<TextView>(R.id.tvWeeklyDetailSessions)
        val tvWeight = view.findViewById<TextView>(R.id.tvWeeklyDetailWeight)
        val layoutInsights = view.findViewById<LinearLayout>(R.id.layoutWeeklyDetailInsights)
        val layoutMissing = view.findViewById<LinearLayout>(R.id.layoutWeeklyDetailMissing)
        val btnClose = view.findViewById<MaterialButton>(R.id.btnCloseWeeklyDetail)

        if (tvTitle != null && title.isNotEmpty()) {
            tvTitle.text = title
        }
        if (tvSubtitle != null && subtitle.isNotEmpty()) {
            tvSubtitle.text = subtitle
        }
        tvSessions.text = sessions
        tvWeight.text = weight

        layoutInsights.removeAllViews()
        if (insightTexts.isNullOrEmpty()) {
            val fallbackText = emptyInsightsText.ifEmpty {
                getString(R.string.weekly_summary_detail_no_comparisons)
            }
            layoutInsights.addView(
                createDetailRow(context, fallbackText, R.color.text_muted, false)
            )
        } else {
            for (i in insightTexts.indices) {
                val colorRes = if (insightColors != null && i < insightColors.size) {
                    insightColors[i]
                } else {
                    R.color.text_primary
                }
                layoutInsights.addView(createDetailRow(context, insightTexts[i], colorRes, true))
            }
        }

        layoutMissing.removeAllViews()
        if (missingItems.isNullOrEmpty()) {
            layoutMissing.addView(
                createDetailRow(
                    context,
                    getString(R.string.weekly_summary_detail_all_complete),
                    R.color.positive_gain,
                    false
                )
            )
        } else {
            for (missing in missingItems) {
                layoutMissing.addView(createDetailRow(context, missing, R.color.text_secondary, true))
            }
        }

        UiHelper.attachPressAnimation(btnClose)
        btnClose.setOnClickListener {
            UiHelper.vibrateClick(context)
            dismiss()
        }
        HapticFeedbackHelper.enableGlobalTouchHaptics(view)
    }

    private fun createDetailRow(
        context: Context,
        text: String,
        colorRes: Int,
        withBullet: Boolean
    ): TextView {
        val padH = dp(12)
        val padV = dp(10)
        return TextView(context).apply {
            this.text = if (withBullet) "•  $text" else text
            setTextColor(ContextCompat.getColor(context, colorRes))
            textSize = 13f
            setLineSpacing(0f, 1.15f)
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(padH, padV, padH, padV)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(8))
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val ARG_TITLE = "arg_title"
        private const val ARG_SUBTITLE = "arg_subtitle"
        private const val ARG_EMPTY_INSIGHTS = "arg_empty_insights"
        private const val ARG_SESSIONS = "arg_sessions"
        private const val ARG_WEIGHT = "arg_weight"
        private const val ARG_INSIGHT_TEXTS = "arg_insight_texts"
        private const val ARG_INSIGHT_COLORS = "arg_insight_colors"
        private const val ARG_MISSING_ITEMS = "arg_missing_items"

        @JvmStatic
        fun newInstance(
            sessionsSummary: String,
            weightSummary: String,
            insightTexts: ArrayList<String>,
            insightColorRes: IntArray,
            missingItems: ArrayList<String>
        ): WeeklySummaryDetailBottomSheet = newInstance(
            "", "", "", sessionsSummary, weightSummary, insightTexts, insightColorRes, missingItems
        )

        @JvmStatic
        fun newInstance(
            title: String,
            subtitle: String,
            emptyInsightsText: String,
            sessionsSummary: String,
            weightSummary: String,
            insightTexts: ArrayList<String>,
            insightColorRes: IntArray,
            missingItems: ArrayList<String>
        ): WeeklySummaryDetailBottomSheet = WeeklySummaryDetailBottomSheet().apply {
            arguments = Bundle().apply {
                putString(ARG_TITLE, title)
                putString(ARG_SUBTITLE, subtitle)
                putString(ARG_EMPTY_INSIGHTS, emptyInsightsText)
                putString(ARG_SESSIONS, sessionsSummary)
                putString(ARG_WEIGHT, weightSummary)
                putStringArrayList(ARG_INSIGHT_TEXTS, insightTexts)
                putIntArray(ARG_INSIGHT_COLORS, insightColorRes)
                putStringArrayList(ARG_MISSING_ITEMS, missingItems)
            }
        }
    }
}
