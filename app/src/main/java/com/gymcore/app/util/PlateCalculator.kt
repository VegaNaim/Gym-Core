package com.gymcore.app.util

import java.util.Collections
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong

object PlateCalculator {

    enum class Unit(
        val label: String,
        val defaultBarWeight: Double,
        internal val smallestPlate: Double,
        internal val plates: DoubleArray
    ) {
        KG("kg", 20.0, 1.25, doubleArrayOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)),
        LB("lb", 45.0, 2.5, doubleArrayOf(45.0, 35.0, 25.0, 10.0, 5.0, 2.5))
    }

    class PlateCount internal constructor(
        val weight: Double,
        val count: Long
    )

    class Result internal constructor(
        val targetWeight: Double,
        val barWeight: Double,
        val achievedWeight: Double,
        /** Positive values are unfillable weight; negative values mean the bar exceeds the target. */
        val residualWeight: Double,
        platesPerSide: List<PlateCount>
    ) {
        val platesPerSide: List<PlateCount> = Collections.unmodifiableList(platesPerSide)

        fun hasResidual(): Boolean = abs(residualWeight) > 0.000001
    }

    @JvmStatic
    fun calculate(targetWeight: Double, unit: Unit?): Result {
        if (unit == null) throw IllegalArgumentException("Unit is required")
        return calculate(targetWeight, unit.defaultBarWeight, unit)
    }

    @JvmStatic
    fun calculate(targetWeight: Double, barWeight: Double, unit: Unit?): Result {
        if (unit == null) throw IllegalArgumentException("Unit is required")
        if (!targetWeight.isFinite() || targetWeight < 0.0) {
            throw IllegalArgumentException("Target weight must be finite and non-negative")
        }
        if (!barWeight.isFinite() || barWeight <= 0.0) {
            throw IllegalArgumentException("Bar weight must be finite and positive")
        }

        val perSideAvailable = max(0.0, (targetWeight - barWeight) / 2.0)
        var remainingTicks = floor(perSideAvailable / unit.smallestPlate + 0.0000001).toLong()
        val loadedTicks = remainingTicks
        val platesPerSide = ArrayList<PlateCount>()

        for (plateWeight in unit.plates) {
            val plateTicks = (plateWeight / unit.smallestPlate).roundToLong()
            val count = remainingTicks / plateTicks
            if (count > 0) {
                platesPerSide.add(PlateCount(plateWeight, count))
                remainingTicks %= plateTicks
            }
        }

        val achievedWeight = barWeight + 2.0 * loadedTicks * unit.smallestPlate
        var residualWeight = targetWeight - achievedWeight
        if (abs(residualWeight) <= 0.000001) {
            residualWeight = 0.0
        }
        return Result(targetWeight, barWeight, achievedWeight, residualWeight, platesPerSide)
    }
}
