package com.gymcore.app.share

import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.ui.WorkoutTimerController
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.Locale
import java.util.regex.Pattern
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Pure Kotlin/JVM codec for compact, URL-safe interactive Gym Core share links.
 * Encodes routines, personal records, daily nutrition plans, and analytics summaries
 * using UTF-8 JSON + GZIP + RFC 4648 Base64URL (no padding), compatible with API 24+.
 */
object ShareLinkCodec {

    const val SCHEMA_VERSION = 1
    const val WEB_LINK_PREFIX = "https://gymcore.app/s?d="
    const val APP_LINK_PREFIX = "gymcore://share?d="
    private const val MAX_DECOMPRESSED_BYTES = 256 * 1024

    private val LINK_PARAM_PATTERN = Pattern.compile(
        "(?:https?://(?:www\\.)?gymcore\\.app/s|gymcore://share)\\?(?:[^\\s]*&)?d=([A-Za-z0-9_-]+)",
        Pattern.CASE_INSENSITIVE
    )

    private val BASE64_URL_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray()
    private val BASE64_URL_DECODE = IntArray(128) { -1 }.apply {
        for (i in BASE64_URL_ALPHABET.indices) {
            this[BASE64_URL_ALPHABET[i].code] = i
        }
        this['+'.code] = 62
        this['/'.code] = 63
    }

    enum class PayloadType {
        ROUTINE,
        PR,
        NUTRITION,
        ANALYTICS;

        companion object {
            @JvmStatic
            fun fromString(raw: String?): PayloadType {
                if (raw == null) throw IllegalArgumentException("Missing payload type.")
                val clean = raw.trim()
                return values().firstOrNull { it.name.equals(clean, ignoreCase = true) }
                    ?: throw IllegalArgumentException("Unsupported payload type: $raw")
            }
        }
    }

    @JvmStatic
    fun encodeToToken(payload: SharePayload?): String {
        if (payload == null) throw IllegalArgumentException("Payload must not be null.")
        return try {
            val json = serializePayload(payload).toString()
            val compressed = gzipCompress(json.toByteArray(StandardCharsets.UTF_8))
            encodeBase64Url(compressed)
        } catch (exception: JSONException) {
            throw IllegalArgumentException("Failed to encode share payload.", exception)
        } catch (exception: IOException) {
            throw IllegalArgumentException("Failed to encode share payload.", exception)
        }
    }

    @JvmStatic
    fun buildWebUrl(payload: SharePayload?): String = WEB_LINK_PREFIX + encodeToToken(payload)

    @JvmStatic
    fun buildAppUrl(payload: SharePayload?): String = APP_LINK_PREFIX + encodeToToken(payload)

    @JvmStatic
    fun extractPayloadToken(rawTextOrUrl: String?): String? {
        if (rawTextOrUrl == null) return null
        val trimmed = rawTextOrUrl.trim()
        if (trimmed.isEmpty()) return null
        val matcher = LINK_PARAM_PATTERN.matcher(trimmed)
        if (matcher.find()) return matcher.group(1)
        if (trimmed.matches(Regex("^[A-Za-z0-9_-]{12,}$"))) return trimmed
        return null
    }

    @JvmStatic
    fun decodeFromTextOrUrl(rawTextOrUrl: String?): SharePayload {
        val token = extractPayloadToken(rawTextOrUrl)
        if (token.isNullOrEmpty()) {
            throw IllegalArgumentException("No valid Gym Core share link found.")
        }
        return decodeFromToken(token)
    }

    @JvmStatic
    fun decodeFromToken(token: String?): SharePayload {
        if (token.isNullOrBlank()) throw IllegalArgumentException("Empty share token.")
        return try {
            val compressed = decodeBase64Url(token.trim())
            val rawBytes = gzipDecompress(compressed)
            val json = String(rawBytes, StandardCharsets.UTF_8)
            deserializePayload(JSONObject(json))
        } catch (exception: IllegalArgumentException) {
            throw exception
        } catch (exception: JSONException) {
            throw IllegalArgumentException("Invalid or corrupted Gym Core share link.", exception)
        } catch (exception: IOException) {
            throw IllegalArgumentException("Invalid or corrupted Gym Core share link.", exception)
        }
    }

