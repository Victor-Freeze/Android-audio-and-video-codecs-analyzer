package com.example.utils

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.models.*
import java.io.InputStream

object MediaAnalyzer {

    fun isHardwareDecoderFallback(info: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isHardwareAccelerated
        }
        val name = info.name.lowercase()
        val isSoftware = name.startsWith("omx.google.") || 
                         name.startsWith("c2.google.") || 
                         name.startsWith("c2.android.") || 
                         name.contains(".sw.") || 
                         name.contains("google") || 
                         name.contains("android") && !name.contains("hardware")
        return !isSoftware
    }

    fun isSoftwareOnlyFallback(info: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isSoftwareOnly
        }
        return !isHardwareDecoderFallback(info)
    }

    // List all codecs on the system
    fun getAllSystemCodecs(): List<SystemCodecDetails> {
        val results = mutableListOf<SystemCodecDetails>()
        try {
            val codecList = MediaCodecList(MediaCodecList.ALL_CODECS)
            for (info in codecList.codecInfos) {
                val name = info.name
                val isEncoder = info.isEncoder
                val isHw = isHardwareDecoderFallback(info)
                val isSw = isSoftwareOnlyFallback(info)
                val supportedTypes = info.supportedTypes.toList()
                val mimeDetails = mutableMapOf<String, MimeTypeCapabilities>()

                for (type in supportedTypes) {
                    try {
                        val caps = info.getCapabilitiesForType(type)
                        val profiles = caps.profileLevels?.map { 
                            CodecMappingUtils.getFriendlyProfile(type, it.profile) 
                        }?.distinct() ?: emptyList()
                        
                        val colors = caps.colorFormats?.map { 
                            CodecMappingUtils.getFriendlyColorFormat(it) 
                        }?.distinct() ?: emptyList()

                        var maxBitrate: Int? = null
                        var extraInfo: String? = null

                        try {
                            if (caps.videoCapabilities != null) {
                                val videocaps = caps.videoCapabilities
                                maxBitrate = videocaps?.bitrateRange?.upper
                                val maxW = videocaps?.supportedWidths?.upper ?: 1920
                                val maxH = videocaps?.supportedHeights?.upper ?: 1080
                                extraInfo = "${maxW}x${maxH}"
                            } else if (caps.audioCapabilities != null) {
                                val audiocaps = caps.audioCapabilities
                                maxBitrate = audiocaps?.bitrateRange?.upper
                                extraInfo = "Max Channels: ${audiocaps?.maxInputChannelCount}"
                            }
                        } catch (ce: Exception) {
                            // Suppress internal capability issues
                        }

                        mimeDetails[type] = MimeTypeCapabilities(
                            profiles = profiles,
                            colorFormats = colors,
                            maxBitrate = maxBitrate,
                            maxChannelsOrResolution = extraInfo
                        )
                    } catch (e: Exception) {
                        mimeDetails[type] = MimeTypeCapabilities(emptyList(), emptyList(), null, null)
                    }
                }

                results.add(SystemCodecDetails(
                    name = name,
                    isEncoder = isEncoder,
                    isHardwareAccelerated = isHw,
                    isSoftwareOnly = isSw,
                    supportedMimeTypes = supportedTypes,
                    mimeTypeDetails = mimeDetails
                ))
            }
        } catch (getEx: Exception) {
            // Safe fallback
        }
        return results.sortedWith(compareBy({ it.isEncoder }, { !it.isHardwareAccelerated }, { it.name }))
    }

    // Extract details of a media file via Uri
    fun analyzeMediaFile(context: Context, uri: Uri): Pair<FileMetadata, List<TrackDiagnostic>> {
        val mMetadataPair = getFileNameAndSize(context, uri)
        val fileName = mMetadataPair.first
        val fileSize = mMetadataPair.second

        var durationMs = 0L
        var totalBitrate = 0L
        var containerFormat = "Unknown"

        // Use MediaMetadataRetriever for general container properties
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            if (durStr != null) {
                durationMs = durStr.toLongOrNull() ?: 0L
            }
            val bitStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
            if (bitStr != null) {
                totalBitrate = bitStr.toLongOrNull() ?: 0L
            }
            containerFormat = retriever.extractMetadata(12) ?: "Unknown Container"
        } catch (e: Exception) {
            // MediaMetadataRetriever may fail on some file formats
        } finally {
            try {
                retriever.release()
            } catch (ex: Exception) {}
        }

        // Use MediaExtractor to inspect actual track specifications
        val extractor = MediaExtractor()
        val tracks = mutableListOf<TrackDiagnostic>()
        try {
            extractor.setDataSource(context, uri, null)
            val trackCount = extractor.trackCount
            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue

                // Check stream type (Only analyze video and audio streams)
                val type = when {
                    mime.startsWith("video/", ignoreCase = true) -> StreamType.VIDEO
                    mime.startsWith("audio/", ignoreCase = true) -> StreamType.AUDIO
                    else -> continue // Skip subtitles, text, and other non-audio/video streams
                }

                val language = safeGetString(format, MediaFormat.KEY_LANGUAGE)
                val trackDuration = safeGetLong(format, MediaFormat.KEY_DURATION)?.let { it / 1000L } // microseconds to ms
                val trackBitrate = safeGetInteger(format, MediaFormat.KEY_BIT_RATE)?.toLong()

                // Gather details specific to Video or Audio
                var width: Int? = null
                var height: Int? = null
                var frameRate: Float? = null
                var colorFormat: String? = null
                var profileStr: String? = null
                var levelStr: String? = null
                var channelCount: Int? = null
                var sampleRate: Int? = null

                if (type == StreamType.VIDEO) {
                    width = safeGetInteger(format, MediaFormat.KEY_WIDTH)
                    height = safeGetInteger(format, MediaFormat.KEY_HEIGHT)
                    frameRate = safeGetFrameRate(format)
                    
                    val colorFmtVal = safeGetInteger(format, MediaFormat.KEY_COLOR_FORMAT)
                    if (colorFmtVal != null) {
                        colorFormat = CodecMappingUtils.getFriendlyColorFormat(colorFmtVal)
                    }
                    
                    val profileVal = safeGetInteger(format, MediaFormat.KEY_PROFILE)
                    if (profileVal != null) {
                        profileStr = CodecMappingUtils.getFriendlyProfile(mime, profileVal)
                    }
                    val lvelVal = safeGetInteger(format, MediaFormat.KEY_LEVEL)
                    if (lvelVal != null) {
                        levelStr = "Level $lvelVal"
                    }
                } else if (type == StreamType.AUDIO) {
                    channelCount = safeGetInteger(format, MediaFormat.KEY_CHANNEL_COUNT)
                    sampleRate = safeGetInteger(format, MediaFormat.KEY_SAMPLE_RATE)
                    
                    val profileVal = safeGetInteger(format, MediaFormat.KEY_PROFILE)
                    if (profileVal != null) {
                        profileStr = CodecMappingUtils.getFriendlyProfile(mime, profileVal)
                    }
                }

                // Analyze system-supporting decoders for this track (only for audio and video)
                var activeDecoderName: String? = null
                var isHw: Boolean? = null
                var isSwOnly: Boolean? = null
                var supportState = SupportState.NOT_SUPPORTED
                val availableCandidates = mutableListOf<SystemCodecDetails>()

                if (type == StreamType.VIDEO || type == StreamType.AUDIO) {
                    try {
                        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
                        activeDecoderName = list.findDecoderForFormat(format)
                        
                        // Fallback track support look-up
                        if (activeDecoderName == null) {
                            val matchingDecoder = list.codecInfos.find { codecInfo ->
                                !codecInfo.isEncoder && codecInfo.supportedTypes.any { it.equals(mime, ignoreCase = true) }
                            }
                            if (matchingDecoder != null) {
                                activeDecoderName = matchingDecoder.name
                            }
                        }

                        if (activeDecoderName != null) {
                            supportState = SupportState.SUPPORTED
                            val matchingDecoder = list.codecInfos.find { it.name == activeDecoderName }
                            if (matchingDecoder != null) {
                                isHw = isHardwareDecoderFallback(matchingDecoder)
                                isSwOnly = isSoftwareOnlyFallback(matchingDecoder)
                            }
                        }

                        // Collect all possible system decoders that can decode this stream's MIME
                        val allRegList = MediaCodecList(MediaCodecList.ALL_CODECS)
                        for (cinfo in allRegList.codecInfos) {
                            if (!cinfo.isEncoder && cinfo.supportedTypes.any { it.equals(mime, ignoreCase = true) }) {
                                availableCandidates.add(
                                    SystemCodecDetails(
                                        name = cinfo.name,
                                        isEncoder = false,
                                        isHardwareAccelerated = isHardwareDecoderFallback(cinfo),
                                        isSoftwareOnly = isSoftwareOnlyFallback(cinfo),
                                        supportedMimeTypes = cinfo.supportedTypes.toList(),
                                        mimeTypeDetails = emptyMap()
                                    )
                                )
                            }
                        }
                    } catch (e: Exception) {
                        // Suppress codec-list errors
                    }
                } else {
                    // Non-audio, video, and image streams are always decoded with software
                    supportState = SupportState.SUPPORTED
                    isHw = false
                    isSwOnly = true
                }

                val (btD, hdrF, colS) = if (type == StreamType.VIDEO) {
                    determineHdrAndColor(format, null, fileName, null)
                } else {
                    Triple(null, null, null)
                }

                tracks.add(
                    TrackDiagnostic(
                        trackId = i,
                        streamType = type,
                        mimeType = mime,
                        codecFriendlyName = CodecMappingUtils.getFriendlyCodecName(mime),
                        language = getFriendlyLanguage(language) ?: language,
                        durationMs = trackDuration ?: (if (durationMs > 0) durationMs else null),
                        bitrateBps = trackBitrate,
                        width = width,
                        height = height,
                        frameRate = frameRate,
                        colorFormat = colorFormat,
                        profile = profileStr,
                        level = levelStr,
                        bitDepth = btD,
                        hdrFormat = hdrF,
                        colorSpace = colS,
                        channelCount = channelCount,
                        sampleRate = sampleRate,
                        supportState = supportState,
                        activeDecoderName = activeDecoderName,
                        isHardwareAccelerated = isHw,
                        isSoftwareOnly = isSwOnly,
                        availableSystemDecoders = availableCandidates
                    )
                )
            }
        } catch (e: Exception) {
            // Extractor fail
        } finally {
            try {
                extractor.release()
            } catch (ex: Exception) {}
        }

        // Reconcile with custom Matroska tracks if file is MKV
        val isMkv = fileName.endsWith(".mkv", ignoreCase = true) || 
                    containerFormat.lowercase().contains("matroska") || 
                    containerFormat.lowercase().contains("mkv")

        var finalTracksList = tracks.toList()

        if (isMkv) {
            try {
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    val mkvTracks = parseMkvTracks(inputStream)
                    if (mkvTracks.isNotEmpty()) {
                        val reconciledTracks = mutableListOf<TrackDiagnostic>()
                        
                        val candidateVideoList = tracks.filter { it.streamType == StreamType.VIDEO }.toMutableList()
                        val candidateAudioList = tracks.filter { it.streamType == StreamType.AUDIO }.toMutableList()

                        mkvTracks.forEach { mkvTrack ->
                            val streamType = when (mkvTrack.trackType) {
                                1 -> StreamType.VIDEO
                                2 -> StreamType.AUDIO
                                else -> return@forEach // Only analyze video and audio streams
                            }
                            val mimeType = mapCodecIdToMime(mkvTrack.codecId)
                            var friendlyName = CodecMappingUtils.getFriendlyCodecName(mimeType)
                            if (mkvTrack.name != null && (mkvTrack.name.contains("atmos", ignoreCase = true) || mkvTrack.name.contains("truehd", ignoreCase = true)) && mimeType == "audio/truehd") {
                                friendlyName = "Dolby TrueHD with Dolby Atmos"
                            }

                            var matchedTrack: TrackDiagnostic? = null
                            
                            if (streamType == StreamType.VIDEO) {
                                matchedTrack = candidateVideoList.find { it.mimeType == mimeType }
                                if (matchedTrack == null && candidateVideoList.isNotEmpty()) {
                                    matchedTrack = candidateVideoList.first()
                                }
                                if (matchedTrack != null) {
                                    candidateVideoList.remove(matchedTrack)
                                }
                            } else if (streamType == StreamType.AUDIO) {
                                matchedTrack = candidateAudioList.find { it.mimeType == mimeType }
                                if (matchedTrack != null) {
                                    candidateAudioList.remove(matchedTrack)
                                }
                            }

                            if (matchedTrack != null) {
                                val (btD, hdrF, colS) = if (streamType == StreamType.VIDEO) {
                                    determineHdrAndColor(null, mkvTrack, fileName, mkvTrack.name)
                                } else {
                                    Triple(null, null, null)
                                }

                                reconciledTracks.add(
                                    matchedTrack.copy(
                                        trackId = mkvTrack.trackNumber - 1,
                                        language = getFriendlyLanguage(mkvTrack.language) ?: matchedTrack.language ?: "und",
                                        codecFriendlyName = friendlyName,
                                        width = mkvTrack.width ?: matchedTrack.width,
                                        height = mkvTrack.height ?: matchedTrack.height,
                                        channelCount = mkvTrack.channels ?: matchedTrack.channelCount,
                                        sampleRate = mkvTrack.samplingRate?.toInt() ?: matchedTrack.sampleRate,
                                        bitDepth = btD,
                                        hdrFormat = hdrF,
                                        colorSpace = colS
                                    )
                                )
                            } else {
                                var activeDecoderName: String? = null
                                var isHw: Boolean? = null
                                var isSwOnly: Boolean? = null
                                var supportState = SupportState.NOT_SUPPORTED
                                val availableCandidates = mutableListOf<SystemCodecDetails>()

                                if (streamType == StreamType.VIDEO || streamType == StreamType.AUDIO) {
                                    try {
                                        val regList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
                                        val matchingDecoder = regList.codecInfos.find { codecInfo ->
                                            !codecInfo.isEncoder && codecInfo.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }
                                        }
                                        if (matchingDecoder != null) {
                                            activeDecoderName = matchingDecoder.name
                                            supportState = SupportState.SUPPORTED
                                            isHw = isHardwareDecoderFallback(matchingDecoder)
                                            isSwOnly = isSoftwareOnlyFallback(matchingDecoder)
                                        }
                                        
                                        val allRegList = MediaCodecList(MediaCodecList.ALL_CODECS)
                                        for (cinfo in allRegList.codecInfos) {
                                            if (!cinfo.isEncoder && cinfo.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }) {
                                                availableCandidates.add(
                                                    SystemCodecDetails(
                                                        name = cinfo.name,
                                                        isEncoder = false,
                                                        isHardwareAccelerated = isHardwareDecoderFallback(cinfo),
                                                        isSoftwareOnly = isSoftwareOnlyFallback(cinfo),
                                                        supportedMimeTypes = cinfo.supportedTypes.toList(),
                                                        mimeTypeDetails = emptyMap()
                                                    )
                                                )
                                            }
                                        }
                                    } catch (ce: Exception) {}
                                } else {
                                    supportState = SupportState.SUPPORTED
                                    isHw = false
                                    isSwOnly = true
                                }

                                val (btD, hdrF, colS) = if (streamType == StreamType.VIDEO) {
                                    determineHdrAndColor(null, mkvTrack, fileName, mkvTrack.name)
                                } else {
                                    Triple(null, null, null)
                                }

                                reconciledTracks.add(
                                    TrackDiagnostic(
                                        trackId = mkvTrack.trackNumber - 1,
                                        streamType = streamType,
                                        mimeType = mimeType,
                                        codecFriendlyName = friendlyName,
                                        language = getFriendlyLanguage(mkvTrack.language) ?: "und",
                                        durationMs = if (durationMs > 0) durationMs else null,
                                        bitrateBps = null,
                                        width = mkvTrack.width,
                                        height = mkvTrack.height,
                                        frameRate = null,
                                        colorFormat = null,
                                        profile = null,
                                        level = null,
                                        bitDepth = btD,
                                        hdrFormat = hdrF,
                                        colorSpace = colS,
                                        channelCount = mkvTrack.channels,
                                        sampleRate = mkvTrack.samplingRate?.toInt(),
                                        supportState = supportState,
                                        activeDecoderName = activeDecoderName,
                                        isHardwareAccelerated = isHw,
                                        isSoftwareOnly = isSwOnly,
                                        availableSystemDecoders = availableCandidates
                                    )
                                )
                            }
                        }
                        finalTracksList = reconciledTracks
                    }
                }
            } catch (ex: Exception) {
                // Keep standard extractor tracks as fallback
            }
        }

        // If metadata duration isn't set, try setting it from tracks
        if (durationMs == 0L && finalTracksList.isNotEmpty()) {
            durationMs = finalTracksList.mapNotNull { it.durationMs }.maxOrNull() ?: 0L
        }

        val metadata = FileMetadata(
            fileName = fileName,
            fileUri = uri.toString(),
            fileSizeInBytes = fileSize,
            durationMs = durationMs,
            overallBitrateBps = totalBitrate,
            containerFormat = containerFormat
        )

        return Pair(metadata, finalTracksList)
    }

    private fun getFileNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        var name = "Unknown File"
        var size = 0L
        try {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) name = it.getString(nameIndex)
                    val sizeIndex = it.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex != -1) size = it.getLong(sizeIndex)
                }
            }
        } catch (e: Exception) {
            // Fallback
        }
        if (name == "Unknown File") {
            name = uri.lastPathSegment ?: "media_file"
        }
        return Pair(name, size)
    }

    // Safe getters for MediaFormat
    private fun safeGetInteger(format: MediaFormat, key: String, default: Int? = null): Int? {
        return if (format.containsKey(key)) {
            try {
                format.getInteger(key)
            } catch (e: Exception) {
                try {
                    format.getFloat(key).toInt()
                } catch (ex: Exception) {
                    default
                }
            }
        } else {
            default
        }
    }

    private fun safeGetLong(format: MediaFormat, key: String, default: Long? = null): Long? {
        return if (format.containsKey(key)) {
            try {
                format.getLong(key)
            } catch (e: Exception) {
                default
            }
        } else {
            default
        }
    }

    private fun safeGetString(format: MediaFormat, key: String, default: String? = null): String? {
        return if (format.containsKey(key)) {
            try {
                format.getString(key)
            } catch (e: Exception) {
                default
            }
        } else {
            default
        }
    }

    private fun safeGetFrameRate(format: MediaFormat): Float? {
        if (!format.containsKey(MediaFormat.KEY_FRAME_RATE)) return null
        return try {
            format.getFloat(MediaFormat.KEY_FRAME_RATE)
        } catch (e1: Exception) {
            try {
                format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
            } catch (e2: Exception) {
                null
            }
        }
    }

    private fun getFriendlyLanguage(lang: String?): String? {
        if (lang == null) return null
        return when (lang.lowercase().trim()) {
            "ukr", "uk" -> "Ukrainian"
            "eng", "en" -> "English"
            "fre", "fra", "fr" -> "French"
            "spa", "es" -> "Spanish"
            "ger", "deu", "de" -> "German"
            "ita", "it" -> "Italian"
            "rus", "ru" -> "Russian"
            "jpn", "ja" -> "Japanese"
            "chi", "zho", "zh" -> "Chinese"
            "und" -> "Undefined"
            else -> lang.uppercase()
        }
    }

    private fun determineHdrAndColor(
        format: MediaFormat?, 
        mkvTrack: MkvTrack?, 
        fileName: String, 
        trackName: String?
    ): Triple<Int?, String?, String?> {
        var bitDepth: Int? = mkvTrack?.bitsPerChannel
        var hdrFormat: String? = "SDR"
        var colorSpace: String? = null

        // 1. Bit Depth Detection
        if (bitDepth == null && format != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    if (format.containsKey("bit-depth")) {
                        bitDepth = format.getInteger("bit-depth")
                    }
                } catch (e: Exception) {}
            }
            if (bitDepth == null) {
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                val profileVal = safeGetInteger(format, MediaFormat.KEY_PROFILE)
                if (profileVal != null) {
                    bitDepth = when {
                        mime.equals("video/hevc", ignoreCase = true) && profileVal == 2 -> 10
                        mime.equals("video/avc", ignoreCase = true) && profileVal == 16 -> 10
                        mime.equals("video/x-vnd.on2.vp9", ignoreCase = true) && (profileVal == 2 || profileVal == 3) -> 10
                        mime.equals("video/av01", ignoreCase = true) && (profileVal == 2 || profileVal == 4096) -> 10
                        else -> null
                    }
                }
            }
        }
        if (bitDepth == null) {
            val nameLower = fileName.lowercase()
            val trackLower = trackName?.lowercase() ?: ""
            if (nameLower.contains("10bit") || nameLower.contains("10-bit") || 
                nameLower.contains("hdr10") || nameLower.contains("dovi") || 
                nameLower.contains("dolby vision") || nameLower.contains("dolbyvision") ||
                trackLower.contains("hdr") || trackLower.contains("dv") || trackLower.contains("dovi")) {
                bitDepth = 10
            } else {
                bitDepth = 8
            }
        }

        // 2. Color Space / Primaries
        val primariesVal = mkvTrack?.primaries
        if (primariesVal != null) {
            colorSpace = when (primariesVal) {
                1 -> "BT.709"
                9 -> "BT.2020"
                6 -> "SMPTE 170M / BT.601"
                11, 12 -> "DCI-P3"
                else -> "BT.709 (Default)"
            }
        } else if (format != null) {
            val colorStd = safeGetInteger(format, MediaFormat.KEY_COLOR_STANDARD)
            if (colorStd != null) {
                colorSpace = when (colorStd) {
                    1 -> "BT.709"
                    2 -> "BT.601 (SDR)"
                    6 -> "BT.2020"
                    else -> "BT.709"
                }
            }
        }
        if (colorSpace == null) {
            colorSpace = "BT.709"
        }

        // 3. HDR Format Detection
        val transferChar = mkvTrack?.transferCharacteristics
        var isHdr = false
        if (transferChar != null) {
            if (transferChar == 16) {
                hdrFormat = "HDR10"
                isHdr = true
            } else if (transferChar == 18) {
                hdrFormat = "HLG"
                isHdr = true
            } else {
                hdrFormat = "SDR"
            }
        } else if (format != null) {
            val colorTr = safeGetInteger(format, MediaFormat.KEY_COLOR_TRANSFER)
            if (colorTr != null) {
                if (colorTr == 6) {
                    hdrFormat = "HLG"
                    isHdr = true
                } else if (colorTr == 7) {
                    hdrFormat = "HDR10"
                    isHdr = true
                }
            }
        }

        val nameString = (fileName + " " + (trackName ?: "") + " " + (mkvTrack?.codecId ?: "")).lowercase()
        val isDolbyVision = nameString.contains("dovi") || 
                            nameString.contains("dolby vision") || 
                            nameString.contains("dolbyvision") || 
                            nameString.contains("dvhe") || 
                            nameString.contains("dvh1") || 
                            nameString.contains("dav1") ||
                            (format?.getString(MediaFormat.KEY_MIME)?.contains("dolby-vision", ignoreCase = true) ?: false)

        if (isDolbyVision) {
            bitDepth = 10
            colorSpace = "BT.2020"
            
            var dvProfile = "Profile 8" // Common default profile
            val profileVal = format?.let { safeGetInteger(it, MediaFormat.KEY_PROFILE) }
            
            if (profileVal != null) {
                dvProfile = when (profileVal) {
                    1 -> "Profile 1"
                    2 -> "Profile 2"
                    4 -> "Profile 4"
                    8 -> "Profile 5"
                    16 -> "Profile 7"
                    32 -> "Profile 8"
                    64 -> "Profile 9"
                    128 -> "Profile 10"
                    else -> "Profile $profileVal"
                }
            } else {
                if (nameString.contains("profile 5") || nameString.contains("profile5") || nameString.contains("dvhe.05") || nameString.contains("dvhe05") || nameString.contains("p5")) {
                    dvProfile = "Profile 5"
                } else if (nameString.contains("profile 7") || nameString.contains("profile7") || nameString.contains("dvhe.07") || nameString.contains("dvhe07") || nameString.contains("p7")) {
                    dvProfile = "Profile 7"
                } else if (nameString.contains("profile 8") || nameString.contains("profile8") || nameString.contains("dvhe.08") || nameString.contains("dvhe08") || nameString.contains("p8")) {
                    dvProfile = "Profile 8"
                } else if (nameString.contains("profile 9") || nameString.contains("profile9") || nameString.contains("p9")) {
                    dvProfile = "Profile 9"
                } else if (nameString.contains("profile 10") || nameString.contains("profile10") || nameString.contains("p10") || nameString.contains("dav1")) {
                    dvProfile = "Profile 10"
                }
            }
            
            if (nameString.contains("8.1") || nameString.contains("81")) {
                dvProfile = "Profile 8.1"
            } else if (nameString.contains("8.2") || nameString.contains("82")) {
                dvProfile = "Profile 8.2"
            } else if (nameString.contains("8.4") || nameString.contains("84")) {
                dvProfile = "Profile 8.4"
            } else if (nameString.contains("10.1") || nameString.contains("101")) {
                dvProfile = "Profile 10.1"
            }
            
            val hasHdr10Plus = nameString.contains("hdr10+") || nameString.contains("hdr10plus") || nameString.contains("hdr 10+") || nameString.contains("hdr10p")
            val hasHdr10 = nameString.contains("hdr10") || nameString.contains("hdr 10") || hasHdr10Plus || nameString.contains("hdr") || isHdr
            
            val compatibilityStr = when {
                dvProfile.startsWith("Profile 8") || dvProfile.startsWith("Profile 10") -> {
                    "HDR10, HDR10+ compatible"
                }
                dvProfile.startsWith("Profile 7") -> {
                    "HDR10 compatible"
                }
                dvProfile.startsWith("Profile 5") -> {
                    "" 
                }
                dvProfile.startsWith("Profile 9") || dvProfile.startsWith("Profile 4") -> {
                    "SDR compatible"
                }
                else -> {
                    if (hasHdr10Plus) "HDR10, HDR10+ compatible" else if (hasHdr10) "HDR10 compatible" else "SDR compatible"
                }
            }
            
            hdrFormat = if (compatibilityStr.isNotEmpty()) {
                "Dolby Vision, Version 1.0, $dvProfile\n$compatibilityStr"
            } else {
                "Dolby Vision, Version 1.0, $dvProfile"
            }
        } else if (isHdr) {
            val hasHdr10Plus = nameString.contains("hdr10+") || nameString.contains("hdr10plus") || nameString.contains("hdr 10+") || nameString.contains("hdr10p")
            hdrFormat = if (hasHdr10Plus) {
                "HDR10, HDR10+ compatible"
            } else {
                "HDR10"
            }
        }

        return Triple(bitDepth, hdrFormat, colorSpace)
    }
}

