package com.example.models

enum class StreamType {
    VIDEO,
    AUDIO,
    SUBTITLE,
    UNKNOWN
}

enum class SupportState {
    SUPPORTED,
    NOT_SUPPORTED
}

data class FileMetadata(
    val fileName: String,
    val fileUri: String,
    val fileSizeInBytes: Long,
    val durationMs: Long,
    val overallBitrateBps: Long,
    val containerFormat: String
)

data class TrackDiagnostic(
    val trackId: Int,
    val streamType: StreamType,
    val mimeType: String,
    val codecFriendlyName: String,
    val language: String?,
    val durationMs: Long?,
    val bitrateBps: Long?,
    
    // Video Specific
    val width: Int? = null,
    val height: Int? = null,
    val frameRate: Float? = null,
    val colorFormat: String? = null,
    val profile: String? = null,
    val level: String? = null,
    val bitDepth: Int? = null,
    val hdrFormat: String? = null,
    val colorSpace: String? = null,
    
    // Audio Specific
    val channelCount: Int? = null,
    val sampleRate: Int? = null,
    
    // System Decoder Candidates & Actual Selection
    val supportState: SupportState,
    val activeDecoderName: String?,
    val isHardwareAccelerated: Boolean?,
    val isSoftwareOnly: Boolean?,
    val availableSystemDecoders: List<SystemCodecDetails> = emptyList()
)

data class SystemCodecDetails(
    val name: String,
    val isEncoder: Boolean,
    val isHardwareAccelerated: Boolean,
    val isSoftwareOnly: Boolean,
    val supportedMimeTypes: List<String>,
    // Mapping of mimeType to its profiles
    val mimeTypeDetails: Map<String, MimeTypeCapabilities>
)

data class MimeTypeCapabilities(
    val profiles: List<String>,
    val colorFormats: List<String>,
    val maxBitrate: Int?,
    val maxChannelsOrResolution: String?
)

object CodecMappingUtils {
    fun getFriendlyCodecName(mime: String): String {
        return when (mime.lowercase().trim()) {
            "video/avc" -> "Advanced Video Coding (AVC / H.264)"
            "video/hevc" -> "High Efficiency Video Coding (HEVC / H.265)"
            "video/av01" -> "AOMedia Video 1 (AV1)"
            "video/x-vnd.on2.vp8" -> "VP8 Video"
            "video/x-vnd.on2.vp9" -> "VP9 Video"
            "video/mp4v-es" -> "MPEG-4 Video"
            "video/3gpp" -> "H.263 Video"
            "video/raw" -> "Raw Video"
            
            "audio/mp4a-latm" -> "Advanced Audio Coding (AAC)"
            "audio/mpeg" -> "MPEG Audio Layer III (MP3)"
            "audio/ac3" -> "Dolby Digital (AC-3)"
            "audio/eac3" -> "Dolby Digital Plus (E-AC-3)"
            "audio/eac3-joc" -> "Dolby Digital Plus with Dolby Atmos (E-AC-3-JOC)"
            "audio/truehd" -> "Dolby TrueHD with Dolby Atmos"
            "audio/mlp" -> "Dolby TrueHD"
            "audio/vnd.dts" -> "DTS Digital Surround"
            "audio/vnd.dts.hd" -> "DTS-HD Master / DTS:X"
            "audio/vnd.dts.uhd" -> "DTS:X"
            "audio/opus" -> "Opus Audio"
            "audio/flac" -> "Free Lossless Audio Codec (FLAC)"
            "audio/vorbis" -> "Vorbis Audio"
            "audio/g711-alaw" -> "G.711 a-law Audio"
            "audio/g711-mlaw" -> "G.711 μ-law Audio"
            "audio/raw" -> "Linear PCM (Raw Audio)"
            "audio/3gpp" -> "AMR Narrowband"
            "audio/amr-wb" -> "AMR Wideband"
            
            "video/dolby-vision" -> "Dolby Vision Video"
            
            "text/vtt" -> "WebVTT Subtitles"
            "application/x-subrip" -> "SRT Subtitles"
            else -> {
                val cleanMime = mime.substringAfter("/")
                cleanMime.uppercase().replace("X-", "").replace("VND.", "") + " Track"
            }
        }
    }
    
    fun getFriendlyProfile(mime: String, profileInt: Int): String {
        return when (mime.lowercase()) {
            "video/avc" -> {
                when (profileInt) {
                    1 -> "Baseline"
                    2 -> "Main"
                    8 -> "High"
                    16 -> "High 10"
                    32 -> "High 4:2:2"
                    64 -> "High 4:4:4"
                    else -> "Profile ($profileInt)"
                }
            }
            "video/hevc" -> {
                when (profileInt) {
                    1 -> "Main"
                    2 -> "Main 10"
                    4096 -> "Main Still Picture"
                    else -> "Profile ($profileInt)"
                }
            }
            "audio/mp4a-latm" -> {
                when (profileInt) {
                    1 -> "AAC Main"
                    2 -> "AAC LC (Low Complexity)"
                    3 -> "AAC SSR"
                    4 -> "AAC LTP"
                    5 -> "SBR (HE-AAC v1)"
                    29 -> "PS (HE-AAC v2)"
                    39 -> "AAC ER LD"
                    else -> "AAC Profile ($profileInt)"
                }
            }
            "video/dolby-vision" -> {
                when (profileInt) {
                    1 -> "DV Profile 1"
                    2 -> "DV Profile 2"
                    4 -> "DV Profile 4"
                    8 -> "DV Profile 5"
                    16 -> "DV Profile 7"
                    32 -> "DV Profile 8 (8.1 / 8.2 / 8.4)"
                    64 -> "DV Profile 9"
                    128 -> "DV Profile 10 (dav1.10.xx)"
                    else -> "Dolby Vision Profile $profileInt"
                }
            }
            else -> "Profile ($profileInt)"
        }
    }

    fun getFriendlyColorFormat(formatInt: Int): String {
        return when (formatInt) {
            19 -> "YUV420Planar (I420)"
            21 -> "YUV420SemiPlanar (NV12)"
            2130706688 -> "YUV420Flexible"
            2130708361 -> "YUV420_888 (Android Flexible)"
            0x7F440001 -> "RAW_SENS"
            else -> "Format 0x${Integer.toHexString(formatInt).uppercase()}"
        }
    }
}
