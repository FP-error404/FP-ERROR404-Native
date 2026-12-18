package com.fperror404.data.local.mapper

import com.fperror404.data.local.entity.SpamLogEntity
import com.fperror404.domain.model.BlockedNotificationLog

internal fun SpamLogEntity.toDomain(): BlockedNotificationLog = BlockedNotificationLog(
    id = id,
    sender = sender,
    snippet = snippet,
    timestamp = timestamp,
)
