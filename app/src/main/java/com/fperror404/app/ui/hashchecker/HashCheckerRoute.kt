package com.fperror404.app.ui.hashchecker

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

@Composable
fun HashCheckerRoute() {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val viewModel: HashCheckerViewModel = viewModel(
        factory = viewModelFactory {
            initializer { HashCheckerViewModel(ContentResolverFileHasher(appContext.contentResolver)) }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.onFileSelected(uri)
    }

    HashCheckerScreen(
        selectedFile = state.selectedFile,
        isHashing = state.isHashing,
        errorMessage = state.errorMessage,
        onPickFile = { filePicker.launch("*/*") },
        onCopyHash = {
            val hash = state.selectedFile?.sha256
            if (!hash.isNullOrBlank()) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                    as? ClipboardManager
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText(HASH_CLIP_LABEL, hash))
                    Toast.makeText(context, "SHA-256 copied to clipboard.", Toast.LENGTH_SHORT)
                        .show()
                } else {
                    Toast.makeText(context, "Clipboard is unavailable.", Toast.LENGTH_SHORT).show()
                }
            }
        },
    )
}

private const val HASH_CLIP_LABEL = "FP-ERROR404 SHA-256"
