package com.example.ui

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.CodecMappingUtils
import com.example.models.FileMetadata
import com.example.models.StreamType
import com.example.models.SupportState
import com.example.models.SystemCodecDetails
import com.example.models.TrackDiagnostic
import com.example.viewmodel.*
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodecAnalyzerApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val systemCodecs by viewModel.systemCodecs.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val codecFilter by viewModel.codecFilter.collectAsStateWithLifecycle()
    val hwSwFilter by viewModel.hwSwFilter.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(0) }
    val tabs = listOf("Track Analyzer", "System Codecs")

    // Handle export state toast reports
    LaunchedEffect(exportState) {
        when (exportState) {
            is ExportState.Success -> {
                val uri = (exportState as ExportState.Success).reportUri
                Toast.makeText(context, "PDF Report Exported Successfully to Downloads!", Toast.LENGTH_LONG).show()
                viewModel.shareReport(context, uri)
                viewModel.resetExportState()
            }
            is ExportState.Error -> {
                val errorMsg = (exportState as ExportState.Error).message
                Toast.makeText(context, "Export Failed: $errorMsg", Toast.LENGTH_LONG).show()
                viewModel.resetExportState()
            }
            else -> {}
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Analytics Icon",
                            tint = Color(0xFF6750A4),
                            modifier = Modifier.size(24.dp)
                        )
                        Column {
                            Text(
                                text = "MediaCore Diag",
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "CODEC ANALYZER & CHIPSET TELEMETRY",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp,
                                color = Color(0xFF6750A4)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.exportDiagnosticsToPdf(context) }) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Export Report",
                            tint = Color(0xFF6750A4)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            // Elegant modern TabRow
            TabRow(
                selectedTabIndex = activeTab,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[activeTab]),
                        color = Color(0xFF6750A4),
                        height = 3.dp
                    )
                },
                divider = {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                }
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = activeTab == index,
                        onClick = { activeTab = index },
                        text = {
                            Text(
                                text = title.uppercase(),
                                fontWeight = if (activeTab == index) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = 0.5.sp,
                                fontSize = 12.sp,
                                modifier = Modifier.testTag("tab_$index")
                            )
                        },
                        selectedContentColor = Color(0xFF6750A4),
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
            ) {
                when (activeTab) {
                    0 -> AnalyzerTab(
                        context = context,
                        state = analysisState,
                        exportState = exportState,
                        viewModel = viewModel
                    )
                    1 -> SystemCodecsTab(
                        codecs = systemCodecs,
                        searchQuery = searchQuery,
                        codecFilter = codecFilter,
                        hwSwFilter = hwSwFilter,
                        viewModel = viewModel
                    )
                }
            }
        }
    }
}

