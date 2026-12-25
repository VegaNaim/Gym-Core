package com.gymcore.app.util

import android.content.Context
import com.gymcore.app.models.ExerciseGuide
import com.gymcore.app.models.MuscleGroup
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Collections
import java.util.Locale
import java.util.regex.Pattern
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ExerciseCatalogMatcher {
    const val ASSET_FILE_NAME = "exercises_catalog.json"

    private val DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+")
    private val NON_ALNUM = Pattern.compile("[^a-z0-9]+")
    private val STOP_WORDS = setOf(
        "de", "con", "en", "el", "la", "los", "las", "al", "del", "por", "para", "o", "y",
        "a", "un", "una", "the", "with", "on", "in", "or", "and", "to", "of", "for"
    )

    @Volatile
    private var cachedCatalog: List<ExerciseGuide>? = null

    @JvmStatic
    fun getCatalog(context: Context): List<ExerciseGuide> {
        cachedCatalog?.let { return it }
        synchronized(this) {
            cachedCatalog?.let { return it }
            return try {
                loadFromAssets(context.applicationContext).also { cachedCatalog = it }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    @JvmStatic
    @Throws(IOException::class, JSONException::class)
    fun loadFromAssets(context: Context): List<ExerciseGuide> {
        val raw = context.assets.open(ASSET_FILE_NAME).bufferedReader(StandardCharsets.UTF_8).use {
            it.readText()
        }
        return parseJson(raw)
    }

    @JvmStatic
    @Throws(JSONException::class)
    fun parseJson(rawJson: String): List<ExerciseGuide> {
        val root = JSONObject(rawJson)
        val array = root.getJSONArray("exercises")
        val guides = ArrayList<ExerciseGuide>(array.length())

        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val id = required(obj, "id")
            val name = obj.getJSONObject("name")
            val primary = obj.getJSONObject("primaryMuscle")
            val secondary = obj.getJSONObject("secondaryMuscles")
            val equipment = obj.getJSONObject("equipment")
            val steps = obj.getJSONObject("steps")
            val tip = obj.getJSONObject("tip")

            val primaryGroup = MuscleGroup.fromKey(obj.optString("primaryMuscleGroup", ""))
            val secondaryGroups = ArrayList<MuscleGroup>()
            val secGroupsArr = obj.optJSONArray("secondaryMuscleGroups")
            if (secGroupsArr != null) {
                for (s in 0 until secGroupsArr.length()) {
                    val mg = MuscleGroup.fromKey(secGroupsArr.optString(s, ""))
                    if (mg != null && mg != primaryGroup && !secondaryGroups.contains(mg)) {
                        secondaryGroups.add(mg)
                    }
                }
            }

            guides.add(
                ExerciseGuide(
                    id,
                    required(name, "es"),
                    required(name, "en"),
                    readStringList(obj.getJSONArray("aliases")),
                    required(primary, "es"),
                    required(primary, "en"),
                    required(secondary, "es"),
                    required(secondary, "en"),
                    primaryGroup,
                    secondaryGroups,
                    required(equipment, "es"),
                    required(equipment, "en"),
                    required(obj, "animationAsset"),
                    required(obj, "motionType"),
                    readStringList(steps.getJSONArray("es")),
                    readStringList(steps.getJSONArray("en")),
                    required(tip, "es"),
                    required(tip, "en")
                )
            )
        }
        return Collections.unmodifiableList(guides)
    }

    @JvmStatic
    fun findBestMatch(context: Context, exerciseQuery: String?): ExerciseGuide? =
        findBestMatch(exerciseQuery, getCatalog(context))

    @JvmStatic
    fun findBestMatch(exerciseQuery: String?, catalog: List<ExerciseGuide>?): ExerciseGuide? {
        val normalizedQuery = normalize(exerciseQuery)
        if (normalizedQuery.isEmpty() || catalog.isNullOrEmpty()) return null

        // 1. Exact normalized match against nameEs, nameEn, or any alias
        for (guide in catalog) {
            if (normalizedQuery == normalize(guide.nameEs) ||
                normalizedQuery == normalize(guide.nameEn)
            ) {
                return guide
            }
            for (alias in guide.aliases) {
                if (normalizedQuery == normalize(alias)) return guide
            }
        }

        // 2. Scored substring + token overlap match
        val queryTokens = meaningfulTokens(normalizedQuery)
        var bestGuide: ExerciseGuide? = null
        var bestScore = 0

        for (guide in catalog) {
            var guideScore = scoreCandidate(normalizedQuery, queryTokens, normalize(guide.nameEs))
            guideScore = max(guideScore, scoreCandidate(normalizedQuery, queryTokens, normalize(guide.nameEn)))
            for (alias in guide.aliases) {
                guideScore = max(guideScore, scoreCandidate(normalizedQuery, queryTokens, normalize(alias)))
            }
            if (guideScore > bestScore) {
                bestScore = guideScore
                bestGuide = guide
            }
        }

        return if (bestScore >= 60) bestGuide else null
    }

    private fun scoreCandidate(query: String, queryTokens: Set<String>, candidate: String): Int {
        if (candidate.isEmpty()) return 0
        if (hasForearmQualifier(query) && !hasForearmQualifier(candidate)) return 0

        if (candidate.length >= 3 && containsWholePhrase(query, candidate)) {
            return 500 + candidate.length
        }
        if (query.length >= 3 && containsWholePhrase(candidate, query)) {
            return 400 + query.length
        }

        val candidateTokens = meaningfulTokens(candidate)
        if (queryTokens.isEmpty() || candidateTokens.isEmpty()) return 0

        var matches = 0
        for (qt in queryTokens) {
            if (candidateTokens.any { ct -> tokensMatch(qt, ct) }) {
                matches++
            }
        }
        if (matches == 0) return 0

        val minSize = min(queryTokens.size, candidateTokens.size)
        val ratio = matches.toDouble() / minSize.toDouble()
        if (matches >= 2) {
            return (100 + matches * 45 + ratio * 60).roundToInt()
        }
        if (queryTokens.size == 1 && ratio >= 1.0) {
            val single = queryTokens.first()
            if (single.length >= 5) return 80 + single.length
        }
        return 0
    }

    @JvmStatic
    fun hasForearmQualifier(normalized: String?): Boolean {
        if (normalized.isNullOrEmpty()) return false
        val padded = " $normalized "
        return padded.contains(" muneca ") ||
            padded.contains(" munecas ") ||
            padded.contains(" wrist ") ||
            padded.contains(" wrists ") ||
            padded.contains(" antebrazo ") ||
            padded.contains(" antebrazos ") ||
            padded.contains(" forearm ") ||
            padded.contains(" forearms ")
    }

    private fun containsWholePhrase(haystack: String, needle: String): Boolean =
        " $haystack ".contains(" $needle ")

    private fun tokensMatch(left: String, right: String): Boolean {
        if (left == right) return true
        if (left.length >= 5 && right.length >= 5) {
            val prefixLen = min(left.length, right.length)
            if (abs(left.length - right.length) <= 2 &&
                left.substring(0, prefixLen) == right.substring(0, prefixLen)
            ) {
                return true
            }
        }
        return false
    }

    @JvmStatic
    fun normalize(input: String?): String {
        if (input == null) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val stripped = DIACRITICS.matcher(decomposed).replaceAll("")
        val lower = stripped.lowercase(Locale.US)
        return NON_ALNUM.matcher(lower).replaceAll(" ").trim()
    }

    private fun meaningfulTokens(normalized: String): Set<String> {
        if (normalized.isEmpty()) return emptySet()
        val tokens = HashSet<String>()
        for (part in normalized.split(" ")) {
            if (part.length >= 2 && !STOP_WORDS.contains(part)) {
                tokens.add(part)
            }
        }
        return tokens
    }

    @Throws(JSONException::class)
    private fun required(obj: JSONObject, key: String): String {
        val value = obj.getString(key).trim()
        if (value.isEmpty()) throw JSONException("Missing required field: $key")
        return value
    }

    @Throws(JSONException::class)
    private fun readStringList(array: JSONArray): List<String> {
        val list = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val value = array.getString(i).trim()
            if (value.isNotEmpty()) list.add(value)
        }
        return list
    }
}
