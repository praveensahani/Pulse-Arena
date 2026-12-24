package com.example.camera

import android.graphics.Color as AndroidColor
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.compose.ui.graphics.Color
import com.example.model.DetectedTarget
import com.example.model.HitZone
import com.example.model.NormalizedBox
import com.example.model.PlayerBandColor
import com.example.model.SquadMember
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseDetector
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.atan2

/**
 * CameraX ImageAnalysis analyzer powered by ML Kit Pose Detection (STREAM_MODE).
 * Builds normalized Head / Body / Leg hitboxes mapped to PreviewView FILL_CENTER space
 * and samples the player's torso YUV region to match their assigned chest-band color.
 */
class PoseTargetAnalyzer(
    private val onTargetDetected: (DetectedTarget) -> Unit
) : ImageAnalysis.Analyzer {

    @Volatile
    private var detectorInstance: PoseDetector? = null

    private fun getOrCreateDetector(): PoseDetector {
        detectorInstance?.let { return it }
        return synchronized(this) {
            detectorInstance ?: PoseDetection.getClient(
                PoseDetectorOptions.Builder()
                    .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
                    .build()
            ).also { detectorInstance = it }
        }
    }

    private val remotePlayersRef = AtomicReference<List<SquadMember>>(emptyList())
    private val viewportSizeRef = AtomicReference(ViewportSize(1280f, 720f))

    @Volatile
    private var lastAnalyzedTimestampMs: Long = 0L


    @Volatile
    private var isClosed: Boolean = false

    data class ViewportSize(val width: Float, val height: Float)

    fun updateRemotePlayers(players: List<SquadMember>) {
        remotePlayersRef.set(players)
    }

    fun updateViewportSize(width: Float, height: Float) {
        if (width > 10f && height > 10f) {
            viewportSizeRef.set(ViewportSize(width, height))
        }
    }

    fun close() {
        isClosed = true
        synchronized(this) {
            runCatching { detectorInstance?.close() }
            detectorInstance = null
        }
    }

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        if (isClosed) {
            imageProxy.close()
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastAnalyzedTimestampMs < MIN_ANALYSIS_INTERVAL_MS) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        lastAnalyzedTimestampMs = now
        val rotation = imageProxy.imageInfo.rotationDegrees
        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)

        val rawW = imageProxy.width
        val rawH = imageProxy.height
        val uprightW = if (rotation == 90 || rotation == 270) rawH.toFloat() else rawW.toFloat()
        val uprightH = if (rotation == 90 || rotation == 270) rawW.toFloat() else rawH.toFloat()

        // Capture a fast torso sampler closure before imageProxy closes in listener
        val yPlane = imageProxy.planes.getOrNull(0)
        val uPlane = imageProxy.planes.getOrNull(1)
        val vPlane = imageProxy.planes.getOrNull(2)

        getOrCreateDetector().process(inputImage)
            .addOnSuccessListener { pose ->
                if (isClosed) return@addOnSuccessListener
                val target = buildTarget(
                    pose = pose,
                    uprightW = uprightW,
                    uprightH = uprightH,
                    rawW = rawW,
                    rawH = rawH,
                    rotation = rotation,
                    sampleTorsoColor = { leftU, topU, rightU, bottomU ->
                        if (yPlane != null && uPlane != null && vPlane != null) {
                            sampleTorsoBandColor(
                                yPlane = yPlane,
                                uPlane = uPlane,
                                vPlane = vPlane,
                                rawW = rawW,
                                rawH = rawH,
                                rotation = rotation,
                                leftU = leftU,
                                topU = topU,
                                rightU = rightU,
                                bottomU = bottomU,
                                candidates = remotePlayersRef.get()
                            )
                        } else {
                            TorsoColorResult()
                        }
                    }
                )
                onTargetDetected(holdTarget(identifyByLook(target, imageProxy)))
            }
            .addOnFailureListener {
                if (!isClosed) {
                    onTargetDetected(DetectedTarget())
                }
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    /** Lenient identification: a 25% clothing match is enough. */
    private fun identifyByLook(target: DetectedTarget, image: ImageProxy): DetectedTarget {
        val torso = target.torsoSampleBox?.let { histogram(image, it) }
        val look = torso?.let { t -> Look(t, target.legBox?.let { histogram(image, it) }) }
        if (look != null && target.crosshairHitZone != null) AppearanceStore.see(look)

        val players = remotePlayersRef.get()
        // With a single opponent there is nobody to confuse them with.
        if (players.size == 1) return target.withPlayer(players[0])
        if (look == null) return target

        val scores = players.mapNotNull { p -> AppearanceStore.get(p.id)?.let { p to look.similarity(it) } }
            .sortedByDescending { it.second }
        val best = scores.firstOrNull() ?: return target
        val margin = best.second - (scores.getOrNull(1)?.second ?: 0f)
        return if (best.second >= MIN_MATCH && margin >= 0.03f) target.withPlayer(best.first) else target
    }

    private fun DetectedTarget.withPlayer(p: SquadMember) =
        copy(matchedPlayerId = p.id, matchedUsername = p.username, matchedColor = p.bandColor)

    private var heldPlayer: SquadMember? = null
    private var heldAt = 0L
    private var heldX = 0f

    /** Keeps the identity through short color flickers while the same body stays in place. */
    private fun holdTarget(target: DetectedTarget): DetectedTarget {
        val box = target.bodyBox ?: return target
        val x = (box.left + box.right) / 2f
        val now = android.os.SystemClock.elapsedRealtime()
        val found = remotePlayersRef.get().firstOrNull { it.id == target.matchedPlayerId }
        if (found != null) {
            heldPlayer = found
            heldAt = now
            heldX = x
            return target
        }
        val held = heldPlayer ?: return target
        return if (now - heldAt < 1200L && kotlin.math.abs(x - heldX) < 0.2f) {
            heldX = x
            target.withPlayer(held)
        } else {
            target
        }
    }

    /** 12 hue bins plus black, gray and white, sampled inside a view-space box. */
    private fun histogram(image: ImageProxy, box: NormalizedBox): FloatArray? {
        if (image.planes.size < 3) return null
        val rotation = image.imageInfo.rotationDegrees
        val w = image.width
        val h = image.height
        val upW = if (rotation % 180 == 0) w.toFloat() else h.toFloat()
        val upH = if (rotation % 180 == 0) h.toFloat() else w.toFloat()
        val view = viewportSizeRef.get()
        val scale = max(view.width / upW, view.height / upH)
        val offX = (upW * scale - view.width) / 2f
        val offY = (upH * scale - view.height) / 2f

        fun read(plane: Int, x: Int, y: Int): Int? {
            val p = image.planes[plane]
            val i = y * p.rowStride + x * p.pixelStride
            return if (i < p.buffer.limit()) p.buffer.get(i).toInt() and 0xFF else null
        }

        val bins = FloatArray(15)
        val hsv = FloatArray(3)
        var total = 0
        for (r in 0 until 16) {
            for (c in 0 until 12) {
                // Stay inside the middle of the box to avoid background.
                val nx = box.left + (box.right - box.left) * (0.2f + 0.6f * c / 11f)
                val ny = box.top + (box.bottom - box.top) * (0.1f + 0.8f * r / 15f)
                val ux = ((nx * view.width + offX) / scale).toInt()
                val uy = ((ny * view.height + offY) / scale).toInt()
                val x: Int
                val y: Int
                when (rotation) {
                    90 -> { x = uy; y = h - 1 - ux }
                    180 -> { x = w - 1 - ux; y = h - 1 - uy }
                    270 -> { x = w - 1 - uy; y = ux }
                    else -> { x = ux; y = uy }
                }
                if (x !in 0 until w || y !in 0 until h) continue
                val luma = read(0, x, y) ?: continue
                val u = (read(1, x / 2, y / 2) ?: continue) - 128
                val v = (read(2, x / 2, y / 2) ?: continue) - 128
                AndroidColor.RGBToHSV(
                    (luma + 1.370705f * v).toInt().coerceIn(0, 255),
                    (luma - 0.337633f * u - 0.698001f * v).toInt().coerceIn(0, 255),
                    (luma + 1.732446f * u).toInt().coerceIn(0, 255),
                    hsv
                )
                val bin = when {
                    hsv[2] < 0.22f -> 12
                    hsv[1] < 0.25f -> if (hsv[2] < 0.65f) 13 else 14
                    else -> (hsv[0] / 30f).toInt().coerceIn(0, 11)
                }
                bins[bin]++
                total++
            }
        }
        if (total < 40) return null
        for (i in bins.indices) bins[i] /= total.toFloat()
        return bins
    }

    private fun confirmAcrossFrames(target: DetectedTarget): DetectedTarget {
        val id = target.matchedPlayerId
        matchStreak = if (id != null && id == lastMatchId) matchStreak + 1 else if (id != null) 1 else 0
        lastMatchId = id
        return if (matchStreak >= CONFIRM_FRAMES) {
            target
        } else {
            target.copy(matchedPlayerId = null, matchedUsername = null, matchedColor = null)
        }
    }

    private fun buildTarget(
        pose: Pose,
        uprightW: Float,
        uprightH: Float,
        rawW: Int,
        rawH: Int,
        rotation: Int,
        sampleTorsoColor: (Float, Float, Float, Float) -> TorsoColorResult
    ): DetectedTarget {
        val leftShoulder = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER)
        val rightShoulder = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER)
        val leftHip = pose.getPoseLandmark(PoseLandmark.LEFT_HIP)
        val rightHip = pose.getPoseLandmark(PoseLandmark.RIGHT_HIP)

        if (leftShoulder == null && rightShoulder == null) {
            return DetectedTarget()
        }

        val viewport = viewportSizeRef.get()
        val scale = max(viewport.width / uprightW, viewport.height / uprightH)
        val scaledW = uprightW * scale
        val scaledH = uprightH * scale
        val offsetX = (scaledW - viewport.width) / 2f
        val offsetY = (scaledH - viewport.height) / 2f

        fun toNormX(ux: Float): Float = ((ux * scale) - offsetX) / viewport.width
        fun toNormY(uy: Float): Float = ((uy * scale) - offsetY) / viewport.height

        val shMinX = min(
            leftShoulder?.position?.x ?: rightShoulder!!.position.x,
            rightShoulder?.position?.x ?: leftShoulder!!.position.x
        )
        val shMaxX = max(
            leftShoulder?.position?.x ?: rightShoulder!!.position.x,
            rightShoulder?.position?.x ?: leftShoulder!!.position.x
        )
        val shCenterX = (shMinX + shMaxX) / 2f
        val shY = listOfNotNull(leftShoulder?.position?.y, rightShoulder?.position?.y)
            .average().toFloat()
        val shoulderWidth = max(shMaxX - shMinX, uprightW * 0.08f)

        val hipY = listOfNotNull(leftHip?.position?.y, rightHip?.position?.y)
            .takeIf { it.isNotEmpty() }
            ?.average()?.toFloat()
            ?: (shY + shoulderWidth * 1.45f)

        val hipMinX = listOfNotNull(leftHip?.position?.x, rightHip?.position?.x)
            .minOrNull() ?: shMinX
        val hipMaxX = listOfNotNull(leftHip?.position?.x, rightHip?.position?.x)
            .maxOrNull() ?: shMaxX

        // --- BODY HITBOX ---
        val bodyLeftU = min(shMinX, hipMinX) - shoulderWidth * 0.18f
        val bodyRightU = max(shMaxX, hipMaxX) + shoulderWidth * 0.18f
        val bodyTopU = shY - shoulderWidth * 0.06f
        val bodyBottomU = max(hipY, shY + shoulderWidth * 0.85f)
        val bodyBox = NormalizedBox(
            left = toNormX(bodyLeftU).coerceIn(0f, 1f),
            top = toNormY(bodyTopU).coerceIn(0f, 1f),
            right = toNormX(bodyRightU).coerceIn(0f, 1f),
            bottom = toNormY(bodyBottomU).coerceIn(0f, 1f)
        ).takeIf { it.right > it.left && it.bottom > it.top }

        // --- HEAD HITBOX (2x damage!) ---
        val nose = pose.getPoseLandmark(PoseLandmark.NOSE)
        val leftEye = pose.getPoseLandmark(PoseLandmark.LEFT_EYE)
        val rightEye = pose.getPoseLandmark(PoseLandmark.RIGHT_EYE)
        val leftEar = pose.getPoseLandmark(PoseLandmark.LEFT_EAR)
        val rightEar = pose.getPoseLandmark(PoseLandmark.RIGHT_EAR)

        val headAnchorX = listOfNotNull(
            nose?.position?.x,
            leftEye?.position?.x,
            rightEye?.position?.x
        ).takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: shCenterX

        val headAnchorY = listOfNotNull(
            nose?.position?.y,
            leftEye?.position?.y,
            rightEye?.position?.y
        ).takeIf { it.isNotEmpty() }?.average()?.toFloat()
            ?: (shY - shoulderWidth * 0.45f)

        val earSpan = if (leftEar != null && rightEar != null) {
            kotlin.math.abs(rightEar.position.x - leftEar.position.x)
        } else {
            0f
        }
        val headHalfW = max(shoulderWidth * 0.48f, earSpan * 0.95f)
        val headHalfH = max(shoulderWidth * 0.58f, earSpan * 1.15f)

        val headBox = NormalizedBox(
            left = toNormX(headAnchorX - headHalfW).coerceIn(0f, 1f),
            top = toNormY(headAnchorY - headHalfH).coerceIn(0f, 1f),
            right = toNormX(headAnchorX + headHalfW).coerceIn(0f, 1f),
            bottom = toNormY(min(headAnchorY + headHalfH, shY)).coerceIn(0f, 1f)
        ).takeIf { it.right > it.left && it.bottom > it.top }

        // --- LEG HITBOX ---
        val legLandmarks = listOfNotNull(
            pose.getPoseLandmark(PoseLandmark.LEFT_KNEE),
            pose.getPoseLandmark(PoseLandmark.RIGHT_KNEE),
            pose.getPoseLandmark(PoseLandmark.LEFT_ANKLE),
            pose.getPoseLandmark(PoseLandmark.RIGHT_ANKLE)
        )
        val torsoHeight = max(bodyBottomU - bodyTopU, shoulderWidth * 1.1f)
        val legBottomU = if (legLandmarks.isNotEmpty()) {
            max(legLandmarks.maxOf { it.position.y }, bodyBottomU + torsoHeight * 0.45f)
        } else {
            bodyBottomU + torsoHeight * 0.95f
        }
        val legLeftU = if (legLandmarks.isNotEmpty()) {
            min(hipMinX, legLandmarks.minOf { it.position.x }) - shoulderWidth * 0.08f
        } else {
            bodyLeftU + shoulderWidth * 0.04f
        }
        val legRightU = if (legLandmarks.isNotEmpty()) {
            max(hipMaxX, legLandmarks.maxOf { it.position.x }) + shoulderWidth * 0.08f
        } else {
            bodyRightU - shoulderWidth * 0.04f
        }
        val legBox = NormalizedBox(
            left = toNormX(legLeftU).coerceIn(0f, 1f),
            top = toNormY(bodyBottomU).coerceIn(0f, 1f),
            right = toNormX(legRightU).coerceIn(0f, 1f),
            bottom = toNormY(legBottomU).coerceIn(0f, 1f)
        ).takeIf { it.right > it.left && it.bottom > it.top && it.top < 0.99f }

        // --- TORSO CHEST-BAND COLOR SAMPLING ---
        val torsoLeftU = (min(shMinX, hipMinX) + shoulderWidth * 0.14f).coerceIn(0f, uprightW - 1f)
        val torsoRightU = (max(shMaxX, hipMaxX) - shoulderWidth * 0.14f).coerceIn(0f, uprightW - 1f)
        val torsoTopU = (shY + (hipY - shY) * 0.16f).coerceIn(0f, uprightH - 1f)
        val torsoBottomU = (shY + (hipY - shY) * 0.62f).coerceIn(0f, uprightH - 1f)

        val torsoSampleBox = NormalizedBox(
            left = toNormX(torsoLeftU).coerceIn(0f, 1f),
            top = toNormY(torsoTopU).coerceIn(0f, 1f),
            right = toNormX(torsoRightU).coerceIn(0f, 1f),
            bottom = toNormY(torsoBottomU).coerceIn(0f, 1f)
        ).takeIf { it.right > it.left && it.bottom > it.top }

        val colorResult = if (torsoRightU > torsoLeftU + 4f && torsoBottomU > torsoTopU + 4f) {
            sampleTorsoColor(torsoLeftU, torsoTopU, torsoRightU, torsoBottomU)
        } else {
            TorsoColorResult()
        }

        // Crosshair sits at screen center (0.5, 0.5); prioritize HEAD for 2x damage!
        val crosshairZone = when {
            headBox?.contains(0.5f, 0.5f) == true -> HitZone.HEAD
            bodyBox?.contains(0.5f, 0.5f) == true -> HitZone.BODY
            legBox?.contains(0.5f, 0.5f) == true -> HitZone.LEGS
            else -> null
        }

        return DetectedTarget(
            headBox = headBox,
            bodyBox = bodyBox,
            legBox = legBox,
            torsoSampleBox = torsoSampleBox,
            matchedPlayerId = colorResult.matchedPlayer?.id,
            matchedUsername = colorResult.matchedPlayer?.username,
            matchedColor = colorResult.matchedPlayer?.bandColor,
            detectedSwatch = colorResult.dominantSwatch,
            detectedColorLabel = colorResult.dominantColorLabel,
            crosshairHitZone = crosshairZone,
            matchConfidence = colorResult.confidence
        )
    }

    private data class TorsoColorResult(
        val matchedPlayer: SquadMember? = null,
        val dominantSwatch: Color? = null,
        val dominantColorLabel: String? = null,
        val confidence: Float = 0f
    )

    private fun sampleTorsoBandColor(
        yPlane: ImageProxy.PlaneProxy,
        uPlane: ImageProxy.PlaneProxy,
        vPlane: ImageProxy.PlaneProxy,
        rawW: Int,
        rawH: Int,
        rotation: Int,
        leftU: Float,
        topU: Float,
        rightU: Float,
        bottomU: Float,
        candidates: List<SquadMember>
    ): TorsoColorResult {
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer
        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        val cols = 14
        val rows = 10
        val hsv = FloatArray(3)
        val paletteHits = IntArray(PlayerBandColor.entries.size)

        var validSamples = 0
        var totalSamples = 0
        var sinSum = 0.0
        var cosSum = 0.0
        var satSum = 0f
        var valSum = 0f

        for (r in 0 until rows) {
            val fy = if (rows > 1) r.toFloat() / (rows - 1) else 0.5f
            val uy = topU + (bottomU - topU) * fy
            for (c in 0 until cols) {
                val fx = if (cols > 1) c.toFloat() / (cols - 1) else 0.5f
                val ux = leftU + (rightU - leftU) * fx

                // Map upright coordinates back to raw ImageProxy sensor buffer
                val rawX: Int
                val rawY: Int
                when (rotation) {
                    90 -> {
                        rawX = uy.toInt()
                        rawY = (rawH - 1 - ux.toInt())
                    }
                    180 -> {
                        rawX = (rawW - 1 - ux.toInt())
                        rawY = (rawH - 1 - uy.toInt())
                    }
                    270 -> {
                        rawX = (rawW - 1 - uy.toInt())
                        rawY = ux.toInt()
                    }
                    else -> {
                        rawX = ux.toInt()
                        rawY = uy.toInt()
                    }
                }

                if (rawX !in 0 until rawW || rawY !in 0 until rawH) continue

                val yIdx = rawY * yRowStride + rawX * yPixelStride
                val uvX = rawX / 2
                val uvY = rawY / 2
                val uIdx = uvY * uRowStride + uvX * uPixelStride
                val vIdx = uvY * vRowStride + uvX * vPixelStride
                if (yIdx >= yBuf.limit() || uIdx >= uBuf.limit() || vIdx >= vBuf.limit()) continue

                totalSamples++
                val yVal = (yBuf.get(yIdx).toInt() and 0xFF)
                val uVal = (uBuf.get(uIdx).toInt() and 0xFF) - 128
                val vVal = (vBuf.get(vIdx).toInt() and 0xFF) - 128

                val red = (yVal + 1.370705f * vVal).toInt().coerceIn(0, 255)
                val green = (yVal - 0.337633f * uVal - 0.698001f * vVal).toInt().coerceIn(0, 255)
                val blue = (yVal + 1.732446f * uVal).toInt().coerceIn(0, 255)

                AndroidColor.RGBToHSV(red, green, blue, hsv)
                val h = hsv[0]
                val s = hsv[1]
                val v = hsv[2]

                // Reject grays/whites/blacks/deep shadows so only the colored chest band votes
                if (s < 0.45f || v < 0.22f) continue

                validSamples++
                val rad = Math.toRadians(h.toDouble())
                cosSum += cos(rad)
                sinSum += sin(rad)
                satSum += s
                valSum += v

                // One pixel gives one vote, only to the closest palette color.
                var nearest = -1
                var nearestDist = Float.MAX_VALUE
                for (i in PlayerBandColor.entries.indices) {
                    val band = PlayerBandColor.entries[i]
                    val dist = band.hueDistance(h)
                    if (dist <= band.maxHueDistance && dist < nearestDist) {
                        nearest = i
                        nearestDist = dist
                    }
                }
                if (nearest >= 0) paletteHits[nearest]++
            }
        }

        if (validSamples < 5) return TorsoColorResult()

        val avgHue = ((Math.toDegrees(atan2(sinSum, cosSum)) + 360.0) % 360.0).toFloat()
        val avgSat = (satSum / validSamples).coerceIn(0f, 1f)
        val avgVal = (valSum / validSamples).coerceIn(0f, 1f)
        val swatch = Color(AndroidColor.HSVToColor(floatArrayOf(avgHue, avgSat, avgVal)))

        var bestPaletteIdx = -1
        var bestPaletteCount = 0
        for (i in paletteHits.indices) {
            if (paletteHits[i] > bestPaletteCount) {
                bestPaletteCount = paletteHits[i]
                bestPaletteIdx = i
            }
        }
        val dominantLabel = if (bestPaletteIdx >= 0 && bestPaletteCount >= 4) {
            PlayerBandColor.entries[bestPaletteIdx].label
        } else {
            null
        }

        // The winning color must cover enough of the chest and clearly beat every other color.
        val runnerUp = paletteHits.indices
            .filter { it != bestPaletteIdx }
            .maxOfOrNull { paletteHits[it] } ?: 0
        val confidence = if (totalSamples > 0) bestPaletteCount.toFloat() / totalSamples else 0f
        val isClear = bestPaletteIdx >= 0 &&
            confidence >= MIN_COVERAGE &&
            bestPaletteCount >= runnerUp * 2
        // No match if nobody, or more than one player, wears that color.
        val matched = if (isClear) {
            candidates.singleOrNull { it.bandColor == PlayerBandColor.entries[bestPaletteIdx] }
        } else {
            null
        }

        return TorsoColorResult(
            matchedPlayer = matched,
            dominantSwatch = swatch,
            dominantColorLabel = dominantLabel,
            confidence = confidence
        )
    }

    companion object {
        private const val MIN_ANALYSIS_INTERVAL_MS = 45L
        private const val MIN_MATCH = 0.25f
        private const val MIN_COVERAGE = 0.30f
    }
}
