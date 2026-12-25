package com.gymcore.app;

import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.content.ContextCompat;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.gymcore.app.data.repository.FirebaseSyncManager;
import com.gymcore.app.share.ShareLinkCodec;
import com.gymcore.app.ui.MainPagerAdapter;
import com.gymcore.app.ui.SharePreviewBottomSheet;
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore;
import com.gymcore.app.utils.BottomNavigationHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

public class MainActivity extends AppCompatActivity {

    public static final String EXTRA_PENDING_SHARE_LINK = "extra_pending_share_link";
    private static final String STATE_SELECTED_TAB = "selected_tab_index";
    private static final long MINIBAR_TICK_INTERVAL_MS = 500L;

    private FirebaseSyncManager syncManager;
    private ViewPager2 viewPagerMain;
    private View layoutActiveWorkoutMiniBar;
    private View viewMiniBarAccent;
    private TextView tvMiniBarTitle;
    private TextView tvMiniBarSubtitle;
    private MaterialButton btnMiniBarPauseResume;
    private com.gymcore.app.service.RestTimerService restTimerService;
    private boolean restTimerBound = false;
    private long liveRestRemainingMillis = 0L;
    private boolean liveRestActive = false;
    private final com.gymcore.app.service.RestTimerService.Listener restTimerListener = state -> {
        liveRestActive = state.active || state.paused;
        liveRestRemainingMillis = state.remainingMillis;
        refreshActiveWorkoutMiniBarInternal();
    };
    private final com.gymcore.app.service.RestTimerService.WorkoutDraftListener workoutNotificationListener =
            updatedDraft -> refreshActiveWorkoutMiniBar();
    private final android.content.ServiceConnection restTimerConnection =
            new android.content.ServiceConnection() {
                @Override
                public void onServiceConnected(android.content.ComponentName name,
                                               android.os.IBinder binder) {
                    com.gymcore.app.service.RestTimerService.LocalBinder lb =
                            (com.gymcore.app.service.RestTimerService.LocalBinder) binder;
                    restTimerService = lb.getService();
                    restTimerService.addListener(restTimerListener);
                }

                @Override
                public void onServiceDisconnected(android.content.ComponentName name) {
                    restTimerService = null;
                    liveRestActive = false;
                    liveRestRemainingMillis = 0L;
                }
            };
    private final Handler miniBarHandler = new Handler(Looper.getMainLooper());
    private final Runnable miniBarTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            boolean shouldContinue = refreshActiveWorkoutMiniBarInternal();
            if (shouldContinue) {
                miniBarHandler.postDelayed(this, MINIBAR_TICK_INTERVAL_MS);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootMain));

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Intent intent = new Intent(this, AuthActivity.class);
            String pendingLink = extractIncomingShareString(getIntent());
            if (pendingLink != null) {
                intent.putExtra(EXTRA_PENDING_SHARE_LINK, pendingLink);
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        syncManager = FirebaseSyncManager.getInstance(this, user.getUid());

        int initialTab = savedInstanceState != null
                ? savedInstanceState.getInt(STATE_SELECTED_TAB, 0)
                : 0;

        viewPagerMain = findViewById(R.id.viewPagerMain);
        BottomNavigationView bottomNavigation = findViewById(R.id.bottomNavigation);
        viewPagerMain.setAdapter(new MainPagerAdapter(this));
        BottomNavigationHelper.bindWithViewPager(bottomNavigation, viewPagerMain, initialTab);

        setupActiveWorkoutMiniBar();

        if (savedInstanceState == null
                && com.gymcore.app.ui.QuickGuideBottomSheet.shouldShowFirstTime(this)) {
            com.gymcore.app.ui.QuickGuideBottomSheet.newInstance()
                    .show(getSupportFragmentManager(), "quick_guide_first_launch");
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (viewPagerMain != null && viewPagerMain.getCurrentItem() != 0) {
                    viewPagerMain.setCurrentItem(0, true);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        handleIncomingShareIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingShareIntent(intent);
    }

    private void handleIncomingShareIntent(Intent intent) {
        String raw = extractIncomingShareString(intent);
        if (raw == null || raw.isEmpty()) {
            return;
        }
        if (intent != null) {
            intent.setData(null);
            intent.removeExtra(EXTRA_PENDING_SHARE_LINK);
        }
        openSharedLink(raw);
    }

    private static String extractIncomingShareString(Intent intent) {
        if (intent == null) {
            return null;
        }
        Uri data = intent.getData();
        if (data != null) {
            String uriStr = data.toString();
            if (ShareLinkCodec.extractPayloadToken(uriStr) != null) {
                return uriStr;
            }
        }
        String extra = intent.getStringExtra(EXTRA_PENDING_SHARE_LINK);
        if (extra != null && ShareLinkCodec.extractPayloadToken(extra) != null) {
            return extra;
        }
        return null;
    }

    public void openSharedLink(@NonNull String rawLinkOrText) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (ShareLinkCodec.extractPayloadToken(rawLinkOrText) == null) {
            UiHelper.showToast(this, getString(R.string.share_import_invalid_link));
            return;
        }
        SharePreviewBottomSheet.newInstance(rawLinkOrText)
                .show(getSupportFragmentManager(), "share_preview_sheet");
    }

    public void showImportLinkDialog() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int padH = Math.round(20 * getResources().getDisplayMetrics().density);
        int padV = Math.round(12 * getResources().getDisplayMetrics().density);
        container.setPadding(padH, padV, padH, padV / 2);

        EditText etLink = new EditText(this);
        etLink.setHint(R.string.share_import_dialog_hint);
        etLink.setMinLines(2);
        etLink.setMaxLines(4);
        etLink.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        etLink.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        etLink.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_input_rounded));
        int inPad = Math.round(12 * getResources().getDisplayMetrics().density);
        etLink.setPadding(inPad, inPad, inPad, inPad);

        // Pre-llena automáticamente si el portapapeles contiene un enlace válido de Gym Core
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null && clipboard.hasPrimaryClip() && clipboard.getPrimaryClip() != null
                && clipboard.getPrimaryClip().getItemCount() > 0) {
            CharSequence clip = clipboard.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (clip != null && ShareLinkCodec.extractPayloadToken(clip.toString()) != null) {
                etLink.setText(clip.toString());
                etLink.setSelection(etLink.length());
            }
        }

        container.addView(etLink, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle(R.string.share_import_dialog_title)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.share_import_dialog_cta, (d, w) -> {
                    String entered = etLink.getText().toString().trim();
                    openSharedLink(entered);
                })
                .show();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (viewPagerMain != null) {
            outState.putInt(STATE_SELECTED_TAB, viewPagerMain.getCurrentItem());
        }
    }

    public void navigateToTab(int tabIndex) {
        if (viewPagerMain != null && tabIndex >= 0 && tabIndex < 4) {
            viewPagerMain.setCurrentItem(tabIndex, true);
        }
    }

    public void signOut() {
        miniBarHandler.removeCallbacks(miniBarTickRunnable);
        if (syncManager != null) {
            syncManager.pauseSync();
        }
        FirebaseAuth.getInstance().signOut();
        Intent intent = new Intent(this, AuthActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(
                this, R.anim.fade_in, R.anim.fade_out);
        startActivity(intent, options.toBundle());
        finish();
    }

    private void setupActiveWorkoutMiniBar() {
        layoutActiveWorkoutMiniBar = findViewById(R.id.layoutActiveWorkoutMiniBar);
        viewMiniBarAccent = findViewById(R.id.viewMiniBarAccent);
        tvMiniBarTitle = findViewById(R.id.tvMiniBarTitle);
        tvMiniBarSubtitle = findViewById(R.id.tvMiniBarSubtitle);
        btnMiniBarPauseResume = findViewById(R.id.btnMiniBarPauseResume);

        if (layoutActiveWorkoutMiniBar != null) {
            layoutActiveWorkoutMiniBar.setOnClickListener(v -> {
                UiHelper.vibrateClick(this);
                resumeActiveWorkoutFromMiniBar();
            });
        }
        if (btnMiniBarPauseResume != null) {
            UiHelper.attachPressAnimation(btnMiniBarPauseResume);
            btnMiniBarPauseResume.setText(R.string.minibar_resume);
            btnMiniBarPauseResume.setOnClickListener(v -> {
                UiHelper.vibrateClick(this);
                resumeActiveWorkoutFromMiniBar();
            });
        }
    }

    public void refreshActiveWorkoutMiniBar() {
        miniBarHandler.removeCallbacks(miniBarTickRunnable);
        boolean shouldTick = refreshActiveWorkoutMiniBarInternal();
        if (shouldTick) {
            miniBarHandler.postDelayed(miniBarTickRunnable, MINIBAR_TICK_INTERVAL_MS);
        }
    }

    private boolean refreshActiveWorkoutMiniBarInternal() {
        if (layoutActiveWorkoutMiniBar == null) {
            return false;
        }
        ActiveWorkoutDraftStore.ActiveWorkoutDraft rawDraft = ActiveWorkoutDraftStore.load(this);
        if (rawDraft == null) {
            layoutActiveWorkoutMiniBar.setVisibility(View.GONE);
            return false;
        }
        long nowElapsed = SystemClock.elapsedRealtime();
        long nowWall = System.currentTimeMillis();
        ActiveWorkoutDraftStore.ActiveWorkoutDraft draft =
                ActiveWorkoutDraftStore.reanchorIfRebooted(rawDraft, nowElapsed, nowWall);
        if (draft != rawDraft) {
            ActiveWorkoutDraftStore.save(this, draft);
        }

        layoutActiveWorkoutMiniBar.setVisibility(View.VISIBLE);
        String title = draft.sessionName.isEmpty()
                ? getString(R.string.workout_default_session) : draft.sessionName;
        if (tvMiniBarTitle != null) {
            tvMiniBarTitle.setText(title);
        }

        long elapsedSeconds = ActiveWorkoutDraftStore.computeElapsedSeconds(draft, nowElapsed, nowWall);
        String timeText = UnitConverter.formatDuration(elapsedSeconds);
        String restSuffix = "";
        if (liveRestActive && liveRestRemainingMillis > 0L) {
            long totalSec = (liveRestRemainingMillis + 999L) / 1000L;
            String restMmSs = String.format(java.util.Locale.US, "%02d:%02d",
                    totalSec / 60L, totalSec % 60L);
            restSuffix = " " + getString(R.string.minibar_rest_inline, restMmSs);
        }

        if (draft.paused) {
            if (tvMiniBarSubtitle != null) {
                tvMiniBarSubtitle.setText(timeText + " · "
                        + getString(R.string.minibar_paused_label) + restSuffix);
                tvMiniBarSubtitle.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            }
            if (viewMiniBarAccent != null) {
                viewMiniBarAccent.setBackgroundColor(ContextCompat.getColor(this, R.color.text_muted));
            }
            if (btnMiniBarPauseResume != null) {
                btnMiniBarPauseResume.setText(R.string.minibar_resume);
            }
            return liveRestActive && liveRestRemainingMillis > 0L;
        }

        if (tvMiniBarSubtitle != null) {
            tvMiniBarSubtitle.setText(timeText + restSuffix);
            tvMiniBarSubtitle.setTextColor(ContextCompat.getColor(this, R.color.accent_workout));
        }
        if (viewMiniBarAccent != null) {
            viewMiniBarAccent.setBackgroundColor(ContextCompat.getColor(this, R.color.accent_workout));
        }
        if (btnMiniBarPauseResume != null) {
            btnMiniBarPauseResume.setText(R.string.minibar_resume);
        }
        return true;
    }

    private void resumeActiveWorkoutFromMiniBar() {
        ActiveWorkoutDraftStore.ActiveWorkoutDraft draft = ActiveWorkoutDraftStore.load(this);
        if (draft == null) {
            refreshActiveWorkoutMiniBar();
            return;
        }
        Intent intent = new Intent(this, WorkoutActivity.class);
        intent.putExtra(WorkoutActivity.EXTRA_SESSION_ID, draft.sessionId);
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(
                this, R.anim.slide_in_right, R.anim.slide_out_left);
        startActivity(intent, options.toBundle());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshActiveWorkoutMiniBar();
        if (ActiveWorkoutDraftStore.load(this) != null) {
            com.gymcore.app.service.RestTimerService.syncWorkoutNotification(this);
        }
        if (syncManager != null) {
            syncManager.resumeSync();
            syncManager.syncAll(error -> {
                if (error != null && !isFinishing()) {
                    UiHelper.showToast(this,
                            getString(R.string.sync_error_toast),
                            android.widget.Toast.LENGTH_LONG);
                }
            });
        }
    }

    @Override
    protected void onPause() {
        miniBarHandler.removeCallbacks(miniBarTickRunnable);
        super.onPause();
    }

    @Override
    protected void onStart() {
        super.onStart();
        com.gymcore.app.service.RestTimerService.addWorkoutDraftListener(workoutNotificationListener);
        if (!restTimerBound) {
            restTimerBound = bindService(
                    new Intent(this, com.gymcore.app.service.RestTimerService.class),
                    restTimerConnection,
                    Context.BIND_AUTO_CREATE
            );
        }
    }

    @Override
    protected void onStop() {
        com.gymcore.app.service.RestTimerService.removeWorkoutDraftListener(workoutNotificationListener);
        if (restTimerBound) {
            if (restTimerService != null) {
                restTimerService.removeListener(restTimerListener);
            }
            unbindService(restTimerConnection);
            restTimerBound = false;
            restTimerService = null;
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        miniBarHandler.removeCallbacks(miniBarTickRunnable);
        super.onDestroy();
    }
}