    @JvmStatic
    fun buildReadableShareMessage(payload: SharePayload, english: Boolean): String {
        val webUrl = buildWebUrl(payload)
        val appUrl = buildAppUrl(payload)
        val sb = StringBuilder()

        when (payload.type) {
            PayloadType.ROUTINE -> {
                sb.append(if (english) "🏋️ Gym Core Routine: " else "🏋️ Rutina Gym Core: ")
                    .append(payload.title).append("\n")
                for (i in payload.exercises.indices) {
                    val ex = payload.exercises[i]
                    sb.append(i + 1).append(". ").append(ex.name)
                        .append(" (").append(ex.suggestedSets)
                        .append(" × ").append(ex.targetReps)
                        .append(" · ").append(WorkoutTimerController.formatRestSecondsMmSs(ex.restSeconds))
                        .append(")\n")
                }
            }
            PayloadType.PR -> {
                val unitLabel = if ("LB".equals(payload.unit, ignoreCase = true)) "lb" else "kg"
                val displayW = convertForUnit(payload.weightKg, unitLabel)
                val display1RM = convertForUnit(payload.estimated1RMKg, unitLabel)
                sb.append(if (english) "🏆 New Gym Core Personal Record!\n" else "🏆 ¡Nuevo Récord Personal en Gym Core!\n")
                sb.append(payload.title).append(": ")
                    .append(formatNum(displayW)).append(" ").append(unitLabel)
                    .append(" × ").append(payload.reps).append(" reps\n")
                sb.append(if (english) "Estimated 1RM: " else "1RM estimado: ")
                    .append(formatNum(display1RM)).append(" ").append(unitLabel)
                if (payload.dateLabel.isNotEmpty()) sb.append(" · ").append(payload.dateLabel)
                sb.append("\n")
            }
            PayloadType.NUTRITION -> {
                sb.append(if (english) "🥗 Gym Core Nutrition Plan" else "🥗 Plan de alimentación Gym Core")
                if (payload.dateLabel.isNotEmpty()) sb.append(" (").append(payload.dateLabel).append(")")
                sb.append("\n")
                sb.append(
                    String.format(
                        Locale.US, "%.0f kcal · P: %.1fg · C: %.1fg · %s: %.1fg\n",
                        payload.totalCalories, payload.totalProtein, payload.totalCarbs,
                        if (english) "F" else "G", payload.totalFat
                    )
                )
                val maxMeals = min(payload.meals.size, 6)
                for (i in 0 until maxMeals) {
                    val meal = payload.meals[i]
                    sb.append("• ").append(meal.foodName)
                        .append(" (").append(meal.calories.roundToLong()).append(" kcal)\n")
                }
            }
            PayloadType.ANALYTICS -> {
                val volUnit = if ("LB".equals(payload.unit, ignoreCase = true)) "lb" else "kg"
                val displayVol = convertForUnit(payload.totalVolumeKg, volUnit)
                sb.append(if (english) "📊 Gym Core Progress Summary (" else "📊 Resumen de Analítica Gym Core (")
                    .append(payload.periodLabel).append(")\n")
                sb.append(if (english) "Sessions: " else "Sesiones: ").append(payload.sessionsCompleted)
                    .append(" · ").append(if (english) "Total volume: " else "Volumen total: ")
                    .append(String.format(Locale.US, "%.0f %s\n", displayVol, volUnit))
                val topN = min(payload.analyticsExercises.size, 5)
                for (i in 0 until topN) {
                    val ex = payload.analyticsExercises[i]
                    val maxW = convertForUnit(ex.maxWeightKg, volUnit)
                    sb.append("• ").append(ex.exerciseName)
                        .append(" — ").append(formatNum(maxW)).append(" ").append(volUnit).append("\n")
                }
            }
        }

        sb.append("\n")
            .append(if (english) "Open in Gym Core:\n" else "Abrir en Gym Core:\n")
            .append(webUrl).append("\n")
            .append(if (english) "Direct app link: " else "Enlace directo: ")
            .append(appUrl)
        return sb.toString()
    }