class EbmlReader(private val stream: InputStream) {
    var bytesRead = 0L

    fun readByte(): Int {
        val b = stream.read()
        if (b != -1) bytesRead++
        return b
    }

    fun readBytes(length: Int): ByteArray {
        val buffer = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = stream.read(buffer, read, length - read)
            if (count == -1) break
            read += count
            bytesRead += count
        }
        return if (read == length) buffer else buffer.copyOf(read)
    }

    fun skip(length: Long) {
        var remaining = length
        val buffer = ByteArray(4096)
        while (remaining > 0) {
            val toRead = java.lang.Math.min(remaining, buffer.size.toLong()).toInt()
            if (toRead <= 0) break
            val count = stream.read(buffer, 0, toRead)
            if (count == -1) break
            remaining -= count
            bytesRead += count
        }
    }

    fun readVintBig(): Long? {
        val firstByte = readByte()
        if (firstByte == -1) return null
        
        var length = 1
        while (length <= 8) {
            val bit = (firstByte shl (length - 1)) and 0x80
            if (bit != 0) {
                break
            }
            length++
        }
        if (length > 8) return null
        
        var value = (firstByte and (0xFF ushr length)).toLong()
        for (i in 1 until length) {
            val next = readByte()
            if (next == -1) return null
            value = (value shl 8) or next.toLong()
        }
        return value
    }

    fun readId(): Long? {
        val firstByte = readByte()
        if (firstByte == -1) return null
        
        var length = 1
        while (length <= 8) {
            val bit = (firstByte shl (length - 1)) and 0x80
            if (bit != 0) {
                break
            }
            length++
        }
        if (length > 8) return null
        
        var value = firstByte.toLong()
        for (i in 1 until length) {
            val next = readByte()
            if (next == -1) return null
            value = (value shl 8) or next.toLong()
        }
        return value
    }

    fun readUint(size: Int): Long {
        if (size <= 0) return 0L
        var value = 0L
        for (i in 0 until size) {
            val b = readByte()
            if (b == -1) break
            value = (value shl 8) or b.toLong()
        }
        return value
    }

    fun readString(size: Int): String {
        if (size <= 0) return ""
        val bytes = readBytes(size)
        return String(bytes, kotlin.text.Charsets.UTF_8).trim()
    }

    fun readFloat(size: Int): Double {
        if (size == 4) {
            val bits = readUint(4).toInt()
            return java.lang.Float.intBitsToFloat(bits).toDouble()
        } else if (size == 8) {
            val bits = readUint(8)
            return java.lang.Double.longBitsToDouble(bits)
        }
        return 0.0
    }
}

