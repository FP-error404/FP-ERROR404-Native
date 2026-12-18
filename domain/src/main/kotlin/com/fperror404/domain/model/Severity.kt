package com.fperror404.domain.model

/** Severity describes the potential impact, independently of confidence. */
enum class Severity(val riskWeight: Int) {
    INFORMATIONAL(0),
    LOW(20),
    MEDIUM(40),
    HIGH(70),
    CRITICAL(100),
}