    @Throws(JSONException::class)
    private fun serializePayload(p: SharePayload): JSONObject {
        val root = JSONObject().apply {
            put("v", SCHEMA_VERSION)
            put("t", p.type.name)
            if (p.title.isNotEmpty()) put("n", p.title)
            if (p.notes.isNotEmpty()) put("nt", p.notes)
            if (p.dateLabel.isNotEmpty()) put("dt", p.dateLabel)
            if (p.unit.isNotEmpty()) put("u", p.unit)
        }

        when (p.type) {
            PayloadType.ROUTINE -> {
                val arr = JSONArray()
                for (ex in p.exercises) {
                    arr.put(
                        JSONObject().apply {
                            put("n", ex.name)
                            put("s", ex.suggestedSets)
                            put("rp", ex.targetReps)
                            put("r", ex.restSeconds)
                            if (ex.targetWeightKg > 0.0) {
                                put("w", (ex.targetWeightKg * 100.0).roundToLong() / 100.0)
                            }
                        }
                    )
                }
                root.put("ex", arr)
            }
            PayloadType.PR -> {
                root.put("w", round1(p.weightKg))
                root.put("rp", p.reps)
                root.put("rm", round1(p.estimated1RMKg))
            }
            PayloadType.NUTRITION -> {
                root.put("kc", round1(p.totalCalories))
                root.put("pr", round1(p.totalProtein))
                root.put("cb", round1(p.totalCarbs))
                root.put("ft", round1(p.totalFat))
                val arr = JSONArray()
                for (m in p.meals) {
                    arr.put(
                        JSONObject().apply {
                            put("mt", m.mealType)
                            put("n", m.foodName)
                            put("kc", round1(m.calories))
                            put("pr", round1(m.proteinGrams))
                            put("cb", round1(m.carbsGrams))
                            put("ft", round1(m.fatGrams))
                        }
                    )
                }
                root.put("ml", arr)
            }
            PayloadType.ANALYTICS -> {
                root.put("pd", p.periodLabel)
                root.put("sc", p.sessionsCompleted)
                root.put("tv", round1(p.totalVolumeKg))
                val arr = JSONArray()
                for (ex in p.analyticsExercises) {
                    arr.put(
                        JSONObject().apply {
                            put("n", ex.exerciseName)
                            put("mw", round1(ex.maxWeightKg))
                            put("rm", round1(ex.estimated1RMKg))
                            put("st", ex.latestSetsCount)
                            if (ex.latestDate.isNotEmpty()) put("dt", ex.latestDate)
                        }
                    )
                }
                root.put("ax", arr)
            }
        }
        return root
    }

