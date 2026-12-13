package com.fperror404.domain.model

/** Complete, internally consistent persistence unit for one scan execution. */
data class ScanResultBundle(
    val asset: AssetReference,
    val scanRun: ScanRun,
    val providerResults: List<ProviderResult>,
    val findings: List<Finding>,
    val evidence: List<Evidence>,
    val riskAssessment: RiskAssessment? = null,
) {
    init {
        require(scanRun.assetId == asset.id) {
            "Scan run must reference the bundle asset."
        }
        require(providerResults.all { it.scanRunId == scanRun.id }) {
            "Every provider result must reference the bundle scan run."
        }
        require(providerResults.map { it.id }.distinct().size == providerResults.size) {
            "Provider result ids must be unique within a scan bundle."
        }
        require(findings.all { it.assetId == asset.id }) {
            "Every finding must belong to the bundle asset."
        }
        require(findings.map { it.id }.distinct().size == findings.size) {
            "Finding ids must be unique within a scan bundle."
        }
        require(evidence.map { it.id }.distinct().size == evidence.size) {
            "Evidence ids must be unique within a scan bundle."
        }

        val findingsById = findings.associateBy { it.id }
        val evidenceById = evidence.associateBy { it.id }

        evidence.forEach { record ->
            val finding = findingsById[record.findingId]
                ?: throw IllegalArgumentException(
                    "Evidence '${record.id}' references an unknown finding '${record.findingId}'.",
                )
            require(record.id in finding.evidenceIds) {
                "Evidence '${record.id}' is not referenced by finding '${finding.id}'."
            }
        }

        findings.forEach { finding ->
            val missingIds = finding.evidenceIds - evidenceById.keys
            require(missingIds.isEmpty()) {
                "Finding '${finding.id}' references missing evidence: ${missingIds.sorted()}."
            }
        }

        riskAssessment?.let { assessment ->
            require(assessment.assetId == asset.id) {
                "Risk assessment must belong to the bundle asset."
            }
            val assessedFindingIds =
                (assessment.contributions.map { it.findingId } +
                    assessment.exclusions.map { it.findingId }).toSet()
            require(assessedFindingIds == findingsById.keys) {
                "Risk assessment must account for every finding in the scan bundle."
            }
        }
    }
}
