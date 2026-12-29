package com.abasing.airslice.data.camera

import android.media.MediaCodecInfo
import android.media.MediaCodecList

/**
 * Stream quality catalog for Live Camera.
 *
 * A profile is only advertised when both the camera and the device's H.264
 * encoder can actually produce it — capability discovery happens through
 * [EncoderCapabilities] and is injected so the selection logic stays plain,
 * testable Kotlin.
 */
object LiveCameraProfiles {

    /** One offered resolution/fps combination. */
    data class Profile(
        val id: String,
        val label: String,
        val width: Int,
        val height: Int,
        val fps: Int
    )

    /** Bitrate in bits per second used for a profile, scaled by [QualityPreset]. */
    data class QualityPreset(val id: String, val label: String, val bitrateMultiplier: Double)

    /**
     * The candidate ladder, smallest first. 60 fps and the large sizes are
     * offered only when the hardware reports them.
     */
    val CANDIDATES: List<Profile> = listOf(
        Profile("720p30", "720p", 1280, 720, 30),
        Profile("1080p30", "1080p", 1920, 1080, 30),
        Profile("1080p60", "1080p 60", 1920, 1080, 60),
        Profile("1440p30", "1440p", 2560, 1440, 30),
        Profile("2160p30", "4K", 3840, 2160, 30)
    )

    val QUALITY_PRESETS: List<QualityPreset> = listOf(
        QualityPreset("balanced", "Balanced", 1.0),
        QualityPreset("high", "High", 1.6),
        QualityPreset("max", "Max", 2.4)
    )

    const val DEFAULT_PROFILE_ID = "1080p30"
    const val DEFAULT_QUALITY_ID = "balanced"

    fun byId(id: String?): Profile? = CANDIDATES.firstOrNull { it.id == id }

    fun qualityById(id: String?): QualityPreset =
        QUALITY_PRESETS.firstOrNull { it.id == id } ?: QUALITY_PRESETS.first()

    /**
     * Base bitrate for a profile: enough for a clean camera image at each
     * size, with the fps accounted for.
     */
    fun baseBitrateBps(profile: Profile): Int {
        val pixels = profile.width.toLong() * profile.height.toLong()
        // ~0.09 bits per pixel per frame keeps gradients smooth without
        // swamping a Wi-Fi link; floors and ceilings keep tiny/huge profiles sane.
        val raw = (pixels * profile.fps * 0.09).toLong()
        return raw.coerceIn(2_000_000L, 40_000_000L).toInt()
    }

    fun bitrateFor(profile: Profile, quality: QualityPreset): Int =
        (baseBitrateBps(profile) * quality.bitrateMultiplier).toInt().coerceAtMost(60_000_000)

    fun profileByIdOrDefault(id: String?): Profile = byId(id) ?: byId(DEFAULT_PROFILE_ID) ?: CANDIDATES.first()
}

/**
 * Real device capability probe: which AVC encoder sizes and frame rates the
 * hardware supports. The default implementation reads the system codec list.
 */
class DeviceEncoderCapabilities : EncoderCapabilities {
    override fun supports(width: Int, height: Int, fps: Int): Boolean {
        return try {
            val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            codecs.codecInfos.any { info ->
                info.isEncoder && !info.isAlias && info.supportedTypes.any { it == "video/avc" } &&
                    runCatching {
                        val caps = info.getCapabilitiesForType("video/avc").videoCapabilities
                            ?: return@runCatching false
                        val frameRates = caps.supportedFrameRates
                        caps.isSizeSupported(width, height) &&
                            fps.toFloat() >= frameRates.lower &&
                            fps.toFloat() <= frameRates.upper
                    }.getOrDefault(false)
            }
        } catch (_: Exception) {
            // Without codec information, advertise the conservative set only.
            width <= 1920 && height <= 1080 && fps <= 30
        }
    }

    override fun encoderExists(): Boolean = try {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any {
            it.isEncoder && !it.isAlias && it.supportedTypes.any { type -> type == "video/avc" }
        }
    } catch (_: Exception) {
        true
    }
}

/** Injectable capability surface (fakes in unit tests). */
interface EncoderCapabilities {
    fun supports(width: Int, height: Int, fps: Int): Boolean
    fun encoderExists(): Boolean
}

/**
 * Camera-side size probe. The CameraX Preview pipeline resolves the final
 * surface size itself, so this is a coarse gate against advertising sizes the
 * sensor cannot output at all. Implemented by the manager with Camera2
 * characteristics; defaults to accepting the common ladder.
 */
interface CameraSizeCapabilities {
    fun supports(width: Int, height: Int): Boolean
}

class AnyCameraSizeCapabilities : CameraSizeCapabilities {
    override fun supports(width: Int, height: Int): Boolean = true
}

/**
 * The profile list advertised to clients: every candidate both the encoder and
 * the camera report, always including at least the smallest candidate so there
 * is something to fall back to.
 */
fun supportedProfiles(
    encoder: EncoderCapabilities,
    camera: CameraSizeCapabilities = AnyCameraSizeCapabilities()
): List<LiveCameraProfiles.Profile> {
    if (!encoder.encoderExists()) return emptyList()
    val supported = LiveCameraProfiles.CANDIDATES.filter { candidate ->
        encoder.supports(candidate.width, candidate.height, candidate.fps) &&
            camera.supports(candidate.width, candidate.height)
    }
    if (supported.isEmpty()) {
        // Hardware reported nothing usable: offer the smallest candidate and
        // let the CameraX resolution fallback pick the real size.
        return LiveCameraProfiles.CANDIDATES.take(1)
    }
    return supported
}
