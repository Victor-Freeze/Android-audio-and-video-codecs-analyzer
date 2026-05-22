package com.example.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.models.FileMetadata
import com.example.models.SystemCodecDetails
import com.example.models.TrackDiagnostic
import com.example.utils.MediaAnalyzer
import com.example.utils.PdfReportExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class AnalysisState {
    object Idle : AnalysisState()
    object Loading : AnalysisState()
    data class Success(val metadata: FileMetadata, val tracks: List<TrackDiagnostic>) : AnalysisState()
    data class Error(val message: String) : AnalysisState()
}

sealed class ExportState {
    object Idle : ExportState()
    object Generating : ExportState()
    data class Success(val reportUri: Uri) : ExportState()
    data class Error(val message: String) : ExportState()
}

enum class CodecFilterType {
    ALL,
    DECODER,
    ENCODER
}

enum class HwSwFilterType {
    ALL,
    HARDWARE,
    SOFTWARE
}

class MainViewModel : ViewModel() {

    private val _analysisState = MutableStateFlow<AnalysisState>(AnalysisState.Idle)
    val analysisState: StateFlow<AnalysisState> = _analysisState.asStateFlow()

    private val _systemCodecs = MutableStateFlow<List<SystemCodecDetails>>(emptyList())
    val systemCodecs: StateFlow<List<SystemCodecDetails>> = _systemCodecs.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _codecFilter = MutableStateFlow(CodecFilterType.ALL)
    val codecFilter: StateFlow<CodecFilterType> = _codecFilter.asStateFlow()

    private val _hwSwFilter = MutableStateFlow(HwSwFilterType.ALL)
    val hwSwFilter: StateFlow<HwSwFilterType> = _hwSwFilter.asStateFlow()

    private val _exportState = MutableStateFlow<ExportState>(ExportState.Idle)
    val exportState: StateFlow<ExportState> = _exportState.asStateFlow()

    init {
        loadSystemCodecs()
    }

    private fun loadSystemCodecs() {
        viewModelScope.launch(Dispatchers.IO) {
            val list = MediaAnalyzer.getAllSystemCodecs()
            _systemCodecs.value = list
        }
    }

    fun analyzeVideo(context: Context, uri: Uri) {
        _analysisState.value = AnalysisState.Loading
        _exportState.value = ExportState.Idle
        
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Persist Uri permission if possible (important for selected files across sessions)
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (pe: Exception) {
                    // Ignore: works on standard document picker but can be tricky on some file providers
                }

                val result = MediaAnalyzer.analyzeMediaFile(context, uri)
                if (result.second.isEmpty()) {
                    _analysisState.value = AnalysisState.Error("This file does not contain any valid media tracks or could not be opened by the system parser.")
                } else {
                    _analysisState.value = AnalysisState.Success(result.first, result.second)
                }
            } catch (e: Exception) {
                _analysisState.value = AnalysisState.Error(e.localizedMessage ?: "Unknown analysis error occurred while reading stream metadata.")
            }
        }
    }

    fun exportDiagnosticsToPdf(context: Context) {
        val currentAnalysis = _analysisState.value
        if (currentAnalysis !is AnalysisState.Success) {
            _exportState.value = ExportState.Error("Cannot generate PDF: No active successful analysis report exists.")
            return
        }

        _exportState.value = ExportState.Generating
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val reportUri = PdfReportExporter.exportToPdf(
                    context,
                    currentAnalysis.metadata,
                    currentAnalysis.tracks
                )
                if (reportUri != null) {
                    _exportState.value = ExportState.Success(reportUri)
                } else {
                    _exportState.value = ExportState.Error("Failed to write document payload. Please verify system storage availability.")
                }
            } catch (e: Exception) {
                _exportState.value = ExportState.Error("Error exporting PDF: ${e.localizedMessage}")
            }
        }
    }

    fun shareReport(context: Context, uri: Uri) {
        try {
            PdfReportExporter.sharePdfReport(context, uri)
        } catch (e: Exception) {
            // Error sharing
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setCodecFilter(filter: CodecFilterType) {
        _codecFilter.value = filter
    }

    fun setHwSwFilter(filter: HwSwFilterType) {
        _hwSwFilter.value = filter
    }

    fun resetExportState() {
        _exportState.value = ExportState.Idle
    }

    fun clearReport() {
        _analysisState.value = AnalysisState.Idle
        _exportState.value = ExportState.Idle
    }
}
