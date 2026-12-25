package com.gymcore.app.ui.pro;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.gymcore.app.R;
import com.gymcore.app.utils.GymBottomSheetHelper;

/**
 * Formal, structured Privacy Policy bottom sheet rendered in Jetpack Compose
 * with native drag-handle header and single-swipe dismissal via {@link GymBottomSheetHelper}.
 */
public class PrivacyPolicyBottomSheet extends BottomSheetDialogFragment {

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
        View composeView = PrivacyPolicyComposeHost.createComposeView(requireContext(), this::dismiss);
        return GymBottomSheetHelper.wrapComposeWithDragHandle(requireContext(), composeView);
    }

    @Override
    public void onStart() {
        super.onStart();
        GymBottomSheetHelper.configure(getDialog(), null);
    }
}
