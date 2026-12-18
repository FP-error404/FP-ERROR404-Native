package com.fperror404.domain.model

/**
 * How long Geo Lab keeps stored location captures. This limits what is *stored*, not just what
 * is displayed: older or surplus rows are physically deleted from the database.
 */
object GeoLocationRetention {
    const val MAX_AGE_DAYS: Long = 30
    const val MAX_RECORDS: Int = 200

    const val MAX_AGE_MILLIS: Long = MAX_AGE_DAYS * 24L * 60L * 60L * 1000L
}
