package com.example.slayerautofishing

import android.content.Context
import java.util.Locale

/**
 * Small, on-device adaptive tuner.
 * Outcomes are explicitly labelled by the user; it never guesses whether a catch succeeded.
 */
object AdaptiveFishingLearner {
    private const val PREFS = "fishing_detection"
    private const val DEFAULT_HOLD = 18f
    private const val DEFAULT_RELEASE = 8f

    data class Snapshot(
        val holdGap: Float,
        val releaseGap: Float,
        val successes: Int,
        val misses: Int,
        val samples: Int
    )

    fun snapshot(context: Context): Snapshot {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Snapshot(
            p.getFloat("ai_hold_gap", DEFAULT_HOLD),
            p.getFloat("ai_release_gap", DEFAULT_RELEASE),
            p.getInt("ai_successes", 0),
            p.getInt("ai_misses", 0),
            p.getInt("ai_samples", 0)
        )
    }

    @Synchronized
    fun recordOutcome(
        context: Context,
        success: Boolean,
        observedGap: Float,
        confidence: Int
    ): Snapshot {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = snapshot(context)
        // A successful attempt cautiously delays release; a miss releases earlier.
        val nextRelease = if (success) {
            (old.releaseGap - 0.25f).coerceIn(3f, old.holdGap - 3f)
        } else {
            (old.releaseGap + 1.0f).coerceIn(3f, old.holdGap - 3f)
        }
        val nextHold = if (success) {
            (old.holdGap + 0.1f).coerceIn(12f, 60f)
        } else {
            old.holdGap
        }
        val successes = old.successes + if (success) 1 else 0
        val misses = old.misses + if (success) 0 else 1
        val samples = old.samples + 1
        val line = String.format(
            Locale.US,
            "%d,%b,%.1f,%d,%.2f,%.2f",
            System.currentTimeMillis(),
            success,
            observedGap,
            confidence,
            nextHold,
            nextRelease
        )
        val previous = p.getString("ai_learning_log", "").orEmpty()
            .lineSequence().filter { it.isNotBlank() }.toList().takeLast(99)
        p.edit()
            .putFloat("ai_hold_gap", nextHold)
            .putFloat("ai_release_gap", nextRelease)
            .putInt("ai_successes", successes)
            .putInt("ai_misses", misses)
            .putInt("ai_samples", samples)
            .putString("ai_last_outcome", if (success) "success" else "miss")
            .putString("ai_learning_log", (previous + line).joinToString("\n"))
            .apply()
        return Snapshot(nextHold, nextRelease, successes, misses, samples)
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("ai_hold_gap")
            .remove("ai_release_gap")
            .remove("ai_successes")
            .remove("ai_misses")
            .remove("ai_samples")
            .remove("ai_last_outcome")
            .remove("ai_learning_log")
            .apply()
    }
}