data class MkvTrack(
    val trackNumber: Int,
    val trackType: Int, // 1=video, 2=audio, 17=sub
    val codecId: String,
    val language: String? = null,
    val name: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val channels: Int? = null,
    val samplingRate: Double? = null,
    val bitsPerChannel: Int? = null,
    val transferCharacteristics: Int? = null,
    val primaries: Int? = null
)

fun parseMkvTracks(inputStream: java.io.InputStream, maxReadBytes: Long = 20 * 1024 * 1024): List<MkvTrack> {
    val tracks = mutableListOf<MkvTrack>()
    val reader = EbmlReader(inputStream)
    
    var currentTrackNumber: Int? = null
    var currentTrackType: Int? = null
    var currentCodecId: String? = null
    var currentLanguage: String? = null
    var currentName: String? = null
    var currentWidth: Int? = null
    var currentHeight: Int? = null
    var currentChannels: Int? = null
    var currentSamplingRate: Double? = null
    var currentBitsPerChannel: Int? = null
    var currentTransferCharacteristics: Int? = null
    var currentPrimaries: Int? = null
    
    fun commitCurrentTrack() {
        if (currentTrackNumber != null && currentTrackType != null && currentCodecId != null) {
            tracks.add(
                MkvTrack(
                    trackNumber = currentTrackNumber!!,
                    trackType = currentTrackType!!,
                    codecId = currentCodecId!!,
                    language = currentLanguage,
                    name = currentName,
                    width = currentWidth,
                    height = currentHeight,
                    channels = currentChannels,
                    samplingRate = currentSamplingRate,
                    bitsPerChannel = currentBitsPerChannel,
                    transferCharacteristics = currentTransferCharacteristics,
                    primaries = currentPrimaries
                )
            )
        }
        // clear
        currentTrackNumber = null
        currentTrackType = null
        currentCodecId = null
        currentLanguage = null
        currentName = null
        currentWidth = null
        currentHeight = null
        currentChannels = null
        currentSamplingRate = null
        currentBitsPerChannel = null
        currentTransferCharacteristics = null
        currentPrimaries = null
    }

    try {
        while (reader.bytesRead < maxReadBytes) {
            val id = reader.readId() ?: break
            val sizeVal = reader.readVintBig() ?: break
            
            // Cluster ID
            if (id == 0x1F43B675L) {
                commitCurrentTrack()
                break
            }
            
            // TrackEntry ID
            if (id == 0xAEL) {
                commitCurrentTrack()
                continue
            }
            
            // Master elements that we enter into
            if (id == 0x1A45DFA3L || // EBML
                id == 0x18538067L || // Segment
                id == 0x114D9B74L || // SeekHead
                id == 0x1549A966L || // Info
                id == 0x1654AE6BL || // Tracks
                id == 0xE0L          || // Video
                id == 0xE1L          || // Audio
                id == 0x55B0L           // Colour
            ) {
                continue
            }
            
            val size = sizeVal.toInt()
            if (size < 0 || size > 1024 * 1024) { // safety check
                reader.skip(sizeVal)
                continue
            }
            
            when (id) {
                0xD7L -> { // Track Number (uint)
                    currentTrackNumber = reader.readUint(size).toInt()
                }
                0x83L -> { // Track Type (uint)
                    currentTrackType = reader.readUint(size).toInt()
                }
                0x86L -> { // Codec ID (string)
                    currentCodecId = reader.readString(size)
                }
                0x22B59CL -> { // Language (string)
                    currentLanguage = reader.readString(size)
                }
                0x536EL -> { // Track Name (string)
                    currentName = reader.readString(size)
                }
                0xB0L -> { // Pixel Width (uint)
                    currentWidth = reader.readUint(size).toInt()
                }
                0xBAL -> { // Pixel Height (uint)
                    currentHeight = reader.readUint(size).toInt()
                }
                0x9FL -> { // Channels (uint)
                    currentChannels = reader.readUint(size).toInt()
                }
                0xB5L -> { // Sampling Frequency (float/double)
                    currentSamplingRate = reader.readFloat(size)
                }
                0x55B2L -> { // Bits Per Channel (uint)
                    currentBitsPerChannel = reader.readUint(size).toInt()
                }
                0x55BAL -> { // Transfer Characteristics (uint)
                    currentTransferCharacteristics = reader.readUint(size).toInt()
                }
                0x55BBL -> { // Primaries (uint)
                    currentPrimaries = reader.readUint(size).toInt()
                }
                else -> {
                    // skip other elements
                    reader.skip(sizeVal)
                }
            }
        }
        commitCurrentTrack() // commit last one if any
    } catch (e: Exception) {
        // Suppress parser errors
    }
    return tracks
}

