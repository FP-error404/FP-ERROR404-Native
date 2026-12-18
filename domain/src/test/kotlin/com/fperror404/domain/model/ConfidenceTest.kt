package com.fperror404.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ConfidenceTest {
    @Test
    fun `accepts inclusive boundaries`() {
        assertEquals(0.0, Confidence.of(0.0).value, 0.0)
        assertEquals(1.0, Confidence.of(1.0).value, 0.0)
    }

    @Test
    fun `accepts a fractional confidence`() {
        assertEquals(0.75, Confidence.of(0.75).value, 0.0)
    }

    @Test
    fun `rejects negative confidence`() {
        assertThrows(IllegalArgumentException::class.java) { Confidence.of(-0.001) }
    }

    @Test
    fun `rejects confidence greater than one`() {
        assertThrows(IllegalArgumentException::class.java) { Confidence.of(1.001) }
    }

    @Test
    fun `rejects NaN`() {
        assertThrows(IllegalArgumentException::class.java) { Confidence.of(Double.NaN) }
    }

    @Test
    fun `rejects positive infinity`() {
        assertThrows(IllegalArgumentException::class.java) { Confidence.of(Double.POSITIVE_INFINITY) }
    }

    @Test
    fun `rejects negative infinity`() {
        assertThrows(IllegalArgumentException::class.java) { Confidence.of(Double.NEGATIVE_INFINITY) }
    }
}