    @Throws(JSONException::class)
    private fun deserializePayload(root: JSONObject): SharePayload {
        val version = root.optInt("v", 0)
        if (version <= 0 || version > SCHEMA_VERSION) {
            throw IllegalArgumentException("Unsupported share link version: $version")
        }
        val type = PayloadType.fromString(root.optString("t", ""))
        val title = root.optString("n", "").trim()
        val notes = root.optString("nt", "").trim()
        val dateLabel = root.optString("dt", "").trim()
        val unit = root.optString("u", "KG").trim()

        return when (type) {
            PayloadType.ROUTINE -> {
                if (title.isEmpty()) throw IllegalArgumentException("Shared routine has no name.")
                val exercises = ArrayList<SharedExercise>()
                val arr = root.optJSONArray("ex")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val exName = obj.optString("n", "").trim()
                        if (exName.isEmpty()) continue
                        exercises.add(
                            SharedExercise(
                                exName,
                                max(1, obj.optInt("s", 3)),
                                obj.optString("rp", RoutineExerciseConfig.DEFAULT_TARGET_REPS),
                                max(5, obj.optInt("r", 90)),
                                obj.optDouble("w", 0.0)
                            )
                        )
                    }
                }
                SharePayload.forRoutine(title, notes, exercises)
            }
            PayloadType.PR -> {
                if (title.isEmpty()) throw IllegalArgumentException("Shared PR has no exercise name.")
                val w = max(0.0, root.optDouble("w", 0.0))
                val reps = max(1, root.optInt("rp", 1))
                val rm = max(0.0, root.optDouble("rm", w))
                SharePayload.forPr(title, w, reps, rm, unit, dateLabel)
            }
            PayloadType.NUTRITION -> {
                val kc = max(0.0, root.optDouble("kc", 0.0))
                val pr = max(0.0, root.optDouble("pr", 0.0))
                val cb = max(0.0, root.optDouble("cb", 0.0))
                val ft = max(0.0, root.optDouble("ft", 0.0))
                val meals = ArrayList<SharedMeal>()
                val arr = root.optJSONArray("ml")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val foodName = obj.optString("n", "").trim()
                        if (foodName.isEmpty()) continue
                        meals.add(
                            SharedMeal(
                                obj.optString("mt", "COMIDA").trim(),
                                foodName,
                                max(0.0, obj.optDouble("kc", 0.0)),
                                max(0.0, obj.optDouble("pr", 0.0)),
                                max(0.0, obj.optDouble("cb", 0.0)),
                                max(0.0, obj.optDouble("ft", 0.0))
                            )
                        )
                    }
                }
                SharePayload.forNutrition(dateLabel, kc, pr, cb, ft, meals)
            }
            PayloadType.ANALYTICS -> {
                val period = root.optString("pd", "WEEK").trim()
                val sessions = max(0, root.optInt("sc", 0))
                val vol = max(0.0, root.optDouble("tv", 0.0))
                val list = ArrayList<SharedExerciseSummary>()
                val arr = root.optJSONArray("ax")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val exName = obj.optString("n", "").trim()
                        if (exName.isEmpty()) continue
                        list.add(
                            SharedExerciseSummary(
                                exName,
                                max(0.0, obj.optDouble("mw", 0.0)),
                                max(0.0, obj.optDouble("rm", 0.0)),
                                max(0, obj.optInt("st", 0)),
                                obj.optString("dt", "").trim()
                            )
                        )
                    }
                }
                SharePayload.forAnalytics(period, sessions, vol, unit, list)
            }
        }
    }

    @Throws(IOException::class)
    private fun gzipCompress(raw: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(raw) }
        return baos.toByteArray()
    }

    @Throws(IOException::class)
    private fun gzipDecompress(compressed: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
            val buffer = ByteArray(2048)
            var total = 0
            while (true) {
                val read = gzip.read(buffer)
                if (read == -1) break
                total += read
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw IllegalArgumentException("Share payload exceeds maximum allowed size.")
                }
                baos.write(buffer, 0, read)
            }
        }
        return baos.toByteArray()
    }

    @JvmStatic
    internal fun encodeBase64Url(data: ByteArray): String {
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i++].toInt() and 0xFF
            val hasB1 = i < data.size
            val b1 = if (hasB1) data[i++].toInt() and 0xFF else 0
            val hasB2 = i < data.size
            val b2 = if (hasB2) data[i++].toInt() and 0xFF else 0

            sb.append(BASE64_URL_ALPHABET[b0 ushr 2])
            sb.append(BASE64_URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) sb.append(BASE64_URL_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            if (hasB2) sb.append(BASE64_URL_ALPHABET[b2 and 0x3F])
        }
        return sb.toString()
    }

    @JvmStatic
    internal fun decodeBase64Url(encoded: String): ByteArray {
        val clean = encoded.replace("=", "").replace(Regex("\\s+"), "")
        val len = clean.length
        if (len == 0 || (len % 4) == 1) {
            throw IllegalArgumentException("Malformed Base64URL share token.")
        }
        val out = ByteArray((len * 3) / 4)
        var outPos = 0
        var i = 0
        while (i < len) {
            val c0 = decodeChar(clean[i++])
            val c1 = decodeChar(clean[i++])
            out[outPos++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            if (i < len) {
                val c2 = decodeChar(clean[i++])
                out[outPos++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
                if (i < len) {
                    val c3 = decodeChar(clean[i++])
                    out[outPos++] = (((c2 and 0x03) shl 6) or c3).toByte()
                }
            }
        }
        return out
    }

    private fun decodeChar(ch: Char): Int {
        val code = ch.code
        if (code >= 128 || BASE64_URL_DECODE[code] < 0) {
            throw IllegalArgumentException("Invalid character in share token.")
        }
        return BASE64_URL_DECODE[code]
    }

    private fun convertForUnit(kg: Double, unit: String): Double =
        if ("lb".equals(unit, ignoreCase = true)) kg * 2.2046226218 else kg

    private fun formatNum(value: Double): String = String.format(Locale.US, "%.1f", value)

    private fun round1(value: Double): Double = (value * 10.0).roundToLong() / 10.0

    class SharedExercise(
        name: String?,
        suggestedSets: Int,
        targetReps: String?,
        restSeconds: Int,
        targetWeightKg: Double
    ) {
        @JvmField
        val name: String = name?.trim().orEmpty()

        @JvmField
        val suggestedSets: Int = RoutineExerciseConfig.clampSets(suggestedSets)

        @JvmField
        val targetReps: String = RoutineExerciseConfig.sanitizeReps(targetReps)

        @JvmField
        val restSeconds: Int = RoutineExerciseConfig.clampRestSeconds(restSeconds)

        @JvmField
        val targetWeightKg: Double = RoutineExerciseConfig.sanitizeWeightKg(targetWeightKg)

        constructor(name: String?, suggestedSets: Int, restSeconds: Int) : this(
            name, suggestedSets, RoutineExerciseConfig.DEFAULT_TARGET_REPS, restSeconds, 0.0
        )

        constructor(name: String?, suggestedSets: Int, targetReps: String?, restSeconds: Int) : this(
            name, suggestedSets, targetReps, restSeconds, 0.0
        )
    }

    class SharedMeal(
        mealType: String?,
        foodName: String?,
        calories: Double,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double
    ) {
        @JvmField
        val mealType: String = if (mealType.isNullOrBlank()) "COMIDA" else mealType.trim()

        @JvmField
        val foodName: String = foodName?.trim().orEmpty()

        @JvmField
        val calories: Double = max(0.0, calories)

        @JvmField
        val proteinGrams: Double = max(0.0, proteinGrams)

        @JvmField
        val carbsGrams: Double = max(0.0, carbsGrams)

        @JvmField
        val fatGrams: Double = max(0.0, fatGrams)
    }

    class SharedExerciseSummary(
        exerciseName: String?,
        maxWeightKg: Double,
        estimated1RMKg: Double,
        latestSetsCount: Int,
        latestDate: String?
    ) {
        @JvmField
        val exerciseName: String = exerciseName?.trim().orEmpty()

        @JvmField
        val maxWeightKg: Double = max(0.0, maxWeightKg)

        @JvmField
        val estimated1RMKg: Double = max(0.0, estimated1RMKg)

        @JvmField
        val latestSetsCount: Int = max(0, latestSetsCount)

        @JvmField
        val latestDate: String = latestDate?.trim().orEmpty()
    }

    class SharePayload private constructor(
        @JvmField val type: PayloadType,
        title: String?,
        notes: String?,
        dateLabel: String?,
        unit: String?,
        exercises: List<SharedExercise>,
        @JvmField val weightKg: Double,
        @JvmField val reps: Int,
        @JvmField val estimated1RMKg: Double,
        @JvmField val totalCalories: Double,
        @JvmField val totalProtein: Double,
        @JvmField val totalCarbs: Double,
        @JvmField val totalFat: Double,
        meals: List<SharedMeal>,
        periodLabel: String?,
        @JvmField val sessionsCompleted: Int,
        @JvmField val totalVolumeKg: Double,
        analyticsExercises: List<SharedExerciseSummary>
    ) {
        @JvmField
        val title: String = title ?: ""

        @JvmField
        val notes: String = notes ?: ""

        @JvmField
        val dateLabel: String = dateLabel ?: ""

        @JvmField
        val unit: String = unit ?: "KG"

        @JvmField
        val exercises: List<SharedExercise> = Collections.unmodifiableList(ArrayList(exercises))

        @JvmField
        val meals: List<SharedMeal> = Collections.unmodifiableList(ArrayList(meals))

        @JvmField
        val periodLabel: String = periodLabel ?: ""

        @JvmField
        val analyticsExercises: List<SharedExerciseSummary> =
            Collections.unmodifiableList(ArrayList(analyticsExercises))

        companion object {
            @JvmStatic
            fun forRoutine(
                name: String?,
                notes: String?,
                exercises: List<SharedExercise>?
            ): SharePayload = SharePayload(
                PayloadType.ROUTINE, name, notes, "", "KG",
                exercises ?: emptyList(),
                0.0, 0, 0.0, 0.0, 0.0, 0.0, 0.0, emptyList(),
                "", 0, 0.0, emptyList()
            )

            @JvmStatic
            fun fromRoutineEntity(entity: RoutineEntity?): SharePayload {
                if (entity == null) return forRoutine("", "", emptyList())
                val configs = RoutineExerciseConfig.fromEntity(
                    entity.exerciseNames, entity.exerciseConfigsJson
                )
                val shared = configs.map { c ->
                    SharedExercise(c.name, c.targetSets, c.targetReps, c.restSeconds, c.targetWeightKg)
                }
                return forRoutine(entity.name, entity.notes ?: "", shared)
            }

            @JvmStatic
            fun forPr(
                exerciseName: String?,
                weightKg: Double,
                reps: Int,
                estimated1RMKg: Double,
                unit: String?,
                dateLabel: String?
            ): SharePayload = SharePayload(
                PayloadType.PR, exerciseName, "", dateLabel, unit,
                emptyList(), weightKg, reps, estimated1RMKg,
                0.0, 0.0, 0.0, 0.0, emptyList(),
                "", 0, 0.0, emptyList()
            )

            @JvmStatic
            fun forNutrition(
                dateLabel: String?,
                totalCalories: Double,
                totalProtein: Double,
                totalCarbs: Double,
                totalFat: Double,
                meals: List<SharedMeal>?
            ): SharePayload = SharePayload(
                PayloadType.NUTRITION, "", "", dateLabel, "KG",
                emptyList(), 0.0, 0, 0.0,
                totalCalories, totalProtein, totalCarbs, totalFat,
                meals ?: emptyList(),
                "", 0, 0.0, emptyList()
            )

            @JvmStatic
            fun forAnalytics(
                periodLabel: String?,
                sessionsCompleted: Int,
                totalVolumeKg: Double,
                unit: String?,
                analyticsExercises: List<SharedExerciseSummary>?
            ): SharePayload = SharePayload(
                PayloadType.ANALYTICS, "", "", "", unit,
                emptyList(), 0.0, 0, 0.0, 0.0, 0.0, 0.0, 0.0, emptyList(),
                periodLabel, sessionsCompleted, totalVolumeKg,
                analyticsExercises ?: emptyList()
            )
        }
    }
}
