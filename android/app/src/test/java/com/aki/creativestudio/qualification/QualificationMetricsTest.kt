package com.aki.creativestudio.qualification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class QualificationMetricsTest {
    @Test
    fun nearestRankPercentilesAreDeterministic() {
        val result = QualificationMetrics.summarizeNanos((1L..20L).toList())

        assertEquals(20, result.sampleCount)
        assertEquals(1L, result.minNanos)
        assertEquals(10L, result.p50Nanos)
        assertEquals(19L, result.p95Nanos)
        assertEquals(20L, result.p99Nanos)
        assertEquals(20L, result.maxNanos)
    }

    @Test
    fun durationUsesMonotonicNanoseconds() {
        assertEquals(250L, QualificationMetrics.durationNanos(1_000L, 1_250L))
    }

    @Test
    fun emptyOrNegativeSamplesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            QualificationMetrics.summarizeNanos(emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            QualificationMetrics.summarizeNanos(listOf(10L, -1L))
        }
    }

    @Test
    fun reversedTimestampsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            QualificationMetrics.durationNanos(20L, 10L)
        }
    }
}
