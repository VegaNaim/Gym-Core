package com.gymcore.app.ui.pro

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymcore.app.R
import com.gymcore.app.ui.components.rememberGymHaptics
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents

@Immutable
private data class PrivacySectionUi(
    val titleRes: Int,
    val bodyRes: Int
)

interface PrivacyPolicyActions {
    fun onClose()
    fun onScrollAtTopChanged(atTop: Boolean) {}
}

object PrivacyPolicyComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        actions: PrivacyPolicyActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme(accentSelector = { it.pro }) {
                    PrivacyPolicySheet(actions = actions)
                }
            }
        }
    }
}

@Composable
fun PrivacyPolicySheet(
    actions: PrivacyPolicyActions,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val context = LocalContext.current
    val supportEmail = stringResource(R.string.support_email_address)
    val supportSubject = stringResource(R.string.support_email_subject)
    val haptics = rememberGymHaptics()
    val listState = rememberLazyListState()
    val nestedScrollInterop = rememberNestedScrollInteropConnection()

    val sections = remember {
        listOf(
            PrivacySectionUi(R.string.privacy_sec1_title, R.string.privacy_sec1_body),
            PrivacySectionUi(R.string.privacy_sec2_title, R.string.privacy_sec2_body),
            PrivacySectionUi(R.string.privacy_sec3_title, R.string.privacy_sec3_body),
            PrivacySectionUi(R.string.privacy_sec4_title, R.string.privacy_sec4_body),
            PrivacySectionUi(R.string.privacy_sec5_title, R.string.privacy_sec5_body),
            PrivacySectionUi(R.string.privacy_sec6_title, R.string.privacy_sec6_body),
            PrivacySectionUi(R.string.privacy_sec7_ai_licenses_title, R.string.privacy_sec7_ai_licenses_body)
        )
    }

    val isDarkSheet = colors.background.luminance() < 0.5f
    val sheetBg = if (isDarkSheet) Color(0xFF0C0C0E) else Color(0xFFFFFFFF)

    Surface(
        color = sheetBg,
        modifier = modifier
            .fillMaxWidth()
            .nestedScroll(nestedScrollInterop)
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Formal header (native drag handle lives above in GymBottomSheetHelper)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(accents.pro.copy(alpha = 0.14f))
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_privacy_shield),
                        contentDescription = null,
                        tint = accents.pro,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.privacy_policy_header_title),
                        style = GymCoreTextStyles.CardTitle.copy(fontSize = 18.sp),
                        color = colors.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.privacy_policy_last_updated),
                        style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 12.sp),
                        color = accents.textMuted
                    )
                }
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            // Scrollable formal sections
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .nestedScroll(nestedScrollInterop),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "intro") {
                    Text(
                        text = stringResource(R.string.privacy_policy_intro),
                        style = GymCoreTextStyles.BodyCompact.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp
                        ),
                        color = colors.onSurfaceVariant
                    )
                }

                items(items = sections, key = { it.titleRes }) { sec ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, accents.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(sec.titleRes),
                                style = GymCoreTextStyles.CardTitle.copy(
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = colors.onSurface
                            )
                            Text(
                                text = stringResource(sec.bodyRes),
                                style = GymCoreTextStyles.BodyCompact.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                ),
                                color = colors.onSurfaceVariant
                            )
                            if (sec.titleRes == R.string.privacy_sec6_title) {
                                Text(
                                    text = supportEmail,
                                    style = GymCoreTextStyles.BodyCompact.copy(
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textDecoration = TextDecoration.Underline
                                    ),
                                    color = accents.pro,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            val mailUri = Uri.parse(
                                                "mailto:$supportEmail?subject=${Uri.encode(supportSubject)}"
                                            )
                                            val intent = Intent(Intent.ACTION_SENDTO, mailUri)
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                com.gymcore.app.utils.UiHelper.showToast(context, supportEmail)
                                            }
                                        }
                                        .padding(vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            // Full-width bottom action button with haptics
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                Button(
                    onClick = haptics.wrap(actions::onClose),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.privacy_policy_close_btn),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Preview(name = "Privacy Light", showBackground = true)
@Composable
private fun PrivacyPolicyLightPreview() {
    GymCoreTheme(darkTheme = false) {
        PrivacyPolicySheet(actions = object : PrivacyPolicyActions { override fun onClose() {} })
    }
}

@Preview(name = "Privacy Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PrivacyPolicyDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        PrivacyPolicySheet(actions = object : PrivacyPolicyActions { override fun onClose() {} })
    }
}
