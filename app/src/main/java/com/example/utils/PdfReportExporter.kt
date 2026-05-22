package com.example.utils

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.models.FileMetadata
import com.example.models.StreamType
import com.example.models.SupportState
import com.example.models.TrackDiagnostic
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

object PdfReportExporter {

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
        return String.format(Locale.US, "%.2f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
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

    fun exportToPdf(context: Context, metadata: FileMetadata, tracks: List<TrackDiagnostic>): Uri? {
        val pdfDocument = PdfDocument()
        val pageWidth = 595 // A4 Width in PostScript points
        val pageHeight = 842 // A4 Height in PostScript points
        var pageNum = 1

        var currentBuilder = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum)
        var currentPage = pdfDocument.startPage(currentBuilder.create())
        var canvas = currentPage.canvas

        // Define beautiful paint brushes
        val titlePaint = Paint().apply {
            color = Color.parseColor("#0F172A") // Slate 900
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 20f
            isAntiAlias = true
        }

        val subtitlePaint = Paint().apply {
            color = Color.parseColor("#475569") // Slate 600
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 10f
            isAntiAlias = true
        }

        val h1Paint = Paint().apply {
            color = Color.parseColor("#0F172A") // Slate 900
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 13f
            isAntiAlias = true
        }

        val bodyBoldPaint = Paint().apply {
            color = Color.parseColor("#334155") // Slate 700
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 9.5f
            isAntiAlias = true
        }

        val bodyPaint = Paint().apply {
            color = Color.parseColor("#475569") // Slate 600
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 9.5f
            isAntiAlias = true
        }

        val bodySmallGreyPaint = Paint().apply {
            color = Color.parseColor("#94A3B8") // Slate 400
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 8f
            isAntiAlias = true
        }

        val pillTextPaint = Paint().apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8f
            isAntiAlias = true
        }

        val bgCardPaint = Paint().apply {
            color = Color.parseColor("#F8FAFC") // Slate 50
            style = Paint.Style.FILL
        }

        val borderPaint = Paint().apply {
            color = Color.parseColor("#E2E8F0") // Slate 200
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }

        val accentColorPaint = Paint().apply {
            color = Color.parseColor("#14B8A6") // Teal 500
            style = Paint.Style.FILL
        }

        var yPos = 50f

        fun drawHeader(canvas: Canvas) {
            // Background branding header
            canvas.drawRect(35f, yPos, 45f, yPos + 38f, accentColorPaint)
            
            canvas.drawText("CODEC DIAGNOSTIC REPORT", 55f, yPos + 18f, titlePaint)
            canvas.drawText("Hardware & Software Playback Compatibility Diagnostics for Media Streams", 55f, yPos + 34f, subtitlePaint)
            
            // Thin divider
            yPos += 48f
            canvas.drawLine(35f, yPos, (pageWidth - 35).toFloat(), yPos, borderPaint)
            yPos += 20f
        }

