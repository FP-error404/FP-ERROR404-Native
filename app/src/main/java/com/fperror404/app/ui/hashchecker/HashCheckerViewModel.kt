package com.fperror404.app.ui.hashchecker

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fperror404.app.security.calculateSha256
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal data class HashCheckerUiState(
    val selectedFile: SelectedFileHash? = null,
    val isHashing: Boolean = false,
    val errorMessage: String? = null,
)

internal interface FileHasher {
    suspend fun hash(uri: Uri): SelectedFileHash
}

/** Hashes a document picked through the system file picker. Must run on a background dispatcher. */
internal class ContentResolverFileHasher(
    private val contentResolver: ContentResolver,
) : FileHasher {
    override suspend fun hash(uri: Uri): SelectedFileHash {
        val displayName = queryFileName(uri)
        val inputStream = contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open the selected file.")
        val digestResult = calculateSha256(inputStream)
        return SelectedFileHash(
            name = displayName,
            sizeBytes = digestResult.bytesRead,
            sha256 = digestResult.hexDigest,
        )
    }

    private fun queryFileName(uri: Uri): String {
        val displayName = try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0) cursor.getString(nameIndex) else null
                    } else {
                        null
                    }
                }
        } catch (_: RuntimeException) {
            // Some document providers do not expose metadata; use the URI fallback below.
            null
        }

        return displayName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Selected file"
    }
}

/** Owns hashing state and the hashing job, so both survive configuration changes. */
internal class HashCheckerViewModel(
    private val hasher: FileHasher,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _uiState = MutableStateFlow(HashCheckerUiState())
    val uiState: StateFlow<HashCheckerUiState> = _uiState.asStateFlow()

    private var hashJob: Job? = null

    fun onFileSelected(uri: Uri) {
        startHashing { hasher.hash(uri) }
    }

    /** Cancels any running job and starts a new one; only the newest request may update the state. */
    internal fun startHashing(work: suspend () -> SelectedFileHash) {
        hashJob?.cancel()
        _uiState.value = HashCheckerUiState(isHashing = true)
        hashJob = viewModelScope.launch {
            try {
                val result = withContext(ioDispatcher) { work() }
                _uiState.update { it.copy(selectedFile = result, isHashing = false, errorMessage = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                _uiState.update { it.copy(isHashing = false, errorMessage = exception.toUserMessage()) }
            }
        }
    }

    private fun Exception.toUserMessage(): String = when (this) {
        is SecurityException -> "Permission to read this file was denied. Please select it again."
        is IOException -> message ?: "The selected file could not be read."
        else -> "Hash calculation failed: ${message ?: "unexpected error"}"
    }
}
