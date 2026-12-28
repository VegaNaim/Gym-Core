package com.gymcore.app

import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.firebase.auth.FirebaseAuth
import com.gymcore.app.billing.EntitlementsManager
import com.gymcore.app.data.repository.FirebaseSyncManager
import com.gymcore.app.service.RestTimerService
import com.gymcore.app.share.ShareLinkCodec
import com.gymcore.app.ui.MainPagerAdapter
import com.gymcore.app.ui.QuickGuideBottomSheet
import com.gymcore.app.ui.SharePreviewBottomSheet
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore
import com.gymcore.app.utils.BottomNavigationHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private var syncManager: FirebaseSyncManager? = null
    private var viewPagerMain: ViewPager2? = null
    private var layoutActiveWorkoutMiniBar: View? = null
    private var viewMiniBarAccent: View? = null
    private var tvMiniBarTitle: TextView? = null
    private var tvMiniBarSubtitle: TextView? = null
    private var btnMiniBarPauseResume: MaterialButton? = null
    private var restTimerService: RestTimerService? = null
    private var restTimerBound = false
    private var liveRestRemainingMillis = 0L
    private var liveRestActive = false

    private val restTimerListener = RestTimerService.Listener { state ->
        liveRestActive = state.active || state.paused
        liveRestRemainingMillis = state.remainingMillis
        refreshActiveWorkoutMiniBarInternal()
    }

    private val workoutNotificationListener = RestTimerService.WorkoutDraftListener {
        refreshActiveWorkoutMiniBar()
    }

    private val restTimerConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val lb = binder as RestTimerService.LocalBinder
            restTimerService = lb.service
            restTimerService?.addListener(restTimerListener)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            restTimerService = null
            liveRestActive = false
            liveRestRemainingMillis = 0L
        }
    }

    private val miniBarHandler = Handler(Looper.getMainLooper())
    private val miniBarTickRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) {
                return
            }
            val shouldContinue = refreshActiveWorkoutMiniBarInternal()
            if (shouldContinue) {
                miniBarHandler.postDelayed(this, MINIBAR_TICK_INTERVAL_MS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootMain))

        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            val intent = Intent(this, AuthActivity::class.java)
            val pendingLink = extractIncomingShareString(getIntent())
            if (pendingLink != null) {
                intent.putExtra(EXTRA_PENDING_SHARE_LINK, pendingLink)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            startActivity(intent)
            finish()
            return
        }
        syncManager = FirebaseSyncManager.getInstance(this, user.uid).also {
            it.refreshRemoteEntitlement()
        }

        val initialTab = savedInstanceState?.getInt(STATE_SELECTED_TAB, 0) ?: 0

        val pager = findViewById<ViewPager2>(R.id.viewPagerMain)
        viewPagerMain = pager
        val bottomNavigation = findViewById<BottomNavigationView>(R.id.bottomNavigation)
        pager.adapter = MainPagerAdapter(this)
        BottomNavigationHelper.bindWithViewPager(bottomNavigation, pager, initialTab)

        setupActiveWorkoutMiniBar()

        if (savedInstanceState == null && QuickGuideBottomSheet.shouldShowFirstTime(this)) {
            QuickGuideBottomSheet.newInstance()
                .show(supportFragmentManager, "quick_guide_first_launch")
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val currentPager = viewPagerMain
                if (currentPager != null && currentPager.currentItem != 0) {
                    currentPager.setCurrentItem(0, true)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        handleIncomingShareIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        val raw = extractIncomingShareString(intent)
        if (raw.isNullOrEmpty()) {
            return
        }
        intent?.data = null
        intent?.removeExtra(EXTRA_PENDING_SHARE_LINK)
        openSharedLink(raw)
    }

    fun openSharedLink(rawLinkOrText: String) {
        if (isFinishing || isDestroyed) {
            return
        }
        if (ShareLinkCodec.extractPayloadToken(rawLinkOrText) == null) {
            UiHelper.showToast(this, getString(R.string.share_import_invalid_link))
            return
        }
        SharePreviewBottomSheet.newInstance(rawLinkOrText)
            .show(supportFragmentManager, "share_preview_sheet")
    }

    fun showImportLinkDialog() {
        val density = resources.displayMetrics.density
        val padH = (20 * density).roundToInt()
        val padV = (12 * density).roundToInt()
        val inPad = (12 * density).roundToInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV / 2)
        }

        val primaryTextColor = ContextCompat.getColor(this@MainActivity, R.color.text_primary)
        val (themeRes, accentRes, cursorRes) = when (viewPagerMain?.currentItem ?: 0) {
            1 -> Triple(R.style.ThemeOverlay_GymCore_NutritionInputs, R.color.accent_nutrition, R.drawable.cursor_nutrition)
            2 -> Triple(R.style.ThemeOverlay_GymCore_AnalyticsInputs, R.color.accent_analytics, R.drawable.cursor_analytics)
            3 -> Triple(R.style.ThemeOverlay_GymCore_ProInputs, R.color.accent_pro, R.drawable.cursor_pro)
            else -> Triple(R.style.ThemeOverlay_GymCore_WorkoutInputs, R.color.accent_workout, R.drawable.cursor_workout)
        }
        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(this, themeRes)
        val etLink = EditText(themedCtx).apply {
            setHint(R.string.share_import_dialog_hint)
            minLines = 2
            maxLines = 4
            setTextColor(primaryTextColor)
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_input_rounded)
            setPadding(inPad, inPad, inPad, inPad)
            UiHelper.applyModuleEditTextTint(this, accentRes, cursorRes)
        }

        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val primaryClip = if (clipboard != null && clipboard.hasPrimaryClip()) clipboard.primaryClip else null
        if (primaryClip != null && primaryClip.itemCount > 0) {
            val clip = primaryClip.getItemAt(0).coerceToText(this)
            if (clip != null && ShareLinkCodec.extractPayloadToken(clip.toString()) != null) {
                etLink.setText(clip.toString())
                etLink.setSelection(etLink.length())
            }
        }

        container.addView(
            etLink,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.share_import_dialog_title)
            .setView(container)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.share_import_dialog_cta) { _, _ ->
                openSharedLink(etLink.text.toString().trim())
            }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(primaryTextColor)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(primaryTextColor)
        }
        dialog.show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        viewPagerMain?.let { outState.putInt(STATE_SELECTED_TAB, it.currentItem) }
    }

    fun navigateToTab(tabIndex: Int) {
        val pager = viewPagerMain
        if (pager != null && tabIndex in 0 until 4) {
            pager.setCurrentItem(tabIndex, true)
        }
    }

    fun signOut() {
        miniBarHandler.removeCallbacks(miniBarTickRunnable)
        syncManager?.pauseSync()
        EntitlementsManager.clearRemoteProOverride(this)
        FirebaseAuth.getInstance().signOut()
        val intent = Intent(this, AuthActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        val options = ActivityOptionsCompat.makeCustomAnimation(
            this, R.anim.fade_in, R.anim.fade_out
        )
        startActivity(intent, options.toBundle())
        finish()
    }

    private fun setupActiveWorkoutMiniBar() {
        layoutActiveWorkoutMiniBar = findViewById(R.id.layoutActiveWorkoutMiniBar)
        viewMiniBarAccent = findViewById(R.id.viewMiniBarAccent)
        tvMiniBarTitle = findViewById(R.id.tvMiniBarTitle)
        tvMiniBarSubtitle = findViewById(R.id.tvMiniBarSubtitle)
        btnMiniBarPauseResume = findViewById(R.id.btnMiniBarPauseResume)

        layoutActiveWorkoutMiniBar?.setOnClickListener {
            UiHelper.vibrateClick(this)
            resumeActiveWorkoutFromMiniBar()
        }
        btnMiniBarPauseResume?.let { btn ->
            UiHelper.attachPressAnimation(btn)
            btn.setText(R.string.minibar_resume)
            btn.setOnClickListener {
                UiHelper.vibrateClick(this)
                resumeActiveWorkoutFromMiniBar()
            }
        }
    }

    fun refreshActiveWorkoutMiniBar() {
        miniBarHandler.removeCallbacks(miniBarTickRunnable)
        val shouldTick = refreshActiveWorkoutMiniBarInternal()
        if (shouldTick) {
            miniBarHandler.postDelayed(miniBarTickRunnable, MINIBAR_TICK_INTERVAL_MS)
        }
    }

    private fun refreshActiveWorkoutMiniBarInternal(): Boolean {
        val miniBar = layoutActiveWorkoutMiniBar ?: return false
        val rawDraft = ActiveWorkoutDraftStore.load(this)
        if (rawDraft == null) {
            miniBar.visibility = View.GONE
            return false
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val draft = ActiveWorkoutDraftStore.reanchorIfRebooted(rawDraft, nowElapsed, nowWall)
        if (draft !== rawDraft) {
            ActiveWorkoutDraftStore.save(this, draft)
        }

        miniBar.visibility = View.VISIBLE
        val title = draft.sessionName.ifEmpty { getString(R.string.workout_default_session) }
        tvMiniBarTitle?.text = title

        val elapsedSeconds = ActiveWorkoutDraftStore.computeElapsedSeconds(draft, nowElapsed, nowWall)
        val timeText = UnitConverter.formatDuration(elapsedSeconds)
        var restSuffix = ""
        if (liveRestActive && liveRestRemainingMillis > 0L) {
            val totalSec = (liveRestRemainingMillis + 999L) / 1000L
            val restMmSs = String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L)
            restSuffix = " " + getString(R.string.minibar_rest_inline, restMmSs)
        }

        if (draft.paused) {
            tvMiniBarSubtitle?.text = "$timeText · ${getString(R.string.minibar_paused_label)}$restSuffix"
            tvMiniBarSubtitle?.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            viewMiniBarAccent?.setBackgroundColor(ContextCompat.getColor(this, R.color.text_muted))
            btnMiniBarPauseResume?.setText(R.string.minibar_resume)
            return liveRestActive && liveRestRemainingMillis > 0L
        }

        tvMiniBarSubtitle?.text = timeText + restSuffix
        tvMiniBarSubtitle?.setTextColor(ContextCompat.getColor(this, R.color.accent_workout))
        viewMiniBarAccent?.setBackgroundColor(ContextCompat.getColor(this, R.color.accent_workout))
        btnMiniBarPauseResume?.setText(R.string.minibar_resume)
        return true
    }

    private fun resumeActiveWorkoutFromMiniBar() {
        val draft = ActiveWorkoutDraftStore.load(this)
        if (draft == null) {
            refreshActiveWorkoutMiniBar()
            return
        }
        val intent = Intent(this, WorkoutActivity::class.java).apply {
            putExtra(WorkoutActivity.EXTRA_SESSION_ID, draft.sessionId)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val options = ActivityOptionsCompat.makeCustomAnimation(
            this, R.anim.slide_in_right, R.anim.slide_out_left
        )
        startActivity(intent, options.toBundle())
    }

    override fun onResume() {
        super.onResume()
        refreshActiveWorkoutMiniBar()
        if (ActiveWorkoutDraftStore.load(this) != null) {
            RestTimerService.syncWorkoutNotification(this)
        }
        syncManager?.let { manager ->
            manager.resumeSync()
            manager.syncAll { error ->
                if (error != null && !isFinishing) {
                    UiHelper.showToast(
                        this,
                        getString(R.string.sync_error_toast),
                        Toast.LENGTH_LONG
                    )
                }
            }
        }
    }

    override fun onPause() {
        miniBarHandler.removeCallbacks(miniBarTickRunnable)
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        RestTimerService.addWorkoutDraftListener(workoutNotificationListener)
        if (!restTimerBound) {
            restTimerBound = bindService(
                Intent(this, RestTimerService::class.java),
                restTimerConnection,
                Context.BIND_AUTO_CREATE
            )
        }
    }

    override fun onStop() {
        RestTimerService.removeWorkoutDraftListener(workoutNotificationListener)
        if (restTimerBound) {
            restTimerService?.removeListener(restTimerListener)
            unbindService(restTimerConnection)
            restTimerBound = false
            restTimerService = null
        }
        super.onStop()
    }

    override fun onDestroy() {
        miniBarHandler.removeCallbacks(miniBarTickRunnable)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PENDING_SHARE_LINK = "extra_pending_share_link"
        private const val STATE_SELECTED_TAB = "selected_tab_index"
        private const val MINIBAR_TICK_INTERVAL_MS = 500L

        private fun extractIncomingShareString(intent: Intent?): String? {
            if (intent == null) return null
            val data = intent.data
            if (data != null) {
                val uriStr = data.toString()
                if (ShareLinkCodec.extractPayloadToken(uriStr) != null) {
                    return uriStr
                }
            }
            val extra = intent.getStringExtra(EXTRA_PENDING_SHARE_LINK)
            if (extra != null && ShareLinkCodec.extractPayloadToken(extra) != null) {
                return extra
            }
            return null
        }
    }
}
