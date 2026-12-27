package com.aki.creativestudio.qualification

import kotlin.math.ceil

data class LatencySummary(
    val sampleCount: Int,
    val minNanos: Long,
    val p50Nanos: Long,
    val p95Nanos: Long,
    val p99Nanos: Long,
    val maxNanos: Long
)

/**
 * Deterministic nearest-rank percentile calculation.
 * Raw samples remain the source of truth; summaries never replace evidence arrays.
 */
object QualificationMetrics {
    fun summarizeNanos(samples: Collection<Long>): LatencySummary {
        require(samples.isNotEmpty()) { "At least one latency sample is required." }
        require(samples.all { it >= 0L }) { "Latency samples cannot be negative." }

        val sorted = samples.sorted()
        fun nearestRank(percentile: Int): Long {
            require(percentile in 1..100)
            val rank = ceil(percentile / 100.0 * sorted.size).toInt().coerceAtLeast(1)
            return sorted[rank - 1]
        }

        return LatencySummary(
            sampleCount = sorted.size,
            minNanos = sorted.first(),
            p50Nanos = nearestRank(50),
            p95Nanos = nearestRank(95),
            p99Nanos = nearestRank(99),
            maxNanos = sorted.last()
        )
    }

    fun durationNanos(startNanos: Long, endNanos: Long): Long {
        require(startNanos >= 0L && endNanos >= startNanos) {
            "Monotonic event timestamps must be ordered and non-negative."
        }
        return endNanos - startNanos
    }
}
