package com.gymcore.app.ui.pro;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.gymcore.app.R;
import com.gymcore.app.utils.DialogInsetsHelper;

/**
 * Formal, structured Privacy Policy bottom sheet rendered in Jetpack Compose
 * with interactive neon scrollbar, haptics, and safe top-only drag dismissal.
 */
public class PrivacyPolicyBottomSheet extends BottomSheetDialogFragment {

    private boolean lastDraggableState = true;

    public static PrivacyPolicyBottomSheet newInstance() {
        return new PrivacyPolicyBottomSheet();
    }

    @Override
    public int getTheme() {
        return R.style.ThemeOverlay_GymCore_BottomSheetDialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return PrivacyPolicyComposeHost.createComposeView(requireContext(), new PrivacyPolicyActions() {
            @Override
            public void onClose() {
                dismiss();
            }

            @Override
            public void onScrollAtTopChanged(boolean atTop) {
                updateSheetDraggable(atTop);
            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        DialogInsetsHelper.configureBottomSheet(getDialog(), null);
        if (getDialog() instanceof BottomSheetDialog) {
            View sheet = ((BottomSheetDialog) getDialog())
                    .findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setSkipCollapsed(true);
                behavior.setDraggable(lastDraggableState);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        }
    }

    private void updateSheetDraggable(boolean draggable) {
        if (lastDraggableState == draggable) return;
        lastDraggableState = draggable;
        if (getDialog() instanceof BottomSheetDialog) {
            View sheet = ((BottomSheetDialog) getDialog())
                    .findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                BottomSheetBehavior.from(sheet).setDraggable(draggable);
            }
        }
    }
}
