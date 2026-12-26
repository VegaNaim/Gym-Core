package com.gymcore.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.export.ReportExportManager
import com.gymcore.app.models.AnalyticsData
import com.gymcore.app.models.NutritionGoals
import com.gymcore.app.share.ShareLinkCodec
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.ThemePreferences
import com.gymcore.app.utils.UiHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class ShareActionBottomSheet : BottomSheetDialogFragment() {

    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var payload: ShareLinkCodec.SharePayload
    private var routineId = -1L
    private var nutritionGoals: NutritionGoals? = null
    private var sessionVolumes: List<AnalyticsData.SessionVolume>? = null

    private lateinit var tvBusyStatus: TextView
    private lateinit var btnShareLink: MaterialButton
    private lateinit var btnCopyLink: MaterialButton
    private lateinit var btnExportPdf: MaterialButton
    private lateinit var btnDownloadPdf: MaterialButton
    private lateinit var btnExportExcel: MaterialButton
    private lateinit var btnDownloadExcel: MaterialButton

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.bottom_sheet_share_action, container, false)

    override fun onStart() {
        super.onStart()
        val inner = view?.findViewById<View>(R.id.layoutShareActionInner)
        DialogInsetsHelper.configureBottomSheet(dialog, inner)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val context = requireContext()
        HapticFeedbackHelper.enableGlobalTouchHaptics(view)

        val args = arguments
        val token = args?.getString(ARG_TOKEN)
        routineId = args?.getLong(ARG_ROUTINE_ID, -1L) ?: -1L
        if (token.isNullOrEmpty()) {
            dismiss()
            return
        }
        try {
            payload = ShareLinkCodec.decodeFromToken(token)
        } catch (_: IllegalArgumentException) {
            UiHelper.showToast(context, getString(R.string.share_error_export))
            dismiss()
            return
        }

        if (args.getBoolean(ARG_HAS_GOALS, false)) {
            nutritionGoals = NutritionGoals(
                args.getDouble(ARG_GOAL_CAL, 2000.0),
                args.getDouble(ARG_GOAL_PRO, 150.0),
                args.getDouble(ARG_GOAL_CARB, 250.0),
                args.getDouble(ARG_GOAL_FAT, 70.0)
            )
        }
        args.getString(ARG_VOLUMES_JSON)?.let {
            sessionVolumes = deserializeVolumes(it)
        }

        val tvSubtitle = view.findViewById<TextView>(R.id.tvShareActionSubtitle)
        tvBusyStatus = view.findViewById(R.id.tvShareBusyStatus)
        btnShareLink = view.findViewById(R.id.btnShareInteractiveLink)
        btnCopyLink = view.findViewById(R.id.btnCopyInteractiveLink)
        btnExportPdf = view.findViewById(R.id.btnExportPdf)
        btnDownloadPdf = view.findViewById(R.id.btnDownloadPdf)
        btnExportExcel = view.findViewById(R.id.btnExportExcel)
        btnDownloadExcel = view.findViewById(R.id.btnDownloadExcel)

        tvSubtitle.text = args.getString(ARG_SUBTITLE, "")

        UiHelper.attachPressAnimation(
            btnShareLink, btnCopyLink, btnExportPdf, btnDownloadPdf, btnExportExcel, btnDownloadExcel
        )

        btnShareLink.setOnClickListener { sendInteractiveLink() }
        btnCopyLink.setOnClickListener { copyInteractiveLink() }
        btnExportPdf.setOnClickListener { runExport(true, false) }
        btnDownloadPdf.setOnClickListener { runExport(true, true) }
        btnExportExcel.setOnClickListener { runExport(false, false) }
        btnDownloadExcel.setOnClickListener { runExport(false, true) }
    }

    private fun resolveFreshPayload(appContext: Context): ShareLinkCodec.SharePayload {
        if (routineId > 0L) {
            try {
                val fresh = AppDatabase.getInstance(appContext).routineDao().getById(routineId)
                if (fresh != null && !fresh.isDeleted) {
                    return ShareLinkCodec.SharePayload.fromRoutineEntity(fresh)
                }
            } catch (_: Exception) {
            }
        }
        return payload
    }

    private fun sendInteractiveLink() {
        val appContext = requireContext().applicationContext
        val english = LocaleHelper.isEnglish(appContext)
        setBusy(true)
        EXPORT_EXECUTOR.execute {
            val freshPayload = resolveFreshPayload(appContext)
            val message = ShareLinkCodec.buildReadableShareMessage(freshPayload, english)
            mainHandler.post {
                if (!isAdded) return@post
                setBusy(false)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, getString(R.string.share_sheet_title))
                    putExtra(Intent.EXTRA_TEXT, message)
                }
                startActivity(Intent.createChooser(sendIntent, getString(R.string.share_chooser_link)))
                dismiss()
            }
        }
    }

    private fun copyInteractiveLink() {
        val appContext = requireContext().applicationContext
        setBusy(true)
        EXPORT_EXECUTOR.execute {
            val freshPayload = resolveFreshPayload(appContext)
            val webUrl = ShareLinkCodec.buildWebUrl(freshPayload)
            mainHandler.post {
                if (!isAdded) return@post
                setBusy(false)
                val context = requireContext()
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Gym Core Share Link", webUrl))
                UiHelper.vibrateSuccess(context)
                UiHelper.showToast(context, getString(R.string.share_link_copied_toast))
                dismiss()
            }
        }
    }

    private fun runExport(isPdf: Boolean, saveToDownloadsOnly: Boolean) {
        val appContext = requireContext().applicationContext
        val english = LocaleHelper.isEnglish(appContext)
        setBusy(true)

        EXPORT_EXECUTOR.execute {
            try {
                val freshPayload = resolveFreshPayload(appContext)
                val file = if (isPdf) {
                    ReportExportManager.exportPayloadToPdf(
                        appContext, freshPayload, nutritionGoals, sessionVolumes, english,
                        ThemePreferences.isDarkActive(appContext)
                    )
                } else {
                    ReportExportManager.exportPayloadToXlsx(
                        appContext, freshPayload, nutritionGoals, sessionVolumes, english
                    )
                }
                val mime = if (isPdf) ReportExportManager.MIME_PDF else ReportExportManager.MIME_XLSX

                if (saveToDownloadsOnly) {
                    val savedName = ReportExportManager.saveFileToDownloads(appContext, file, mime)
                    mainHandler.post {
                        if (!isAdded) return@post
                        setBusy(false)
                        UiHelper.vibrateSuccess(requireContext())
                        UiHelper.showToast(
                            requireContext(),
                            getString(R.string.share_saved_downloads_toast, savedName)
                        )
                        dismiss()
                    }
                } else {
                    mainHandler.post {
                        if (!isAdded) return@post
                        setBusy(false)
                        ReportExportManager.shareExportedFile(
                            requireContext(), file, mime,
                            getString(if (isPdf) R.string.share_chooser_pdf else R.string.share_chooser_excel)
                        )
                        dismiss()
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (!isAdded) return@post
                    setBusy(false)
                    UiHelper.showToast(requireContext(), getString(R.string.share_error_export))
                }
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        tvBusyStatus.visibility = if (busy) View.VISIBLE else View.GONE
        btnShareLink.isEnabled = !busy
        btnCopyLink.isEnabled = !busy
        btnExportPdf.isEnabled = !busy
        btnDownloadPdf.isEnabled = !busy
        btnExportExcel.isEnabled = !busy
        btnDownloadExcel.isEnabled = !busy
    }

    companion object {
        private const val ARG_TOKEN = "arg_token"
        private const val ARG_ROUTINE_ID = "arg_routine_id"
        private const val ARG_SUBTITLE = "arg_subtitle"
        private const val ARG_HAS_GOALS = "arg_has_goals"
        private const val ARG_GOAL_CAL = "arg_goal_cal"
        private const val ARG_GOAL_PRO = "arg_goal_pro"
        private const val ARG_GOAL_CARB = "arg_goal_carb"
        private const val ARG_GOAL_FAT = "arg_goal_fat"
        private const val ARG_VOLUMES_JSON = "arg_volumes_json"

        private val EXPORT_EXECUTOR = Executors.newSingleThreadExecutor()

        @JvmStatic
        fun newInstance(
            payload: ShareLinkCodec.SharePayload,
            subtitle: String,
            goals: NutritionGoals?,
            volumes: List<AnalyticsData.SessionVolume>?
        ): ShareActionBottomSheet = newInstanceForRoutine(-1L, payload, subtitle, goals, volumes)

        @JvmStatic
        fun newInstanceForRoutine(
            routineId: Long,
            payload: ShareLinkCodec.SharePayload,
            subtitle: String
        ): ShareActionBottomSheet = newInstanceForRoutine(routineId, payload, subtitle, null, null)

        private fun newInstanceForRoutine(
            routineId: Long,
            payload: ShareLinkCodec.SharePayload,
            subtitle: String,
            goals: NutritionGoals?,
            volumes: List<AnalyticsData.SessionVolume>?
        ): ShareActionBottomSheet = ShareActionBottomSheet().apply {
            arguments = Bundle().apply {
                putString(ARG_TOKEN, ShareLinkCodec.encodeToToken(payload))
                putLong(ARG_ROUTINE_ID, routineId)
                putString(ARG_SUBTITLE, subtitle)
                if (goals != null) {
                    putBoolean(ARG_HAS_GOALS, true)
                    putDouble(ARG_GOAL_CAL, goals.calories)
                    putDouble(ARG_GOAL_PRO, goals.proteinGrams)
                    putDouble(ARG_GOAL_CARB, goals.carbsGrams)
                    putDouble(ARG_GOAL_FAT, goals.fatGrams)
                }
                if (!volumes.isNullOrEmpty()) {
                    putString(ARG_VOLUMES_JSON, serializeVolumes(volumes))
                }
            }
        }

        private fun serializeVolumes(volumes: List<AnalyticsData.SessionVolume>): String {
            val array = JSONArray()
            try {
                for (v in volumes) {
                    array.put(JSONObject().apply {
                        put("d", v.date ?: "")
                        put("v", v.volumeKg)
                    })
                }
            } catch (_: Exception) {
            }
            return array.toString()
        }

        private fun deserializeVolumes(raw: String): List<AnalyticsData.SessionVolume> {
            val list = ArrayList<AnalyticsData.SessionVolume>()
            try {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    list.add(AnalyticsData.SessionVolume().apply {
                        date = obj.optString("d", "")
                        volumeKg = obj.optDouble("v", 0.0)
                    })
                }
            } catch (_: Exception) {
            }
            return list
        }
    }
}
