package com.fperror404.data.local.mapper

import com.fperror404.data.local.entity.AssetEntity
import com.fperror404.data.local.entity.EvidenceEntity
import com.fperror404.data.local.entity.ExcludedFindingEntity
import com.fperror404.data.local.entity.FindingEntity
import com.fperror404.data.local.entity.ProviderResultEntity
import com.fperror404.data.local.entity.RiskAssessmentEntity
import com.fperror404.data.local.entity.RiskContributionEntity
import com.fperror404.data.local.entity.ScanRunEntity
import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.AssetType
import com.fperror404.domain.model.Confidence
import com.fperror404.domain.model.Evidence
import com.fperror404.domain.model.EvidenceType
import com.fperror404.domain.model.ExcludedFinding
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.IpGeolocation
import com.fperror404.domain.model.IpLookupStatus
import com.fperror404.domain.model.FindingCategory
import com.fperror404.domain.model.ProviderExecutionStatus
import com.fperror404.domain.model.ProviderResult
import com.fperror404.domain.model.RiskAssessment
import com.fperror404.domain.model.RiskContribution
import com.fperror404.domain.model.RiskExclusionReason
import com.fperror404.domain.model.RiskLevel
import com.fperror404.domain.model.ScanRun
import com.fperror404.domain.model.ScanStatus
import com.fperror404.domain.model.Severity
import com.fperror404.domain.model.ValidationStatus
import java.time.Instant

internal fun AssetEntity.toDomain(): AssetReference = AssetReference(
    id = id,
    type = AssetType.valueOf(type),
    value = value,
    normalizedValue = normalizedValue,
    ipGeolocation = if (listOf(geoCountry, geoCity, geoIsp, geoTimezone).any { !it.isNullOrBlank() }) {
        IpGeolocation(
            country = geoCountry,
            city = geoCity,
            isp = geoIsp,
            timezone = geoTimezone,
        )
    } else {
        null
    },
    ipLookupStatus = IpLookupStatus.valueOf(ipLookupStatus),
    ipLookupAt = ipLookupAtEpochMillis?.let(Instant::ofEpochMilli),
)

internal fun AssetReference.toEntity(nowEpochMillis: Long): AssetEntity = AssetEntity(
    id = id,
    type = type.name,
    value = value,
    normalizedValue = normalizedValue,
    createdAtEpochMillis = nowEpochMillis,
    updatedAtEpochMillis = nowEpochMillis,
    geoCountry = ipGeolocation?.country,
    geoCity = ipGeolocation?.city,
    geoIsp = ipGeolocation?.isp,
    geoTimezone = ipGeolocation?.timezone,
    ipLookupStatus = ipLookupStatus.name,
    ipLookupAtEpochMillis = ipLookupAt?.toEpochMilli(),
)

internal fun AssetEntity.updateFrom(asset: AssetReference, nowEpochMillis: Long): AssetEntity =
    copy(value = asset.value, updatedAtEpochMillis = nowEpochMillis)

internal fun ScanRun.toEntity(): ScanRunEntity {
    val start = startedAt.toParts()
    val finish = finishedAt?.toParts()
    return ScanRunEntity(
        id = id,
        assetId = assetId,
        status = status.name,
        startedAtEpochSecond = start.epochSecond,
        startedAtNano = start.nano,
        finishedAtEpochSecond = finish?.epochSecond,
        finishedAtNano = finish?.nano,
        errorSummary = errorSummary,
    )
}

internal fun ScanRunEntity.toDomain(): ScanRun {
    val finish = when {
        finishedAtEpochSecond == null && finishedAtNano == null -> null
        finishedAtEpochSecond != null && finishedAtNano != null ->
            instantOf(finishedAtEpochSecond, finishedAtNano)
        else -> error("Corrupt scan run timestamp pair for '$id'.")
    }
    return ScanRun(
        id = id,
        assetId = assetId,
        status = ScanStatus.valueOf(status),
        startedAt = instantOf(startedAtEpochSecond, startedAtNano),
        finishedAt = finish,
        errorSummary = errorSummary,
    )
}

