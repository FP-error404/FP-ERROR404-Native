package com.fperror404.data.local.mapper

import java.time.Instant

internal data class InstantParts(
    val epochSecond: Long,
    val nano: Int,
)

internal fun Instant.toParts(): InstantParts = InstantParts(epochSecond, nano)

internal fun instantOf(epochSecond: Long, nano: Int): Instant =
    Instant.ofEpochSecond(epochSecond, nano.toLong())