@Composable
fun AnalyzerTab(
    context: Context,
    state: AnalysisState,
    exportState: ExportState,
    viewModel: MainViewModel
) {
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            viewModel.analyzeVideo(context, it)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        when (state) {
            is AnalysisState.Idle -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .testTag("analyzer_idle_view"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Movie Reel Icon Overlay Shape mapping using custom compose drawing
                    Box(
                        modifier = Modifier
                            .size(120.dp)
                            .background(Color(0xFFEADDFF), shape = CircleShape)
                            .border(width = 2.dp, color = Color(0xFF6750A4), shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(70.dp)) {
                            // Draw circular film roll sprocket points
                            val r = size.minDimension / 2f
                            drawCircle(color = Color(0xFF6750A4), radius = r)
                            drawCircle(color = Color(0xFFEADDFF), radius = r * 0.75f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f))
                            drawCircle(color = Color(0xFFFEF7FF), radius = r * 0.25f)
                            
                            // Sprocket hole cuts
                            val sR = r * 0.5f
                            for (angle in 0 until 360 step 60) {
                                val rad = Math.toRadians(angle.toDouble())
                                val cx = (size.width / 2) + Math.cos(rad).toFloat() * sR
                                val cy = (size.height / 2) + Math.sin(rad).toFloat() * sR
                                drawCircle(color = Color(0xFFEADDFF), radius = 6f, center = androidx.compose.ui.geometry.Offset(cx, cy))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Text(
                        text = "READY FOR TELEMETRY",
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                        letterSpacing = 1.sp
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Select a media file from your device. The engine will parse container tracks, match native hardware decoders, and identify platform capabilities.",
                        textAlign = TextAlign.Center,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        onClick = { filePickerLauncher.launch("*/*") },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6750A4)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("select_file_button")
                    ) {
                        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "SELECT MEDIA FILE", 
                            fontWeight = FontWeight.Bold, 
                            color = Color.White,
                            letterSpacing = 1.sp
                        )
                    }
                }
            }

            is AnalysisState.Loading -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.testTag("analyzer_loading_view")
                ) {
                    CircularProgressIndicator(
                        color = Color(0xFF6750A4),
                        strokeWidth = 4.dp,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "EXTRACTING CODEC METADATA...",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Probing system-accelerated decoders...",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
            }

            is AnalysisState.Error -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(16.dp).testTag("analyzer_error_view")
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .background(Color(0xFFFFEAEE), shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Error",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "METADATA PARSE OVERLOAD",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.message,
                        color = Color(0xFFB71C1C),
                        textAlign = TextAlign.Center,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.clearReport() },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onBackground),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text("CANCEL", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                        Button(
                            onClick = { filePickerLauncher.launch("*/*") },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6750A4))
                        ) {
                            Text("TRY ANOTHER FILE", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }

            is AnalysisState.Success -> {
                val metadata = state.metadata
                val tracks = state.tracks

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("analyzer_success_view")
                ) {
                    // Container Metadata Capsule Card
                    Card(
                        modifier = Modifier
                            .fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFEADDFF)),
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, Color(0xFF6750A4).copy(alpha = 0.15f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            // File title & info header
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .background(Color(0xFF6750A4), shape = RoundedCornerShape(14.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "File Type",
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = metadata.fileName,
                                            color = Color(0xFF1D1B20),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Container: ${metadata.containerFormat}",
                                            color = Color(0xFF49454F),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                
                                IconButton(
                                    onClick = { viewModel.clearReport() },
                                    modifier = Modifier
                                        .size(30.dp)
                                        .background(Color.White.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close, 
                                        contentDescription = "Clear", 
                                        tint = Color(0xFF49454F),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))
                            HorizontalDivider(color = Color(0xFF6750A4).copy(alpha = 0.2f))
                            Spacer(modifier = Modifier.height(12.dp))

                            // Grid of properties
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                MiniMetric(
                                    label = "FILE SIZE",
                                    value = formatSize(metadata.fileSizeInBytes)
                                )
                                MiniMetric(
                                    label = "PLAY TIME",
                                    value = formatDuration(metadata.durationMs)
                                )
                                MiniMetric(
                                    label = "TRACK COUNT",
                                    value = "${tracks.size} Stream(s)"
                                )
                                MiniMetric(
                                    label = "BITRATE",
                                    value = if (metadata.overallBitrateBps > 0) "${metadata.overallBitrateBps / 1000} kbps" else "Variable"
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Diagnostic actions row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { viewModel.exportDiagnosticsToPdf(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6750A4)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("export_pdf_button"),
                            enabled = exportState !is ExportState.Generating
                        ) {
                            if (exportState is ExportState.Generating) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            } else {
                                Icon(imageVector = Icons.Default.Share, contentDescription = "Export Report", tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("EXPORT PDF DIAGNOSTICS", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color.White, letterSpacing = 0.5.sp)
                            }
                        }

                        OutlinedButton(
                            onClick = { filePickerLauncher.launch("*/*") },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFCAC4D0)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF6750A4)),
                            modifier = Modifier
                                .weight(0.5f)
                                .height(44.dp)
                        ) {
                            Text("PICK NEW", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF6750A4))
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "DETECTED STREAMS",
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                        color = Color(0xFF6750A4),
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    // Lazy list of diagnostic tracks
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(tracks) { track ->
                            TrackDiagnosticCard(track = track)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrackDiagnosticCard(track: TrackDiagnostic) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFFCAC4D0))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    val streamLabel = if (track.streamType == StreamType.VIDEO) "VIDEO • STREAM #${track.trackId}" else "AUDIO • STREAM #${track.trackId}"
                    Text(
                        text = streamLabel,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = Color(0xFF6750A4),
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = track.codecFriendlyName,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = Color(0xFF1D1B20)
                    )
                }

                // Support state Capsule badge (M3 Success / Danger badge style)
                val isSup = track.supportState == SupportState.SUPPORTED
                val pillBc = if (isSup) Color(0xFFC8E6C9) else Color(0xFFFFCDD2)
                val pillTc = if (isSup) Color(0xFF1B5E20) else Color(0xFFB71C1C)
                val badgeText = if (isSup) "SUPPORTED" else "UNPLAYABLE"
                Box(
                    modifier = Modifier
                        .background(pillBc, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(text = badgeText, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = pillTc)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Main details table
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFFEF7FF), RoundedCornerShape(12.dp))
                    .border(1.dp, Color(0xFFEADDFF), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                DataRow(label = "Codec Component Info", value = track.codecFriendlyName)
                DataRow(label = "Format MIME Type", value = track.mimeType)
                
                track.profile?.let {
                    DataRow(label = "Codec Profile", value = it)
                }

                if (track.streamType == StreamType.VIDEO) {
                    val res = if (track.width != null) "${track.width}x${track.height}" else "Unknown"
                    DataRow(label = "Video Dimensions", value = res)
                    
                    val fps = if (track.frameRate != null) String.format(Locale.US, "%.2f fps", track.frameRate) else "Variable"
                    DataRow(label = "Encoder Framerate", value = fps)
                    
                    track.colorFormat?.let {
                        DataRow(label = "Pixel Format", value = it)
                    }
                    track.level?.let {
                        DataRow(label = "Codec level", value = it)
                    }
                    track.bitDepth?.let {
                        DataRow(label = "Bit Depth", value = "$it bits")
                    }
                    track.hdrFormat?.let {
                        DataRow(label = "HDR Format", value = it)
                    }
                    track.colorSpace?.let {
                        DataRow(label = "Color Primaries", value = it)
                    }
                } else if (track.streamType == StreamType.AUDIO) {
                    val channelLabel = when (track.channelCount) {
                        null -> "Unknown"
                        1 -> "1.0 (Mono)"
                        2 -> "2.0 (Stereo)"
                        6 -> "5.1 Surround"
                        8 -> "7.1 Surround"
                        16 -> "16 Channels (Dolby Atmos)"
                        else -> "${track.channelCount} Channels"
                    }
                    DataRow(label = "Audio Channels", value = channelLabel)
                    
                    val sr = if (track.sampleRate != null) "${track.sampleRate} Hz" else "Unknown"
                    DataRow(label = "Sampling Rate", value = sr)
                }

                val tBit = if (track.bitrateBps != null) "${track.bitrateBps / 1000} kbps" else "Inferred / Variable"
                DataRow(label = "Stream Bitrate", value = tBit)
                
                track.language?.let {
                    DataRow(label = "Muxer Language", value = it.uppercase())
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Diagnostic feedback (which decoder is used, HW or SW)
            if (track.supportState == SupportState.SUPPORTED) {
                if (track.streamType == StreamType.VIDEO || track.streamType == StreamType.AUDIO) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ACTIVE CHIPSET DECODER COMPONENT",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF49454F),
                                letterSpacing = 0.5.sp
                            )

                            // HW vs SW acceleration badge
                            val isHw = track.isHardwareAccelerated == true
                            val badgeClr = if (isHw) Color(0xFF2E7D32) else Color(0xFFF59E0B)
                            val badgeBg = if (isHw) Color(0xFFC8E6C9) else Color(0xFFFFE0B2)
                            val badgeTxt = if (isHw) "HARDWARE-ACCELERATED" else "SOFTWARE DECODING"
                            Box(
                                modifier = Modifier
                                    .background(badgeBg, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(text = badgeTxt, fontWeight = FontWeight.Bold, fontSize = 8.sp, color = badgeClr)
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = track.activeDecoderName ?: "System Default Decoder",
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF1D1B20),
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFF3EDF7), RoundedCornerShape(8.dp))
                                .border(1.dp, Color(0xFFCAC4D0), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )

                        // Alternative decoders installed
                        if (track.availableSystemDecoders.size > 1) {
                            var alternativesExpanded by remember { mutableStateOf(false) }
                            Column(modifier = Modifier.padding(top = 4.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { alternativesExpanded = !alternativesExpanded }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "View other compatible system components (${track.availableSystemDecoders.size - 1})",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF6750A4)
                                    )
                                    Icon(
                                        imageVector = if (alternativesExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expand",
                                        tint = Color(0xFF6750A4),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                
                                AnimatedVisibility(visible = alternativesExpanded) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        track.availableSystemDecoders
                                            .filter { it.name != track.activeDecoderName }
                                            .forEach { alternative ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(Color(0xFFFEF7FF), RoundedCornerShape(6.dp))
                                                        .border(1.dp, Color(0xFFCAC4D0), RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = alternative.name,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 10.sp,
                                                        color = Color(0xFF1D1B20)
                                                    )
                                                    Text(
                                                        text = if (alternative.isHardwareAccelerated) "HW Block" else "SW Block",
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = if (alternative.isHardwareAccelerated) Color(0xFF2E7D32) else Color(0xFFE65100),
                                                        modifier = Modifier
                                                            .background(if (alternative.isHardwareAccelerated) Color(0xFFC8E6C9) else Color(0xFFFFE0B2), RoundedCornerShape(4.dp))
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFFFCDD2), RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFFB71C1C).copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(imageVector = Icons.Default.Warning, contentDescription = "Alert", tint = Color(0xFFB71C1C), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Native playback impossible. No decoder matches MIME codec target constraints specified for this stream.",
                        color = Color(0xFFB71C1C),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
fun SystemCodecsTab(
    codecs: List<SystemCodecDetails>,
    searchQuery: String,
    codecFilter: CodecFilterType,
    hwSwFilter: HwSwFilterType,
    viewModel: MainViewModel
) {
    // Filter the codecs list based on interactive search settings
    val filteredCodecs = remember(codecs, searchQuery, codecFilter, hwSwFilter) {
        codecs.filter { codec ->
            // Search query filter
            val matchesSearch = codec.name.contains(searchQuery, ignoreCase = true) || 
                                codec.supportedMimeTypes.any { it.contains(searchQuery, ignoreCase = true) }
            
            // Encoder / Decoder Filter
            val matchesType = when (codecFilter) {
                CodecFilterType.ALL -> true
                CodecFilterType.DECODER -> !codec.isEncoder
                CodecFilterType.ENCODER -> codec.isEncoder
            }

            // Hardware / Software Filter
            val matchesAcceleration = when (hwSwFilter) {
                HwSwFilterType.ALL -> true
                HwSwFilterType.HARDWARE -> codec.isHardwareAccelerated
                HwSwFilterType.SOFTWARE -> codec.isSoftwareOnly
            }

            matchesSearch && matchesType && matchesAcceleration
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("system_codecs_view")
    ) {
        // Search & Filter Station
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Color(0xFFCAC4D0))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                // Search Field
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    placeholder = { Text("Search codec or format (e.g., avc, aac, hevc)", fontSize = 11.sp, color = Color(0xFF49454F)) },
                    leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = "Search", tint = Color(0xFF49454F), modifier = Modifier.size(16.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(imageVector = Icons.Default.Close, contentDescription = "Clear", tint = Color(0xFF49454F), modifier = Modifier.size(14.dp))
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color(0xFF1D1B20),
                        unfocusedTextColor = Color(0xFF1D1B20),
                        focusedContainerColor = Color(0xFFFEF7FF),
                        unfocusedContainerColor = Color(0xFFFEF7FF),
                        focusedBorderColor = Color(0xFF6750A4),
                        unfocusedBorderColor = Color(0xFFCAC4D0)
                    ),
                    shape = RoundedCornerShape(10.dp),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("codec_search_field")
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Switch Row 1: Codec Type
                Text("COMPONENT FILTER", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6750A4), letterSpacing = 1.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        CodecFilterType.ALL to "ALL",
                        CodecFilterType.DECODER to "DECODERS",
                        CodecFilterType.ENCODER to "ENCODERS"
                    ).forEach { (type, label) ->
                        val isSel = codecFilter == type
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSel) Color(0xFF6750A4) else Color(0xFFF3EDF7))
                                .border(1.dp, if (isSel) Color(0xFF6750A4) else Color(0xFFCAC4D0), RoundedCornerShape(6.dp))
                                .clickable { viewModel.setCodecFilter(type) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = label, fontWeight = FontWeight.ExtraBold, fontSize = 8.sp, color = if (isSel) Color.White else Color(0xFF49454F))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Switch Row 2: Chipset Mode
                Text("ACCELERATION FILTER", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6750A4), letterSpacing = 1.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        HwSwFilterType.ALL to "ANY BLOCK",
                        HwSwFilterType.HARDWARE to "HARDWARE",
                        HwSwFilterType.SOFTWARE to "SOFTWARE ONLY"
                    ).forEach { (type, label) ->
                        val isSel = hwSwFilter == type
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSel) Color(0xFF6750A4) else Color(0xFFF3EDF7))
                                .border(1.dp, if (isSel) Color(0xFF6750A4) else Color(0xFFCAC4D0), RoundedCornerShape(6.dp))
                                .clickable { viewModel.setHwSwFilter(type) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = label, fontWeight = FontWeight.ExtraBold, fontSize = 8.sp, color = if (isSel) Color.White else Color(0xFF49454F))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Count display
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CHIPSET DRIVERS (${filteredCodecs.size} MATCHED)",
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
                color = Color(0xFF6750A4)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Main Codec Grid List
        if (filteredCodecs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(imageVector = Icons.Default.Info, contentDescription = "No Results", tint = Color(0xFF64748B), modifier = Modifier.size(36.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = "No system codecs match filters", color = Color(0xFF64748B), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredCodecs) { codec ->
                    SystemCodecCard(codec = codec)
                }
            }
        }
    }
}

@Composable
fun SystemCodecCard(codec: SystemCodecDetails) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFFCAC4D0))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(14.dp)
        ) {
            // Summary row 1
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Name (monospace)
                Text(
                    text = codec.name,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = Color(0xFF1D1B20),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                // HW vs SW badging on chipset
                val isHw = codec.isHardwareAccelerated
                val hwClr = if (isHw) Color(0xFF2E7D32) else Color(0xFFE65100)
                val hwBg = if (isHw) Color(0xFFC8E6C9) else Color(0xFFFFE0B2)
                val hwTxt = if (isHw) "HARDWARE" else "SOFTWARE"
                Box(
                    modifier = Modifier
                        .background(hwBg, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(text = hwTxt, fontWeight = FontWeight.ExtraBold, fontSize = 7.sp, color = hwClr)
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Encoder vs Decoder badge
                val encClr = if (codec.isEncoder) Color(0xFF1976D2) else Color(0xFF800080)
                val encBg = if (codec.isEncoder) Color(0xFFBBDEFB) else Color(0xFFEADDFF)
                val encTxt = if (codec.isEncoder) "ENCODER" else "DECODER"
                Box(
                    modifier = Modifier
                        .background(encBg, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(text = encTxt, fontWeight = FontWeight.ExtraBold, fontSize = 7.sp, color = encClr)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Main support MIME formats inline
            Text(
                text = codec.supportedMimeTypes.joinToString(separator = "  |  ") {
                    CodecMappingUtils.getFriendlyCodecName(it)
                },
                color = Color(0xFF6750A4),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Expanded specs list
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .background(Color(0xFFFEF7FF), RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFFEADDFF), RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    codec.supportedMimeTypes.forEach { mime ->
                        val caps = codec.mimeTypeDetails[mime]
                        Text(
                            text = "MIME TYPE: $mime",
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.5.sp,
                            color = Color(0xFF49454F),
                            letterSpacing = 0.5.sp
                        )
                        
                        // Show details
                        if (caps != null) {
                            Column(modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 6.dp)) {
                                if (caps.maxChannelsOrResolution != null) {
                                    SystemSpecRow(
                                        label = if (codec.isEncoder) "Max Encoding Grid" else "Max Decoding Grid/Caps",
                                        value = caps.maxChannelsOrResolution
                                    )
                                }
                                if (caps.maxBitrate != null && caps.maxBitrate > 0) {
                                    SystemSpecRow(
                                        label = "Max Bitrate Channel Limit",
                                        value = "${caps.maxBitrate / 1000} kbps"
                                    )
                                }
                                if (caps.profiles.isNotEmpty()) {
                                    SystemSpecRow(
                                        label = "System Profiles Enabled",
                                        value = caps.profiles.take(6).joinToString(", ")
                                    )
                                }
                                if (caps.colorFormats.isNotEmpty()) {
                                    SystemSpecRow(
                                        label = "Color Matrices Supported",
                                        value = caps.colorFormats.take(4).joinToString(", ")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SystemSpecRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 8.sp, color = Color(0xFF49454F), weight = 0.4f)
        Text(text = value, fontSize = 8.sp, color = Color(0xFF1D1B20), weight = 0.6f, align = TextAlign.End)
    }
}

// Composables with wrappers to prevent text alignment errors or crashes
@Composable
fun Text(text: String, fontSize: androidx.compose.ui.unit.TextUnit, color: Color, weight: Float, align: TextAlign = TextAlign.Start) {
    Box(modifier = Modifier.fillMaxWidth(weight)) {
        Text(
            text = text,
            fontSize = fontSize,
            color = color,
            textAlign = align,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun MiniMetric(label: String, value: String) {
    Column(
        modifier = Modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontSize = 7.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFF49454F),
            letterSpacing = 0.5.sp
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1D1B20)
        )
    }
}

@Composable
fun DataRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF49454F),
            modifier = Modifier.padding(top = 1.dp)
        )
        Text(
            text = value,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1D1B20),
            textAlign = TextAlign.End,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp).weight(1f)
        )
    }
}

// Helpers for formatted file properties
private fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
    return String.format(Locale.US, "%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}

private fun formatDuration(ms: Long): String {
    val sec = (ms / 1000) % 60
    val min = (ms / (1000 * 60)) % 60
    val hr = (ms / (1000 * 60 * 60))
    return if (hr > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hr, min, sec)
    } else {
        String.format(Locale.US, "%02d:%02d", min, sec)
    }
}
