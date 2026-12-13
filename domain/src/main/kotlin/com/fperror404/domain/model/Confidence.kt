package com.fperror404.domain.model

/**
 * Confidence in a finding, represented as a finite fraction from 0.0 to 1.0.
 * Use [of] rather than constructing an unchecked value.
 */
@JvmInline
value class Confidence private constructor(val value: Double) {
    companion object {
        val NONE: Confidence = Confidence(0.0)
        val CERTAIN: Confidence = Confidence(1.0)

        fun of(value: Double): Confidence {
            require(value.isFinite()) { "Confidence must be finite." }
            require(value in 0.0..1.0) { "Confidence must be between 0.0 and 1.0." }
            return Confidence(value)
        }
    }
}