        fun addNewPage() {
            pdfDocument.finishPage(currentPage)
            pageNum++
            currentBuilder = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum)
            currentPage = pdfDocument.startPage(currentBuilder.create())
            canvas = currentPage.canvas
            yPos = 50f
            drawHeader(canvas)
        }

        // Draw Cover/Initial page header
        drawHeader(canvas)

        // Draw File Metadata Section
        canvas.drawText("1. FILE CONTAINER SUMMARY", 35f, yPos, h1Paint)
        yPos += 12f

        // Metadata box
        val boxHeight = 85f
        canvas.drawRect(35f, yPos, (pageWidth - 35).toFloat(), yPos + boxHeight, bgCardPaint)
        canvas.drawRect(35f, yPos, (pageWidth - 35).toFloat(), yPos + boxHeight, borderPaint)

        val col1X = 50f
        val col2X = 300f
        var textY = yPos + 18f

        // Write container properties
        canvas.drawText("File Name:", col1X, textY, bodyBoldPaint)
        var clippedFileName = metadata.fileName
        if (clippedFileName.length > 40) {
            clippedFileName = clippedFileName.take(37) + "..."
        }
        canvas.drawText(clippedFileName, col1X + 85f, textY, bodyPaint)

        canvas.drawText("Format / Container:", col2X, textY, bodyBoldPaint)
        canvas.drawText(metadata.containerFormat, col2X + 105f, textY, bodyPaint)

        textY += 16f
        canvas.drawText("File Size:", col1X, textY, bodyBoldPaint)
        canvas.drawText(formatSize(metadata.fileSizeInBytes), col1X + 85f, textY, bodyPaint)

        canvas.drawText("Video Duration:", col2X, textY, bodyBoldPaint)
        canvas.drawText(formatDuration(metadata.durationMs), col2X + 105f, textY, bodyPaint)

        textY += 16f
        canvas.drawText("Total Tracks:", col1X, textY, bodyBoldPaint)
        canvas.drawText(tracks.size.toString(), col1X + 85f, textY, bodyPaint)

        canvas.drawText("Overall Bitrate:", col2X, textY, bodyBoldPaint)
        val bitrateKbps = if (metadata.overallBitrateBps > 0) "${metadata.overallBitrateBps / 1000} kbps" else "Inferred from tracks"
        canvas.drawText(bitrateKbps, col2X + 105f, textY, bodyPaint)

        textY += 16f
        canvas.drawText("Source URI:", col1X, textY, bodyBoldPaint)
        var clippedUri = metadata.fileUri
        if (clippedUri.length > 70) clippedUri = clippedUri.take(67) + "..."
        canvas.drawText(clippedUri, col1X + 85f, textY, bodyPaint)

        yPos += boxHeight + 25f

        // Draw Streams Section
        canvas.drawText("2. INDIVIDUAL STREAM DIAGNOSTICS", 35f, yPos, h1Paint)
        yPos += 18f

        // Draw tracks
        for (track in tracks) {
            // Determine size needed for track info Card (dynamic based on type)
            val hasMultilineHdr = track.streamType == StreamType.VIDEO && track.hdrFormat?.contains("\n") == true
            val neededHeight = if (track.streamType == StreamType.VIDEO) {
                if (hasMultilineHdr) 175f else 155f
            } else if (track.streamType == StreamType.AUDIO) {
                125f
            } else {
                80f // Subtitles / Unknown
            }
            if (yPos + neededHeight > pageHeight - 60f) {
                addNewPage()
                yPos += 8f
            }

            // Draw track header & card
            canvas.drawRect(35f, yPos, (pageWidth - 35).toFloat(), yPos + neededHeight, bgCardPaint)
            canvas.drawRect(35f, yPos, (pageWidth - 35).toFloat(), yPos + neededHeight, borderPaint)

            // Left stripe depending on type
            val typeColor = if (track.streamType == StreamType.VIDEO) "#38BDF8" else "#14B8A6" // Sky vs Teal
            val stripePaint = Paint().apply {
                color = Color.parseColor(typeColor)
                style = Paint.Style.FILL
            }
            canvas.drawRect(35f, yPos, 40f, yPos + neededHeight, stripePaint)

            // Title line
            var drawY = yPos + 18f
            canvas.drawText("Track #${track.trackId} — ${track.streamType}", 50f, drawY, h1Paint)

            // Badges (Supported / HW vs SW)
            var pillX = (pageWidth - 45).toFloat()
            // Support pill
            val supColor = if (track.supportState == SupportState.SUPPORTED) "#10B981" else "#EF4444"
            val supLabel = if (track.supportState == SupportState.SUPPORTED) "SUPPORTED" else "UNSUPPORTED"
            val statePaint = Paint().apply {
                color = Color.parseColor(supColor)
                style = Paint.Style.FILL
            }
            val wordLen = bodyBoldPaint.measureText(supLabel)
            canvas.drawRoundRect(pillX - wordLen - 12f, yPos + 8f, pillX, yPos + 22f, 4f, 4f, statePaint)
            canvas.drawText(supLabel, pillX - wordLen - 6f, yPos + 18f, pillTextPaint)
            pillX -= (wordLen + 18f)

            if (track.supportState == SupportState.SUPPORTED && (track.streamType == StreamType.VIDEO || track.streamType == StreamType.AUDIO)) {
                val hwColor = if (track.isHardwareAccelerated == true) "#8B5CF6" else "#F59E0B" // Violet for HW, Amber for SW
                val hwLabel = if (track.isHardwareAccelerated == true) "HARDWARE-ACCELERATED" else "SOFTWARE DECODING"
                val hwPaint = Paint().apply {
                    color = Color.parseColor(hwColor)
                    style = Paint.Style.FILL
                }
                val hwLen = bodyBoldPaint.measureText(hwLabel)
                canvas.drawRoundRect(pillX - hwLen - 12f, yPos + 8f, pillX, yPos + 22f, 4f, 4f, hwPaint)
                canvas.drawText(hwLabel, pillX - hwLen - 6f, yPos + 18f, pillTextPaint)
            }

            drawY += 16f
            // Grid layout
            canvas.drawText("Codec / Format:", 50f, drawY, bodyBoldPaint)
            canvas.drawText(track.codecFriendlyName, 150f, drawY, bodyPaint)

            canvas.drawText("MIME Type:", 340f, drawY, bodyBoldPaint)
            canvas.drawText(track.mimeType, 430f, drawY, bodyPaint)

            drawY += 16f
            if (track.streamType == StreamType.VIDEO) {
                canvas.drawText("Dimensions:", 50f, drawY, bodyBoldPaint)
                val res = if (track.width != null && track.height != null) "${track.width}x${track.height}" else "Unknown"
                canvas.drawText(res, 150f, drawY, bodyPaint)

                canvas.drawText("Frame Rate:", 340f, drawY, bodyBoldPaint)
                val fps = if (track.frameRate != null) String.format(Locale.US, "%.2f fps", track.frameRate) else "Variable"
                canvas.drawText(fps, 430f, drawY, bodyPaint)
            } else if (track.streamType == StreamType.AUDIO) {
                canvas.drawText("Audio Channels:", 50f, drawY, bodyBoldPaint)
                val channels = when (track.channelCount) {
                    null -> "Unknown"
                    1 -> "1.0 (Mono)"
                    2 -> "2.0 (Stereo)"
                    6 -> "5.1 Surround"
                    8 -> "7.1 Surround"
                    16 -> "16 Channels (Dolby Atmos)"
                    else -> "${track.channelCount} Channels"
                }
                canvas.drawText(channels, 150f, drawY, bodyPaint)

                canvas.drawText("Sample Rate:", 340f, drawY, bodyBoldPaint)
                val sr = if (track.sampleRate != null) "${track.sampleRate} Hz" else "Unknown"
                canvas.drawText(sr, 430f, drawY, bodyPaint)
            }

            drawY += 16f
            canvas.drawText("Track Profile:", 50f, drawY, bodyBoldPaint)
            canvas.drawText(track.profile ?: "None / Baseline", 150f, drawY, bodyPaint)

            canvas.drawText("Stream Bitrate:", 340f, drawY, bodyBoldPaint)
            val bit = if (track.bitrateBps != null) "${track.bitrateBps / 1000} kbps" else "Variable / Native"
            canvas.drawText(bit, 430f, drawY, bodyPaint)

            drawY += 16f
            if (track.streamType == StreamType.VIDEO) {
                canvas.drawText("Color Format:", 50f, drawY, bodyBoldPaint)
                canvas.drawText(track.colorFormat ?: "Standard", 150f, drawY, bodyPaint)

                canvas.drawText("Format Level:", 340f, drawY, bodyBoldPaint)
                canvas.drawText(track.level ?: "Standard", 430f, drawY, bodyPaint)

                drawY += 16f
                canvas.drawText("Bit Depth:", 50f, drawY, bodyBoldPaint)
                val bd = if (track.bitDepth != null) "${track.bitDepth} bits" else "Unknown"
                canvas.drawText(bd, 150f, drawY, bodyPaint)

                canvas.drawText("HDR Format:", 340f, drawY, bodyBoldPaint)
                val hdrStr = track.hdrFormat ?: "SDR"
                val hdrLines = hdrStr.split("\n")
                if (hdrLines.size > 1) {
                    canvas.drawText(hdrLines[0], 430f, drawY, bodyPaint)
                    canvas.drawText(hdrLines[1], 430f, drawY + 12f, bodyPaint)
                } else {
                    canvas.drawText(hdrStr, 430f, drawY, bodyPaint)
                }

                drawY += if (hdrLines.size > 1) 28f else 16f
                canvas.drawText("Color Primaries:", 50f, drawY, bodyBoldPaint)
                canvas.drawText(track.colorSpace ?: "BT.709", 150f, drawY, bodyPaint)

                canvas.drawText("Track Language:", 340f, drawY, bodyBoldPaint)
                canvas.drawText(track.language?.uppercase() ?: "UNDEFINED", 430f, drawY, bodyPaint)
            } else {
                canvas.drawText("Track Language:", 50f, drawY, bodyBoldPaint)
                canvas.drawText(track.language?.uppercase() ?: "UNDEFINED", 150f, drawY, bodyPaint)
            }

            if (track.streamType == StreamType.VIDEO || track.streamType == StreamType.AUDIO) {
                drawY += 18f
                // Footer of track cards showing selected core module
                val footerBgPaint = Paint().apply {
                    color = Color.parseColor("#F1F5F9") // Slate 100
                    style = Paint.Style.FILL
                }
                canvas.drawRect(40f, drawY - 9f, (pageWidth - 36).toFloat(), yPos + neededHeight - 1f, footerBgPaint)
                canvas.drawLine(40f, drawY - 9f, (pageWidth - 36).toFloat(), drawY - 9f, borderPaint)

                canvas.drawText("SYSTEM COMPONENT CHOSEN FOR DECODING:", 50f, drawY + 3f, bodySmallGreyPaint)
                val systemDecoder = track.activeDecoderName ?: "NO SUITABLE NATIVE DECODER AVAILABLE ON THIS HARDWARE"
                val decoderLabelPaint = Paint().apply {
                    color = Color.parseColor(if (track.activeDecoderName != null) "#0F172A" else "#EF4444")
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    textSize = 9.5f
                    isAntiAlias = true
                }
                canvas.drawText(systemDecoder, 280f, drawY + 3f, decoderLabelPaint)
            }

            yPos += neededHeight + 15f
        }

        // Draw general summary/advice at the end
        val neededSummaryHeight = 70f
        if (yPos + neededSummaryHeight > pageHeight - 60f) {
            addNewPage()
            yPos += 8f
        }

        canvas.drawRect(35f, yPos, (pageWidth - 35).toFloat(), yPos + neededSummaryHeight, bgCardPaint)
        canvas.drawRect(35f, yPos, (pageWidth - 35).toFloat(), yPos + neededSummaryHeight, borderPaint)

        // Draw warning stripe
        val summaryStripePaint = Paint().apply {
            color = Color.parseColor("#14B8A6")
            style = Paint.Style.FILL
        }
        canvas.drawRect(35f, yPos, 40f, yPos + neededSummaryHeight, summaryStripePaint)

        canvas.drawText("EXECUTIVE OVERVIEW & DISCLOSURE", 50f, yPos + 18f, h1Paint)
        canvas.drawText("All detected streams were checked against native Android MediaCodec infrastructure endpoints.", 50f, yPos + 32f, bodyPaint)
        canvas.drawText("Hardware acceleration availability depends heavily on the chipset device manufacturer architecture and Android version.", 50f, yPos + 44f, bodyPaint)
        canvas.drawText("Unplayable tracks may require software decoders or container transcoding.", 50f, yPos + 56f, bodyPaint)

        // Bottom footer page markers on last page
        yPos = (pageHeight - 45).toFloat()
        canvas.drawLine(35f, yPos, (pageWidth - 35).toFloat(), yPos, borderPaint)
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        canvas.drawText("Codec Analyzer Diagnostics Framework — Report page $pageNum", 35f, yPos + 15f, bodySmallGreyPaint)
        canvas.drawText("Generated on ${sdf.format(Date())}", (pageWidth - 180).toFloat(), yPos + 15f, bodySmallGreyPaint)

        // Close last page
        pdfDocument.finishPage(currentPage)

        // Save file to media store or standard private files, then publish it
        try {
            val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val pdfName = "Codec_Report_${metadata.fileName.replace(".", "_")}_$dateStr.pdf"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Modern Android: Write using MediaStore to public Downloads
                val resolver = context.contentResolver
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, pdfName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/CodecAnalyzer")
                }
                
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                if (uri != null) {
                    val pfd = resolver.openFileDescriptor(uri, "w")
                    pfd?.use {
                        val fos = FileOutputStream(it.fileDescriptor)
                        pdfDocument.writeTo(fos)
                        fos.flush()
                    }
                    return uri
                }
            } else {
                // Older Android / Fallback: Save to app files directory and share it
                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                val file = File(baseDir, pdfName)
                val fos = FileOutputStream(file)
                pdfDocument.writeTo(fos)
                fos.close()
                return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
        } catch (e: Exception) {
            // Error writing pdf
        } finally {
            pdfDocument.close()
        }
        return null
    }

    fun sharePdfReport(context: Context, pdfUri: Uri) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Codec Diagnosis Report"))
    }
}
