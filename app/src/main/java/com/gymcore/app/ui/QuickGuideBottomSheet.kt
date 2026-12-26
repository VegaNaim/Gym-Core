package com.gymcore.app.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.UiHelper
import kotlin.math.roundToInt

/**
 * 4-step swipeable quick guide shown once on first app launch
 * and reopenable anytime from the discreet help button in Entrenar.
 */
class QuickGuideBottomSheet : BottomSheetDialogFragment() {

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.setOnShowListener { DialogInsetsHelper.configureBottomSheet(dialog, view) }
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        markSeen(context)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_bottom_sheet_rounded)
            setPadding(dp(20), dp(12), dp(20), dp(22))
        }

        val handle = View(context).apply {
            background = ContextCompat.getDrawable(context, R.drawable.bg_drag_handle)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, 0, 0, dp(16))
            }
        }
        root.addView(handle)

        val tvHeader = TextView(context).apply {
            setText(R.string.quick_guide_title)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        root.addView(tvHeader)

        val pager = ViewPager2(context).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(210)).apply {
                setMargins(0, dp(12), 0, dp(12))
            }
            adapter = GuidePagerAdapter()
        }
        root.addView(pager)

        val dotsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(16)) }
        }

        val dots = Array(STEP_TITLE_RES.size) {
            View(context).apply {
                background = ContextCompat.getDrawable(context, R.drawable.bg_drag_handle)
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(5)).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
            }.also { dotsRow.addView(it) }
        }
        root.addView(dotsRow)

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val btnSkip = MaterialButton(
            context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            isAllCaps = false
            setText(R.string.quick_guide_skip)
            textSize = 13.5f
            cornerRadius = dp(14)
            setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(1)
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                setMargins(0, 0, dp(6), 0)
            }
        }

        val btnNext = MaterialButton(context).apply {
            isAllCaps = false
            setText(R.string.quick_guide_next)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            cornerRadius = dp(14)
            backgroundTintList = ContextCompat.getColorStateList(context, R.color.pastel_blue)
            setTextColor(ContextCompat.getColor(context, R.color.bg_dark))
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.35f).apply {
                setMargins(dp(6), 0, 0, 0)
            }
        }

        val syncIndicator = {
            val pos = pager.currentItem
            for (i in dots.indices) {
                val active = i == pos
                dots[i].alpha = if (active) 1f else 0.3f
                dots[i].backgroundTintList = ContextCompat.getColorStateList(
                    context,
                    if (active) R.color.accent_workout else R.color.text_muted
                )
            }
            btnNext.setText(if (pos == dots.size - 1) R.string.quick_guide_done else R.string.quick_guide_next)
        }

        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                HapticFeedbackHelper.chipSelected(context)
                syncIndicator()
            }
        })
        syncIndicator()

        btnSkip.setOnClickListener {
            UiHelper.vibrateClick(context)
            dismiss()
        }
        btnNext.setOnClickListener {
            val current = pager.currentItem
            if (current < dots.size - 1) {
                HapticFeedbackHelper.chipSelected(context)
                pager.setCurrentItem(current + 1, true)
            } else {
                HapticFeedbackHelper.primaryAction(context)
                dismiss()
            }
        }

        actions.addView(btnSkip)
        actions.addView(btnNext)
        root.addView(actions)
        return root
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private inner class GuidePagerAdapter : RecyclerView.Adapter<GuidePagerAdapter.SlideVH>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SlideVH {
            val ctx = parent.context
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(18), dp(18), dp(18), dp(18))
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val badge = TextView(ctx).apply {
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                fontFeatureSettings = "tnum"
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_workout))
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(10))
            }
            val title = TextView(ctx).apply {
                textSize = 17.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(10))
            }
            val desc = TextView(ctx).apply {
                textSize = 13.5f
                setLineSpacing(0f, 1.18f)
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                gravity = Gravity.CENTER
            }
            card.addView(badge)
            card.addView(title)
            card.addView(desc)
            return SlideVH(card, badge, title, desc)
        }

        override fun onBindViewHolder(holder: SlideVH, position: Int) {
            holder.badge.setText(STEP_BADGE_RES[position])
            holder.title.setText(STEP_TITLE_RES[position])
            holder.desc.setText(STEP_DESC_RES[position])
        }

        override fun getItemCount(): Int = STEP_TITLE_RES.size

        inner class SlideVH(
            itemView: View,
            val badge: TextView,
            val title: TextView,
            val desc: TextView
        ) : RecyclerView.ViewHolder(itemView)
    }

    companion object {
        private const val PREFS_NAME = "gymcore_quick_guide_prefs"
        private const val KEY_HAS_SEEN = "has_seen_quick_guide_v1"

        private val STEP_TITLE_RES = intArrayOf(
            R.string.quick_guide_step1_title,
            R.string.quick_guide_step2_title,
            R.string.quick_guide_step3_title,
            R.string.quick_guide_step4_title
        )
        private val STEP_DESC_RES = intArrayOf(
            R.string.quick_guide_step1_desc,
            R.string.quick_guide_step2_desc,
            R.string.quick_guide_step3_desc,
            R.string.quick_guide_step4_desc
        )
        private val STEP_BADGE_RES = intArrayOf(
            R.string.quick_guide_badge_1,
            R.string.quick_guide_badge_2,
            R.string.quick_guide_badge_3,
            R.string.quick_guide_badge_4
        )

        @JvmStatic
        fun newInstance(): QuickGuideBottomSheet = QuickGuideBottomSheet()

        @JvmStatic
        fun shouldShowFirstTime(context: Context): Boolean =
            !context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_HAS_SEEN, false)

        @JvmStatic
        fun markSeen(context: Context) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HAS_SEEN, true)
                .apply()
        }
    }
}