fun mapCodecIdToMime(codecId: String): String {
    return when (codecId.uppercase().trim()) {
        "V_AV1" -> "video/av01"
        "V_MPEG4/ISO/AVC" -> "video/avc"
        "V_MPEGH/ISO/HEVC" -> "video/hevc"
        "V_VP9" -> "video/x-vnd.on2.vp9"
        "V_VP8" -> "video/x-vnd.on2.vp8"
        "V_MPEG2" -> "video/mpeg2"
        "A_AC3" -> "audio/ac3"
        "A_EAC3" -> "audio/eac3"
        "A_TRUEHD" -> "audio/truehd"
        "A_DTS" -> "audio/vnd.dts"
        "A_OPUS" -> "audio/opus"
        "A_AAC" -> "audio/mp4a-latm"
        "A_FLAC" -> "audio/flac"
        "A_VORBIS" -> "audio/vorbis"
        "A_MPEG/L3" -> "audio/mpeg"
        "A_PCM/INT/LIT" -> "audio/raw"
        "S_TEXT/UTF8" -> "application/x-subrip"
        "S_TEXT/ASS" -> "text/x-ass"
        "S_VOBSUB" -> "application/vobsub"
        "S_HDMV/PGS" -> "application/x-pgs"
        else -> {
            if (codecId.startsWith("V_")) "video/${codecId.lowercase().substring(2)}"
            else if (codecId.startsWith("A_")) "audio/${codecId.lowercase().substring(2)}"
            else if (codecId.startsWith("S_")) "text/${codecId.lowercase().substring(2)}"
            else "application/octet-stream"
        }
    }
}
