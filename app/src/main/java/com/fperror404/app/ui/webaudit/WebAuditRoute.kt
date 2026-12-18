package com.fperror404.app.ui.webaudit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun WebAuditRoute(
    auditViewModel: WebAuditViewModel = viewModel(),
) {
    val state by auditViewModel.uiState.collectAsStateWithLifecycle()
    WebAuditScreen(
        state = state,
        onTargetChanged = auditViewModel::onTargetChanged,
        onAuthorizationChanged = auditViewModel::onAuthorizationChanged,
        onLabModeChanged = auditViewModel::onLabModeChanged,
        onAudit = auditViewModel::audit,
        onCancel = auditViewModel::cancelAudit,
        onRetrySave = auditViewModel::retrySave,
    )
}
