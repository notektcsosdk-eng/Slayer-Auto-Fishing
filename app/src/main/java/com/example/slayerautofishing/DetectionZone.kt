
package com.example.slayerautofishing

import android.content.Context
import kotlin.math.sqrt

data class DetectionBounds(
    val innerRadius: Float,
    val outerRadius: Float
)

object DetectionZone {

    private const val PREFS = "fishing_detection"

    private const val BLUE_INNER = "blue_zone_inner"
    private const val BLUE_OUTER = "blue_zone_outer"
    private const val YELLOW_INNER = "yellow_zone_inner"
    private const val YELLOW_OUTER = "yellow_zone_outer"

    private const val DEFAULT_INNER = 0.70f
    private const val DEFAULT_OUTER = 1.30f

    fun blueBounds(context: Context, ringRadius: Float): DetectionBounds {
        return getBounds(
            context,
            ringRadius,
            BLUE_INNER,
            BLUE_OUTER
        )
    }

    fun yellowBounds(context: Context, ringRadius: Float): DetectionBounds {
        return getBounds(
            context,
            ringRadius,
            YELLOW_INNER,
            YELLOW_OUTER
        )
    }

    private fun getBounds(
        context: Context,
        ringRadius: Float,
        innerKey: String,
        outerKey: String
    ): DetectionBounds {
        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        val innerFactor = prefs.getFloat(
            innerKey,
            DEFAULT_INNER
        ).coerceIn(0.10f, 2.00f)

        val outerFactor = prefs.getFloat(
            outerKey,
            DEFAULT_OUTER
        ).coerceIn(innerFactor + 0.05f, 3.00f)

        return DetectionBounds(
            innerRadius = ringRadius * innerFactor,
            outerRadius = ringRadius * outerFactor
        )
    }

    fun setBlueSize(
        context: Context,
        innerFactor: Float,
        outerFactor: Float
    ) {
        saveSize(
            context,
            BLUE_INNER,
            BLUE_OUTER,
            innerFactor,
            outerFactor
        )
    }

    fun setYellowSize(
        context: Context,
        innerFactor: Float,
        outerFactor: Float
    ) {
        saveSize(
            context,
            YELLOW_INNER,
            YELLOW_OUTER,
            innerFactor,
            outerFactor
        )
    }

    private fun saveSize(
        context: Context,
        innerKey: String,
        outerKey: String,
        innerFactor: Float,
        outerFactor: Float
    ) {
        val inner = innerFactor.coerceIn(0.10f, 2.00f)
        val outer = outerFactor.coerceIn(inner + 0.05f, 3.00f)

        context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        ).edit()
            .putFloat(innerKey, inner)
            .putFloat(outerKey, outer)
            .apply()
    }

    fun contains(
        centerX: Float,
        centerY: Float,
        pointX: Float,
        pointY: Float,
        bounds: DetectionBounds
    ): Boolean {
        val dx = pointX - centerX
        val dy = pointY - centerY
        val distance = sqrt(dx * dx + dy * dy)

        return distance >= bounds.innerRadius &&
               distance <= bounds.outerRadius
    }
}