internal fun ProviderResult.toEntity(): ProviderResultEntity {
    val observed = observedAt.toParts()
    return ProviderResultEntity(
        id = id,
        scanRunId = scanRunId,
        providerId = providerId,
        status = status.name,
        observedAtEpochSecond = observed.epochSecond,
        observedAtNano = observed.nano,
        summary = summary,
        errorCode = errorCode,
        durationMillis = durationMillis,
    )
}

internal fun ProviderResultEntity.toDomain(): ProviderResult = ProviderResult(
    id = id,
    scanRunId = scanRunId,
    providerId = providerId,
    status = ProviderExecutionStatus.valueOf(status),
    observedAt = instantOf(observedAtEpochSecond, observedAtNano),
    summary = summary,
    errorCode = errorCode,
    durationMillis = durationMillis,
)

internal fun Finding.toEntity(): FindingEntity {
    val detected = detectedAt.toParts()
    return FindingEntity(
        id = id,
        assetId = assetId,
        category = category.name,
        title = title,
        description = description,
        severity = severity.name,
        confidence = confidence.value,
        detectedAtEpochSecond = detected.epochSecond,
        detectedAtNano = detected.nano,
    )
}

internal fun FindingEntity.toDomain(evidenceIds: Set<String>): Finding = Finding(
    id = id,
    assetId = assetId,
    category = FindingCategory.valueOf(category),
    title = title,
    description = description,
    severity = Severity.valueOf(severity),
    confidence = Confidence.of(confidence),
    evidenceIds = evidenceIds,
    detectedAt = instantOf(detectedAtEpochSecond, detectedAtNano),
)

internal fun Evidence.toEntity(): EvidenceEntity {
    val observed = observedAt.toParts()
    return EvidenceEntity(
        id = id,
        findingId = findingId,
        sourceId = sourceId,
        type = type.name,
        summary = summary,
        observedAtEpochSecond = observed.epochSecond,
        observedAtNano = observed.nano,
        validationStatus = validationStatus.name,
        rawReference = rawReference,
    )
}

internal fun EvidenceEntity.toDomain(): Evidence = Evidence(
    id = id,
    findingId = findingId,
    sourceId = sourceId,
    type = EvidenceType.valueOf(type),
    summary = summary,
    observedAt = instantOf(observedAtEpochSecond, observedAtNano),
    validationStatus = ValidationStatus.valueOf(validationStatus),
    rawReference = rawReference,
)

internal fun RiskAssessment.toEntity(scanRunId: String): RiskAssessmentEntity {
    val assessed = assessedAt.toParts()
    return RiskAssessmentEntity(
        id = id,
        assetId = assetId,
        scanRunId = scanRunId,
        score = score,
        level = level.name,
        algorithmVersion = algorithmVersion,
        assessedAtEpochSecond = assessed.epochSecond,
        assessedAtNano = assessed.nano,
    )
}

internal fun RiskAssessmentEntity.toDomain(
    contributionRows: List<RiskContributionEntity>,
    exclusionRows: List<ExcludedFindingEntity>,
): RiskAssessment = RiskAssessment(
    id = id,
    assetId = assetId,
    score = score,
    level = RiskLevel.valueOf(level),
    contributions = contributionRows.map {
        RiskContribution(
            findingId = it.findingId,
            severity = Severity.valueOf(it.severity),
            confidence = Confidence.of(it.confidence),
            effectiveScore = it.effectiveScore,
        )
    },
    exclusions = exclusionRows.map {
        ExcludedFinding(
            findingId = it.findingId,
            reason = RiskExclusionReason.valueOf(it.reason),
        )
    },
    algorithmVersion = algorithmVersion,
    assessedAt = instantOf(assessedAtEpochSecond, assessedAtNano),
)

internal fun RiskAssessment.toContributionEntities(): List<RiskContributionEntity> =
    contributions.map {
        RiskContributionEntity(
            assessmentId = id,
            findingId = it.findingId,
            severity = it.severity.name,
            confidence = it.confidence.value,
            effectiveScore = it.effectiveScore,
        )
    }

internal fun RiskAssessment.toExcludedFindingEntities(): List<ExcludedFindingEntity> =
    exclusions.map {
        ExcludedFindingEntity(
            assessmentId = id,
            findingId = it.findingId,
            reason = it.reason.name,
        )
    }
