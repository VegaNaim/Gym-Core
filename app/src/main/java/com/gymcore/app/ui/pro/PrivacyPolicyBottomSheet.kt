package com.gymcore.app.ui.pro

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.R
import com.gymcore.app.utils.GymBottomSheetHelper

/**
 * Formal, structured Privacy Policy bottom sheet rendered in Jetpack Compose
 * with native drag-handle header and single-swipe dismissal via [GymBottomSheetHelper].
 */
class PrivacyPolicyBottomSheet : BottomSheetDialogFragment() {

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val composeView = PrivacyPolicyComposeHost.createComposeView(
            requireContext(),
            object : PrivacyPolicyActions {
                override fun onClose() {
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

    companion object {
        @JvmStatic
        fun newInstance(): PrivacyPolicyBottomSheet = PrivacyPolicyBottomSheet()
    }
}
