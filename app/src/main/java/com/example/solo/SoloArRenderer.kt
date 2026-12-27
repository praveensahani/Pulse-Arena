package com.example.solo

import android.content.Context
import android.hardware.display.DisplayManager
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.view.Display
import android.view.Surface
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class DroneOverlayItem(
    val id: Int,
    val screenX: Float, // 0..1 view normalized
    val screenY: Float, // 0..1 view normalized
    val hp: Int,
    val maxHp: Int,
    val distanceM: Float,
    val isTargeted: Boolean,
    val isHitFlashing: Boolean,
    val isAggressive: Boolean
)

data class OffscreenDroneArrow(
    val id: Int,
    val angleRad: Float, // screen angle: 0 = right, +pi/2 = down, -pi/2 = up, pi = left
    val distanceM: Float,
    val isAggressive: Boolean
)

data class HealthBoxOverlayItem(
    val id: Int,
    val screenX: Float, // 0..1 view normalized
    val screenY: Float, // 0..1 view normalized
    val distanceM: Float,
    val canPickup: Boolean
)

enum class SoloShotResult {
    HIT,
    DESTROYED,
    BLOCKED_BY_WALL,
    MISS
}

data class SoloSnapshot(
    val dronesAlive: Int = SoloArRenderer.TOTAL_DRONES,
    val totalDrones: Int = SoloArRenderer.TOTAL_DRONES,
    val isTracking: Boolean = false,
    val hasDepthMap: Boolean = false,
    val isAggressive: Boolean = false,
    val activeShooters: Int = 0,
    val healthBoxesLeft: Int = 0,
    val overlays: List<DroneOverlayItem> = emptyList(),
    val offscreenArrows: List<OffscreenDroneArrow> = emptyList(),
    val healthBoxOverlays: List<HealthBoxOverlayItem> = emptyList(),
    val targetedDroneId: Int? = null,
    val isCrosshairBlockedByWall: Boolean = false
)

/**
 * OpenGL ES 2.0 renderer integrating ARCore camera feed + Depth API occlusion
 * with:
 * - 6 chasing 3D sci-fi drones attacking from the player's front side
 * - Real-wall collision prevention for both drones and projectiles
 * - Global aggro escalation when any drone is hit (max 2 firing at once)
 * - Visible 3D enemy projectiles that damage the player
 * - 2 to 4 widely spaced 3D health boxes (+25 HP when close & tapped)
 * - Off-screen directional arrows for any drone outside the viewport
 */
class SoloArRenderer(
    private val context: Context,
    private val sessionProvider: () -> Session?,
    private val onSnapshot: (SoloSnapshot) -> Unit,
    private val onPlayerDamaged: (Int, Float) -> Unit
) : GLSurfaceView.Renderer {

    private class DroneEntity(
        val id: Int,
        var x: Float,
        var y: Float,
        var z: Float,
        val flankAngleRad: Float,
        val preferredDistM: Float,
        val heightOffsetM: Float,
        val phase: Float,
        val spinSpeed: Float,
        val accentR: Float,
        val accentG: Float,
        val accentB: Float,
        var nextFireAtMs: Long,
        var hp: Int = MAX_DRONE_HP,
        var hitFlashUntilMs: Long = 0L,
        var destroyScale: Float = 1f,
        var alive: Boolean = true,
        var hiddenSinceMs: Long = 0L
    )

    // Bullet mark: fixed in the room, or attached to a drone (droneId >= 0, x/y/z = offset).
    private class ImpactEntity(
        val droneId: Int,
        val x: Float,
        val y: Float,
        val z: Float,
        val untilMs: Long
    )

    private class ProjectileEntity(
        val shooterDroneId: Int,
        var x: Float,
        var y: Float,
        var z: Float,
        val vx: Float,
        val vy: Float,
        val vz: Float,
        val damage: Int,
        val spawnMs: Long
    )

    private class HealthBoxEntity(
        val id: Int,
        val x: Float,
        val y: Float,
        val z: Float,
        val phase: Float,
        var collected: Boolean = false,
        var lastDistM: Float = 99f
    )

    private val drones = mutableListOf<DroneEntity>()
    private val projectiles = mutableListOf<ProjectileEntity>()
    private val healthBoxes = mutableListOf<HealthBoxEntity>()
    private val impacts = mutableListOf<ImpactEntity>()
    private var zoom = 1f

    private var entitiesSpawned = false
    private var aggroActive = false
    private val pendingReset = AtomicBoolean(false)
    private val scopedRef = AtomicBoolean(false)
    private val matchFrozenRef = AtomicBoolean(false)

    // Latest camera matrices & depth snapshot
    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private val latestDepthLock = Any()
    private var depthWidth = 0
    private var depthHeight = 0
    private var depthBytes: ByteArray? = null
    private var depthOriginX = 0f
    private var depthOriginY = 0f
    private var depthAxisUX = 1f
    private var depthAxisUY = 0f
    private var depthAxisVX = 0f
    private var depthAxisVY = 1f
    private var hasValidDepth = false

    private var viewportW = 1280
    private var viewportH = 720
    private var startTimeMs = SystemClock.elapsedRealtime()
    @Volatile var paused = false
    private var lastFrameMs = SystemClock.elapsedRealtime()
    private var lastSnapshotEmitMs = 0L

    // GL handles
    private var cameraTexId = -1
    private var depthTexId = -1
    private var cameraProgram = 0
    private var droneProgram = 0

    private lateinit var bgQuadVerts: FloatBuffer
    private lateinit var bgNdcCoords: FloatBuffer
    private lateinit var bgTexCoords: FloatBuffer

    private lateinit var hullMesh: DroneMeshBuilder.MeshPart
    private lateinit var eyeMesh: DroneMeshBuilder.MeshPart
    private lateinit var haloMesh: DroneMeshBuilder.MeshPart
    private lateinit var projectileMesh: DroneMeshBuilder.MeshPart
    private lateinit var healthBoxMesh: DroneMeshBuilder.MeshPart
    private lateinit var healthCrossMesh: DroneMeshBuilder.MeshPart

    private var depthUploadBuffer: ByteBuffer? = null
    private val latestTargetedId = AtomicReference<Int?>(null)

    fun setScoped(scoped: Boolean) {
        scopedRef.set(scoped)
    }

    fun setMatchFrozen(frozen: Boolean) {
        matchFrozenRef.set(frozen)
    }

    fun requestReset() {
        pendingReset.set(true)
        matchFrozenRef.set(false)
    }

    /**
     * Collects a nearby health box if the player walked close enough (<= 2.4m).
     */
    fun collectHealthBox(boxId: Int): Boolean {
        return synchronized(this) {
            val box = healthBoxes.firstOrNull { it.id == boxId && !it.collected } ?: return@synchronized false
            if (box.lastDistM > HEALTH_BOX_PICKUP_DIST_M) return@synchronized false
            box.collected = true
            true
        }
    }

    /**
     * Tests the center crosshair ray against all alive drones and checks the real
     * ARCore depth buffer to block shots behind real walls/objects.
     * Hitting ANY drone turns ALL drones aggressive.
     */
    fun fireAtCrosshair(damage: Int): SoloShotResult {
        if (matchFrozenRef.get()) return SoloShotResult.MISS

        addImpact()

        val hitInfo = synchronized(this) {
            if (!entitiesSpawned) return@synchronized null
            val targetId = latestTargetedId.get() ?: return@synchronized null
            val drone = drones.firstOrNull { it.id == targetId && it.alive }
                ?: return@synchronized null

            val camDepth = computeViewDepth(drone.x, drone.y, drone.z)
            val realWallDepth = sampleDepthMetersAtViewUv(0.5f, 0.5f)
            if (realWallDepth != null && realWallDepth < camDepth - OCCLUSION_EPSILON_M) {
                return@synchronized Pair(drone, true)
            }
            Pair(drone, false)
        } ?: return SoloShotResult.MISS

        val (drone, blocked) = hitInfo
        if (blocked) return SoloShotResult.BLOCKED_BY_WALL

        val now = SystemClock.elapsedRealtime()
        return synchronized(this) {
            val wasCalm = !aggroActive
            aggroActive = true
            if (wasCalm) {
                // Immediately escalate fire timers for all surviving drones
                drones.forEach { d ->
                    if (d.alive) {
                        d.nextFireAtMs = minOf(d.nextFireAtMs, now + Random.nextLong(500L, 1600L))
                    }
                }
            }
            drone.hp = (drone.hp - damage).coerceAtLeast(0)
            drone.hitFlashUntilMs = now + 200L
            if (drone.hp <= 0) {
                drone.alive = false
                SoloShotResult.DESTROYED
            } else {
                SoloShotResult.HIT
            }
        }
    }

    /** Leaves a mark where the centre ray lands: on the aimed drone, else on the real surface. */
    private fun addImpact() {
        synchronized(this) {
            if (!entitiesSpawned) return
            val wall = sampleDepthMetersAtViewUv(0.5f, 0.5f)
            val target = latestTargetedId.get()?.let { id -> drones.firstOrNull { it.id == id && it.alive } }
            val droneDepth = target?.let { computeViewDepth(it.x, it.y, it.z) }
            val onDrone = droneDepth != null && (wall == null || wall >= droneDepth - OCCLUSION_EPSILON_M)
            val depth = when {
                onDrone -> droneDepth!! - 0.2f
                wall != null -> wall - 0.02f
                else -> return
            }.coerceAtLeast(0.2f)

            // Camera position and forward direction recovered from the view matrix
            val v = viewMatrix
            val camX = -(v[0] * v[12] + v[1] * v[13] + v[2] * v[14])
            val camY = -(v[4] * v[12] + v[5] * v[13] + v[6] * v[14])
            val camZ = -(v[8] * v[12] + v[9] * v[13] + v[10] * v[14])
            val px = camX - v[2] * depth
            val py = camY - v[6] * depth
            val pz = camZ - v[10] * depth
            val until = SystemClock.elapsedRealtime() + IMPACT_LIFE_MS

            if (onDrone && target != null) {
                impacts.add(ImpactEntity(target.id, px - target.x, py - target.y, pz - target.z, until))
            } else {
                impacts.add(ImpactEntity(-1, px, py, pz, until))
            }
            if (impacts.size > 24) impacts.removeAt(0)
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.02f, 0.03f, 0.07f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)

        val texIds = IntArray(2)
        GLES20.glGenTextures(2, texIds, 0)
        cameraTexId = texIds[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        depthTexId = texIds[1]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        cameraProgram = buildProgram(CAM_VERT, CAM_FRAG)
        droneProgram = buildProgram(DRONE_VERT, DRONE_FRAG)

        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        bgQuadVerts = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(quad); position(0)
        }
        bgNdcCoords = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(quad); position(0)
        }
        bgTexCoords = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

        hullMesh = DroneMeshBuilder.buildHull()
        eyeMesh = DroneMeshBuilder.buildEyeCore()
        haloMesh = DroneMeshBuilder.buildHaloRing()
        projectileMesh = DroneMeshBuilder.buildProjectile()
        healthBoxMesh = DroneMeshBuilder.buildHealthBox()
        healthCrossMesh = DroneMeshBuilder.buildHealthCross()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val session = sessionProvider() ?: return
        val displayRotation = getDisplayRotation()
        session.setDisplayGeometry(displayRotation, viewportW, viewportH)
        session.setCameraTextureName(cameraTexId)

        val frame: Frame = try {
            session.update()
        } catch (_: Throwable) {
            return
        }

        val targetZoom = if (scopedRef.get()) SCOPE_ZOOM else 1f
        zoom += (targetZoom - zoom) * 0.25f
        drawCameraBackground(frame)
        updateDepthTexture(frame)

        val camera = frame.camera
        val tracking = camera.trackingState == TrackingState.TRACKING
        if (!tracking) {
            emitSnapshotThrottled(isTracking = false, camX = 0f, camY = 0f, camZ = 0f)
            return
        }

        camera.getViewMatrix(viewMatrix, 0)
        camera.getProjectionMatrix(projMatrix, 0, 0.1f, 40f)
        projMatrix[0] *= zoom
        projMatrix[5] *= zoom
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        val camX = camera.pose.tx()
        val camY = camera.pose.ty()
        val camZ = camera.pose.tz()
        val camZAxis = camera.pose.zAxis

        val nowMs = SystemClock.elapsedRealtime()
        val dtSec = ((nowMs - lastFrameMs) / 1000f).coerceIn(0.001f, 0.08f)
        lastFrameMs = nowMs

        if (!entitiesSpawned || pendingReset.getAndSet(false)) {
            synchronized(this) {
                spawnArenaEntities(camX, camY, camZ, camZAxis, nowMs)
                entitiesSpawned = true
            }
        }

        val elapsedSec = (nowMs - startTimeMs) / 1000f

        if (paused) {
            // Push the drones' next shots back so they do not all fire on resume.
            drones.forEach { it.nextFireAtMs += (dtSec * 1000f).toLong() }
        } else if (!matchFrozenRef.get()) {
            updateDronesAndProjectiles(dtSec, elapsedSec, nowMs, camX, camY, camZ, camZAxis)
        }

        drawArenaGeometry(elapsedSec, nowMs, camX, camY, camZ)
        emitSnapshotThrottled(isTracking = true, camX = camX, camY = camY, camZ = camZ)
    }

    private fun spawnArenaEntities(camX: Float, camY: Float, camZ: Float, zAxis: FloatArray, nowMs: Long) {
        drones.clear()
        projectiles.clear()
        healthBoxes.clear()
        impacts.clear()
        aggroActive = false

        var fwdX = -zAxis[0]
        var fwdZ = -zAxis[2]
        val fwdLen = hypot(fwdX, fwdZ).coerceAtLeast(1e-4f)
        fwdX /= fwdLen
        fwdZ /= fwdLen
        val rightX = -fwdZ
        val rightZ = fwdX

        // 6 drones arranged in front of the player across flanking angles
        val specs = listOf(
            // (forwardDist, flankAngleDeg, heightOffset, r, g, b)
            floatArrayOf(2.6f, -26f, 0.22f, 0.00f, 0.94f, 1.00f),
            floatArrayOf(2.7f, 26f, 0.30f, 1.00f, 0.16f, 0.52f),
            floatArrayOf(3.2f, 0f, 0.52f, 1.00f, 0.72f, 0.00f),
            floatArrayOf(3.5f, -44f, -0.05f, 0.66f, 0.33f, 0.97f),
            floatArrayOf(3.6f, 44f, 0.08f, 0.00f, 0.90f, 0.61f),
            floatArrayOf(4.2f, -10f, 0.18f, 1.00f, 0.30f, 0.38f)
        )

        specs.forEachIndexed { idx, s ->
            val dist = s[0]
            val ang = Math.toRadians(s[1].toDouble()).toFloat()
            val dirX = fwdX * cos(ang) + rightX * sin(ang)
            val dirZ = fwdZ * cos(ang) + rightZ * sin(ang)
            drones.add(
                DroneEntity(
                    id = idx,
                    x = camX + dirX * dist,
                    y = camY + s[2],
                    z = camZ + dirZ * dist,
                    flankAngleRad = ang,
                    preferredDistM = 2.0f + (idx % 3) * 0.45f,
                    heightOffsetM = s[2],
                    phase = idx * 1.15f,
                    spinSpeed = 120f + (idx % 3) * 30f,
                    accentR = s[3],
                    accentG = s[4],
                    accentB = s[5],
                    nextFireAtMs = nowMs + Random.nextLong(2200L, 4600L) + idx * 450L
                )
            )
        }

        // Spawn 2 to 4 health boxes placed far apart around the room
        val boxCount = Random.nextInt(2, 5) // 2, 3, or 4
        val boxSpots = listOf(
            // Widely separated room coordinates (forwardM, rightOffsetM, heightOffsetM)
            floatArrayOf(2.8f, -2.4f, -0.45f), // far front-left
            floatArrayOf(3.8f, 2.7f, -0.45f),  // far front-right
            floatArrayOf(-1.6f, -2.6f, -0.45f),// far rear-left
            floatArrayOf(-1.4f, 2.9f, -0.45f)  // far rear-right
        ).shuffled()

        for (i in 0 until boxCount) {
            val spot = boxSpots[i]
            healthBoxes.add(
                HealthBoxEntity(
                    id = i,
                    x = camX + fwdX * spot[0] + rightX * spot[1],
                    y = camY + spot[2],
                    z = camZ + fwdZ * spot[0] + rightZ * spot[1],
                    phase = i * 1.7f
                )
            )
        }
    }

    private fun updateDronesAndProjectiles(
        dtSec: Float,
        elapsedSec: Float,
        nowMs: Long,
        camX: Float,
        camY: Float,
        camZ: Float,
        zAxis: FloatArray
    ) {
        var fwdX = -zAxis[0]
        var fwdZ = -zAxis[2]
        val fwdLen = hypot(fwdX, fwdZ).coerceAtLeast(1e-4f)
        fwdX /= fwdLen
        fwdZ /= fwdLen
        val rightX = -fwdZ
        val rightZ = fwdX

        var pendingPlayerDamage = 0
        var lastHitRelAngleDeg = 0f
        synchronized(this) {
            val speedMult = if (aggroActive) 1.85f else 1.0f
            val strafeAmp = if (aggroActive) 0.58f else 0.24f
            val bobAmp = if (aggroActive) 0.24f else 0.11f

            // Track distinct drones currently holding live projectiles (MAX 2 firing at once)
            val activeShooterIds = projectiles.map { it.shooterDroneId }.toMutableSet()

            // --- Update Drones: chase from front side, avoid real walls, fire projectiles ---
            drones.forEach { d ->
                if (!d.alive) {
                    d.destroyScale = (d.destroyScale - dtSec * 3.8f).coerceAtLeast(0f)
                    return@forEach
                }

                // Desired position in the front hemisphere of the player (front-side attack bias)
                val dynamicAngle = d.flankAngleRad + sin(elapsedSec * (if (aggroActive) 1.35f else 0.55f) + d.phase) * strafeAmp
                val desiredDirX = fwdX * cos(dynamicAngle) + rightX * sin(dynamicAngle)
                val desiredDirZ = fwdZ * cos(dynamicAngle) + rightZ * sin(dynamicAngle)
                val desiredDist = if (aggroActive) (d.preferredDistM - 0.35f).coerceAtLeast(1.55f) else d.preferredDistM

                val goalX = camX + desiredDirX * desiredDist
                val goalY = camY + d.heightOffsetM + sin(elapsedSec * (if (aggroActive) 2.5f else 1.4f) + d.phase) * bobAmp
                val goalZ = camZ + desiredDirZ * desiredDist

                val toGoalX = goalX - d.x
                val toGoalY = goalY - d.y
                val toGoalZ = goalZ - d.z
                val goalDist = sqrt(toGoalX * toGoalX + toGoalY * toGoalY + toGoalZ * toGoalZ).coerceAtLeast(1e-4f)
                val stepSpeed = (if (goalDist > 1.0f) 0.95f else 0.52f) * speedMult
                val moveStep = (stepSpeed * dtSec).coerceAtMost(goalDist)

                val candX = d.x + (toGoalX / goalDist) * moveStep
                val candY = d.y + (toGoalY / goalDist) * moveStep
                val candZ = d.z + (toGoalZ / goalDist) * moveStep

                // Wall collision guard using live ARCore depth buffer
                if (!isPointBlockedByWall(candX, candY, candZ, WALL_MARGIN_DRONE_M)) {
                    d.x = candX
                    d.y = candY
                    d.z = candZ
                } else {
                    // Slide slightly upward/laterally instead of clipping through a real wall
                    val slideY = d.y + sin(elapsedSec * 2.2f + d.phase) * 0.25f * dtSec
                    if (!isPointBlockedByWall(d.x, slideY, d.z, WALL_MARGIN_DRONE_M)) {
                        d.y = slideY
                    }
                }

                // A drone hidden behind a real wall could never be shot, so bring it in front.
                if (isPointBlockedByWall(d.x, d.y, d.z, 0f)) {
                    if (d.hiddenSinceMs == 0L) {
                        d.hiddenSinceMs = nowMs
                    } else if (nowMs - d.hiddenSinceMs > HIDDEN_LIMIT_MS) {
                        val k = 0.7f
                        d.x = camX + (d.x - camX) * k
                        d.y = camY + (d.y - camY) * k
                        d.z = camZ + (d.z - camZ) * k
                        d.hiddenSinceMs = nowMs - HIDDEN_LIMIT_MS + 250L
                    }
                } else {
                    d.hiddenSinceMs = 0L
                }

                // Prevent overlapping directly inside the player's face
                val dxP = d.x - camX
                val dzP = d.z - camZ
                val flatDist = hypot(dxP, dzP)
                if (flatDist < 1.25f && flatDist > 1e-4f && d.hiddenSinceMs == 0L) {
                    val push = 1.25f - flatDist
                    d.x += (dxP / flatDist) * push
                    d.z += (dzP / flatDist) * push
                }

                // Drone firing logic (MAX 2 drones firing simultaneously, only if unobstructed!)
                val canFireNow = nowMs >= d.nextFireAtMs &&
                    (activeShooterIds.size < MAX_SIMULTANEOUS_SHOOTERS || d.id in activeShooterIds)

                if (canFireNow) {
                    val occluded = isPointBlockedByWall(d.x, d.y, d.z, OCCLUSION_EPSILON_M)
                    val toPlayerLen = sqrt(
                        (camX - d.x) * (camX - d.x) +
                            (camY - d.y) * (camY - d.y) +
                            (camZ - d.z) * (camZ - d.z)
                    )
                    if (!occluded && toPlayerLen in 0.8f..7.5f) {
                        val projSpeed = if (aggroActive) 5.2f else 3.5f
                        val vx = ((camX - d.x) / toPlayerLen) * projSpeed
                        val vy = ((camY - d.y - 0.06f) / toPlayerLen) * projSpeed
                        val vz = ((camZ - d.z) / toPlayerLen) * projSpeed
                        projectiles.add(
                            ProjectileEntity(
                                shooterDroneId = d.id,
                                x = d.x + vx * 0.08f,
                                y = d.y + vy * 0.08f,
                                z = d.z + vz * 0.08f,
                                vx = vx,
                                vy = vy,
                                vz = vz,
                                damage = PROJECTILE_DAMAGE,
                                spawnMs = nowMs
                            )
                        )
                        activeShooterIds.add(d.id)
                    }
                    d.nextFireAtMs = nowMs + if (aggroActive) {
                        Random.nextLong(1450L, 2350L)
                    } else {
                        Random.nextLong(3800L, 5600L)
                    }
                }
            }

            // --- Update Enemy Projectiles: move, collide with real walls, or hit player ---
            val iter = projectiles.iterator()
            while (iter.hasNext()) {
                val p = iter.next()
                if (nowMs - p.spawnMs > 3200L) {
                    iter.remove()
                    continue
                }
                p.x += p.vx * dtSec
                p.y += p.vy * dtSec
                p.z += p.vz * dtSec

                // Real-wall impact check: destroy projectile immediately if it hits a wall
                if (isPointBlockedByWall(p.x, p.y, p.z, WALL_MARGIN_PROJECTILE_M)) {
                    iter.remove()
                    continue
                }

                // Player impact check
                val distToCam = sqrt(
                    (p.x - camX) * (p.x - camX) +
                        (p.y - camY) * (p.y - camY) +
                        (p.z - camZ) * (p.z - camZ)
                )
                if (distToCam <= PLAYER_HIT_RADIUS_M) {
                    val fromX = -p.vx
                    val fromZ = -p.vz
                    val dotFwd = fromX * fwdX + fromZ * fwdZ
                    val dotRight = fromX * rightX + fromZ * rightZ
                    lastHitRelAngleDeg = Math.toDegrees(atan2(dotRight.toDouble(), dotFwd.toDouble())).toFloat()
                    pendingPlayerDamage += p.damage
                    iter.remove()
                }
            }
        }

        if (pendingPlayerDamage > 0 && !matchFrozenRef.get()) {
            onPlayerDamaged(pendingPlayerDamage, lastHitRelAngleDeg)
        }
    }

    /**
     * Checks whether a 3D world point is behind (or intersecting) a real wall/object
     * according to the latest ARCore 16-bit depth map.
     */
    private fun isPointBlockedByWall(wx: Float, wy: Float, wz: Float, marginM: Float): Boolean {
        val clip = FloatArray(4)
        Matrix.multiplyMV(clip, 0, vpMatrix, 0, floatArrayOf(wx, wy, wz, 1f), 0)
        if (clip[3] <= 0.08f) return false
        val ndcX = clip[0] / clip[3]
        val ndcY = clip[1] / clip[3]
        if (ndcX < -1f || ndcX > 1f || ndcY < -1f || ndcY > 1f) return false
        val viewX = (ndcX + 1f) * 0.5f
        val viewY = (1f - ndcY) * 0.5f
        val pointDepth = computeViewDepth(wx, wy, wz)
        val wallDepth = sampleDepthMetersAtViewUv(viewX, viewY) ?: return false
        return wallDepth < pointDepth + marginM
    }

    private fun drawCameraBackground(frame: Frame) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)

        bgNdcCoords.position(0)
        bgTexCoords.position(0)
        frame.transformCoordinates2d(
            Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
            bgNdcCoords,
            Coordinates2d.TEXTURE_NORMALIZED,
            bgTexCoords
        )

        GLES20.glUseProgram(cameraProgram)
        val aPos = GLES20.glGetAttribLocation(cameraProgram, "aPosition")
        val aTex = GLES20.glGetAttribLocation(cameraProgram, "aTexCoord")
        val uTex = GLES20.glGetUniformLocation(cameraProgram, "uCameraTex")

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES20.glUniform1i(uTex, 0)

        bgQuadVerts.position(0)
        for (i in 0 until 4) {
            bgQuadVerts.put(i * 2, bgNdcCoords.get(i * 2) * zoom)
            bgQuadVerts.put(i * 2 + 1, bgNdcCoords.get(i * 2 + 1) * zoom)
        }
        bgTexCoords.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, bgQuadVerts)
        GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, bgTexCoords)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aTex)

        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun updateDepthTexture(frame: Frame) {
        val lo = 0.5f - 0.5f / zoom
        val hi = 0.5f + 0.5f / zoom
        val cornersIn = floatArrayOf(lo, lo, hi, lo, lo, hi)
        val cornersOut = FloatArray(6)
        frame.transformCoordinates2d(
            Coordinates2d.VIEW_NORMALIZED,
            cornersIn,
            Coordinates2d.TEXTURE_NORMALIZED,
            cornersOut
        )

        val depthImage = try {
            frame.acquireDepthImage16Bits()
        } catch (_: NotYetAvailableException) {
            return
        } catch (_: Throwable) {
            return
        }

        try {
            val w = depthImage.width
            val h = depthImage.height
            val plane = depthImage.planes[0]
            val src = plane.buffer
            val rowStride = plane.rowStride
            val expectedBytes = w * h * 2

            var localBuf = depthUploadBuffer
            if (localBuf == null || localBuf.capacity() < expectedBytes) {
                localBuf = ByteBuffer.allocateDirect(expectedBytes).order(ByteOrder.nativeOrder())
                depthUploadBuffer = localBuf
            }
            localBuf.position(0)

            val cpuCopy = ByteArray(expectedBytes)
            val rowBuf = ByteArray(w * 2)
            for (y in 0 until h) {
                src.position(y * rowStride)
                src.get(rowBuf, 0, w * 2)
                localBuf.put(rowBuf)
                System.arraycopy(rowBuf, 0, cpuCopy, y * w * 2, w * 2)
            }
            localBuf.position(0)

            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexId)
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 2)
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                GLES20.GL_LUMINANCE_ALPHA,
                w,
                h,
                0,
                GLES20.GL_LUMINANCE_ALPHA,
                GLES20.GL_UNSIGNED_BYTE,
                localBuf
            )

            synchronized(latestDepthLock) {
                depthWidth = w
                depthHeight = h
                depthBytes = cpuCopy
                depthOriginX = cornersOut[0]
                depthOriginY = cornersOut[1]
                depthAxisUX = cornersOut[2] - cornersOut[0]
                depthAxisUY = cornersOut[3] - cornersOut[1]
                depthAxisVX = cornersOut[4] - cornersOut[0]
                depthAxisVY = cornersOut[5] - cornersOut[1]
                hasValidDepth = true
            }
        } finally {
            depthImage.close()
        }
    }

    private fun drawArenaGeometry(elapsedSec: Float, nowMs: Long, camX: Float, camY: Float, camZ: Float) {
        GLES20.glUseProgram(droneProgram)

        val aPos = GLES20.glGetAttribLocation(droneProgram, "aPosition")
        val aNormal = GLES20.glGetAttribLocation(droneProgram, "aNormal")
        val uMvp = GLES20.glGetUniformLocation(droneProgram, "uMvp")
        val uMv = GLES20.glGetUniformLocation(droneProgram, "uMv")
        val uColor = GLES20.glGetUniformLocation(droneProgram, "uColor")
        val uEmissive = GLES20.glGetUniformLocation(droneProgram, "uEmissive")
        val uViewport = GLES20.glGetUniformLocation(droneProgram, "uViewportSize")
        val uDepthTex = GLES20.glGetUniformLocation(droneProgram, "uDepthTex")
        val uUseDepth = GLES20.glGetUniformLocation(droneProgram, "uUseDepth")
        val uDepthOrigin = GLES20.glGetUniformLocation(droneProgram, "uDepthOrigin")
        val uDepthAxisU = GLES20.glGetUniformLocation(droneProgram, "uDepthAxisU")
        val uDepthAxisV = GLES20.glGetUniformLocation(droneProgram, "uDepthAxisV")

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexId)
        GLES20.glUniform1i(uDepthTex, 1)
        GLES20.glUniform2f(uViewport, viewportW.toFloat(), viewportH.toFloat())

        synchronized(latestDepthLock) {
            GLES20.glUniform1i(uUseDepth, if (hasValidDepth) 1 else 0)
            GLES20.glUniform2f(uDepthOrigin, depthOriginX, depthOriginY)
            GLES20.glUniform2f(uDepthAxisU, depthAxisUX, depthAxisUY)
            GLES20.glUniform2f(uDepthAxisV, depthAxisVX, depthAxisVY)
        }

        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glEnableVertexAttribArray(aNormal)

        synchronized(this) {
            val pulseAggro = 0.5f + 0.5f * sin(elapsedSec * 9f)

            // 1. Draw Drones
            drones.forEach { d ->
                if (!d.alive && d.destroyScale <= 0.04f) return@forEach

                val yawDeg = Math.toDegrees(
                    atan2((camX - d.x).toDouble(), (camZ - d.z).toDouble())
                ).toFloat()
                val isHitFlash = nowMs < d.hitFlashUntilMs
                val shake = if (isHitFlash) sin(elapsedSec * 80f) * 0.03f else 0f
                val s = d.destroyScale

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, d.x + shake, d.y, d.z)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, sin(elapsedSec * (if (aggroActive) 3.4f else 1.4f) + d.phase) * (if (aggroActive) 13f else 7f), 0f, 0f, 1f)
                Matrix.scaleM(modelMatrix, 0, s, s, s)

                Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMv, 1, false, mvMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)

                if (isHitFlash) {
                    GLES20.glUniform3f(uColor, 1f, 0.96f, 0.96f)
                    GLES20.glUniform1f(uEmissive, 0.92f)
                } else {
                    GLES20.glUniform3f(uColor, 0.14f, 0.18f, 0.28f)
                    GLES20.glUniform1f(uEmissive, if (aggroActive) 0.18f else 0.10f)
                }
                drawMesh(hullMesh, aPos, aNormal)

                // Eye turns fierce pulsing red/crimson when aggressive
                if (isHitFlash || aggroActive) {
                    GLES20.glUniform3f(uColor, 1f, 0.14f + 0.16f * pulseAggro, 0.22f)
                    GLES20.glUniform1f(uEmissive, 0.95f)
                } else {
                    GLES20.glUniform3f(uColor, d.accentR, d.accentG, d.accentB)
                    GLES20.glUniform1f(uEmissive, 0.92f)
                }
                drawMesh(eyeMesh, aPos, aNormal)

                // Spinning halo ring
                Matrix.rotateM(modelMatrix, 0, elapsedSec * d.spinSpeed * (if (aggroActive) 2.2f else 1f), 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, 14f, 1f, 0f, 0f)
                Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMv, 1, false, mvMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
                if (aggroActive) {
                    GLES20.glUniform3f(uColor, 1f, 0.22f, 0.35f)
                } else {
                    GLES20.glUniform3f(uColor, d.accentR, d.accentG, d.accentB)
                }
                GLES20.glUniform1f(uEmissive, 0.85f)
                drawMesh(haloMesh, aPos, aNormal)
            }

            // Bullet marks (stay for a few seconds)
            impacts.removeAll { it.untilMs <= nowMs }
            impacts.forEach { mark ->
                var mx = mark.x
                var my = mark.y
                var mz = mark.z
                if (mark.droneId >= 0) {
                    val d = drones.firstOrNull { it.id == mark.droneId && it.alive } ?: return@forEach
                    mx += d.x
                    my += d.y
                    mz += d.z
                }
                val s = 0.3f * ((mark.untilMs - nowMs) / 800f).coerceIn(0f, 1f)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, mx, my, mz)
                Matrix.scaleM(modelMatrix, 0, s, s, s)
                Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMv, 1, false, mvMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
                GLES20.glUniform3f(uColor, 1f, 0.72f, 0.15f)
                GLES20.glUniform1f(uEmissive, 1.0f)
                drawMesh(projectileMesh, aPos, aNormal)
            }

            // 2. Draw visible enemy plasma projectiles
            projectiles.forEach { p ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, p.x, p.y, p.z)
                val yaw = Math.toDegrees(atan2(p.vx.toDouble(), p.vz.toDouble())).toFloat()
                Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, elapsedSec * 480f, 0f, 0f, 1f)
                Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMv, 1, false, mvMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
                GLES20.glUniform3f(uColor, 1f, 0.24f, 0.38f)
                GLES20.glUniform1f(uEmissive, 1.0f)
                drawMesh(projectileMesh, aPos, aNormal)
            }

            // 3. Draw 3D Health Boxes (emerald + bright white cross emblem)
            healthBoxes.forEach { box ->
                if (box.collected) return@forEach
                val bobY = box.y + sin(elapsedSec * 2.0f + box.phase) * 0.06f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, box.x, bobY, box.z)
                Matrix.rotateM(modelMatrix, 0, elapsedSec * 55f + box.id * 45f, 0f, 1f, 0f)
                Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMv, 1, false, mvMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)

                GLES20.glUniform3f(uColor, 0.02f, 0.85f, 0.56f)
                GLES20.glUniform1f(uEmissive, 0.58f)
                drawMesh(healthBoxMesh, aPos, aNormal)

                GLES20.glUniform3f(uColor, 0.96f, 1f, 0.98f)
                GLES20.glUniform1f(uEmissive, 0.92f)
                drawMesh(healthCrossMesh, aPos, aNormal)
            }
        }

        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNormal)
    }

    private fun drawMesh(mesh: DroneMeshBuilder.MeshPart, aPos: Int, aNormal: Int) {
        mesh.vertexBuffer.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, DroneMeshBuilder.STRIDE_BYTES, mesh.vertexBuffer)
        mesh.vertexBuffer.position(3)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, DroneMeshBuilder.STRIDE_BYTES, mesh.vertexBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount)
    }

    private fun emitSnapshotThrottled(isTracking: Boolean, camX: Float, camY: Float, camZ: Float) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSnapshotEmitMs < 40L) return
        lastSnapshotEmitMs = now

        val depthReady = synchronized(latestDepthLock) { hasValidDepth }
        val overlays = mutableListOf<DroneOverlayItem>()
        val arrows = mutableListOf<OffscreenDroneArrow>()
        val boxOverlays = mutableListOf<HealthBoxOverlayItem>()
        var bestTargetId: Int? = null
        var bestTargetDist = Float.MAX_VALUE
        var aliveCount = 0
        var centerBlocked = false
        var activeShooters = 0
        var boxesLeft = 0

        if (isTracking && entitiesSpawned) {
            val clipVec = FloatArray(4)
            val camVec = FloatArray(4)
            synchronized(this) {
                activeShooters = projectiles.map { it.shooterDroneId }.distinct().size

                drones.forEach { d ->
                    if (!d.alive) return@forEach
                    aliveCount++

                    val worldDist = sqrt(
                        (d.x - camX) * (d.x - camX) +
                            (d.y - camY) * (d.y - camY) +
                            (d.z - camZ) * (d.z - camZ)
                    )
                    Matrix.multiplyMV(camVec, 0, viewMatrix, 0, floatArrayOf(d.x, d.y, d.z, 1f), 0)
                    Matrix.multiplyMV(clipVec, 0, vpMatrix, 0, floatArrayOf(d.x, d.y, d.z, 1f), 0)

                    val inFront = clipVec[3] > 0.05f
                    val ndcX = if (inFront) clipVec[0] / clipVec[3] else Float.POSITIVE_INFINITY
                    val ndcY = if (inFront) clipVec[1] / clipVec[3] else Float.POSITIVE_INFINITY
                    val onScreen = inFront && ndcX in -0.96f..0.96f && ndcY in -0.96f..0.96f

                    if (!onScreen) {
                        // Compute crisp screen-plane angle pointing straight toward the off-screen drone
                        val sx = camVec[0]
                        val sy = -camVec[1] // view Y grows downward
                        val angle = atan2(sy.toDouble(), sx.toDouble()).toFloat()
                        arrows.add(
                            OffscreenDroneArrow(
                                id = d.id,
                                angleRad = angle,
                                distanceM = worldDist,
                                isAggressive = aggroActive
                            )
                        )
                        return@forEach
                    }

                    val viewX = (ndcX + 1f) * 0.5f
                    val viewY = (1f - ndcY) * 0.5f
                    val viewDepth = (-camVec[2]).coerceAtLeast(0.05f)

                    val wallDepth = sampleDepthMetersAtViewUv(viewX, viewY)
                    val occluded = wallDepth != null && wallDepth < viewDepth - OCCLUSION_EPSILON_M
                    if (occluded) return@forEach

                    Matrix.multiplyMV(clipVec, 0, vpMatrix, 0, floatArrayOf(d.x, d.y + 0.34f, d.z, 1f), 0)
                    val barY = if (clipVec[3] > 0.05f) {
                        ((1f - clipVec[1] / clipVec[3]) * 0.5f).coerceIn(0.06f, 0.88f)
                    } else {
                        (viewY - 0.08f).coerceIn(0.06f, 0.88f)
                    }

                    val projectedRadius = (DRONE_HIT_RADIUS_M * projMatrix[5] / (2f * viewDepth)).coerceIn(0.055f, 0.22f)
                    val aspect = viewportW.toFloat() / viewportH.toFloat()
                    val distFromCenter = hypot((viewX - 0.5f) * aspect, viewY - 0.5f)
                    val inCrosshair = distFromCenter <= projectedRadius
                    if (inCrosshair && viewDepth < bestTargetDist) {
                        bestTargetDist = viewDepth
                        bestTargetId = d.id
                        val centerWall = sampleDepthMetersAtViewUv(0.5f, 0.5f)
                        centerBlocked = centerWall != null && centerWall < viewDepth - OCCLUSION_EPSILON_M
                    }

                    overlays.add(
                        DroneOverlayItem(
                            id = d.id,
                            screenX = viewX,
                            screenY = barY,
                            hp = d.hp,
                            maxHp = MAX_DRONE_HP,
                            distanceM = viewDepth,
                            isTargeted = inCrosshair,
                            isHitFlashing = now < d.hitFlashUntilMs,
                            isAggressive = aggroActive
                        )
                    )
                }

                // Project visible Health Boxes for tap-to-collect pickup
                healthBoxes.forEach { box ->
                    if (box.collected) return@forEach
                    boxesLeft++
                    val dist = sqrt(
                        (box.x - camX) * (box.x - camX) +
                            (box.y - camY) * (box.y - camY) +
                            (box.z - camZ) * (box.z - camZ)
                    )
                    box.lastDistM = dist
                    Matrix.multiplyMV(clipVec, 0, vpMatrix, 0, floatArrayOf(box.x, box.y + 0.16f, box.z, 1f), 0)
                    if (clipVec[3] <= 0.05f) return@forEach
                    val ndcX = clipVec[0] / clipVec[3]
                    val ndcY = clipVec[1] / clipVec[3]
                    if (ndcX !in -0.95f..0.95f || ndcY !in -0.95f..0.95f) return@forEach

                    val viewX = (ndcX + 1f) * 0.5f
                    val viewY = (1f - ndcY) * 0.5f
                    val viewDepth = computeViewDepth(box.x, box.y, box.z)
                    val wallDepth = sampleDepthMetersAtViewUv(viewX, viewY)
                    if (wallDepth != null && wallDepth < viewDepth - OCCLUSION_EPSILON_M) return@forEach

                    boxOverlays.add(
                        HealthBoxOverlayItem(
                            id = box.id,
                            screenX = viewX,
                            screenY = viewY,
                            distanceM = dist,
                            canPickup = dist <= HEALTH_BOX_PICKUP_DIST_M
                        )
                    )
                }
            }
        } else {
            aliveCount = synchronized(this) {
                if (!entitiesSpawned || pendingReset.get()) TOTAL_DRONES else drones.count { it.alive }
            }
        }
        if (pendingReset.get()) aliveCount = TOTAL_DRONES

        latestTargetedId.set(bestTargetId)
        onSnapshot(
            SoloSnapshot(
                dronesAlive = aliveCount,
                totalDrones = TOTAL_DRONES,
                isTracking = isTracking,
                hasDepthMap = depthReady,
                isAggressive = aggroActive,
                activeShooters = activeShooters,
                healthBoxesLeft = boxesLeft,
                overlays = overlays,
                offscreenArrows = arrows,
                healthBoxOverlays = boxOverlays,
                targetedDroneId = bestTargetId,
                isCrosshairBlockedByWall = centerBlocked
            )
        )
    }

    private fun computeViewDepth(wx: Float, wy: Float, wz: Float): Float {
        val v = floatArrayOf(wx, wy, wz, 1f)
        val out = FloatArray(4)
        Matrix.multiplyMV(out, 0, viewMatrix, 0, v, 0)
        return (-out[2]).coerceAtLeast(0.05f)
    }

    private fun sampleDepthMetersAtViewUv(viewX: Float, viewY: Float): Float? {
        synchronized(latestDepthLock) {
            val bytes = depthBytes ?: return null
            if (!hasValidDepth || depthWidth <= 0 || depthHeight <= 0) return null
            val u = (depthOriginX + viewX * depthAxisUX + viewY * depthAxisVX).coerceIn(0f, 1f)
            val v = (depthOriginY + viewX * depthAxisUY + viewY * depthAxisVY).coerceIn(0f, 1f)
            val px = (u * (depthWidth - 1)).toInt().coerceIn(0, depthWidth - 1)
            val py = (v * (depthHeight - 1)).toInt().coerceIn(0, depthHeight - 1)
            val idx = (py * depthWidth + px) * 2
            if (idx + 1 >= bytes.size) return null
            val lo = bytes[idx].toInt() and 0xFF
            val hi = bytes[idx + 1].toInt() and 0xFF
            val mm = lo or (hi shl 8)
            if (mm < 50 || mm > 20000) return null
            return mm * 0.001f
        }
    }

    private fun getDisplayRotation(): Int {
        val dm = context.getSystemService(DisplayManager::class.java)
        return dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
    }

    private fun buildProgram(vertSrc: String, fragSrc: String): Int {
        val vert = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc)
        val frag = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        return GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vert)
            GLES20.glAttachShader(prog, frag)
            GLES20.glLinkProgram(prog)
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
        }
    }

    companion object {
        const val TOTAL_DRONES = 6
        const val MAX_DRONE_HP = 100
        const val PLAYER_MAX_HP = 400
        const val HEALTH_BOX_HEAL = 25
        private const val HEALTH_BOX_PICKUP_DIST_M = 2.4f
        private const val PROJECTILE_DAMAGE = 12
        private const val MAX_SIMULTANEOUS_SHOOTERS = 2
        private const val PLAYER_HIT_RADIUS_M = 0.44f
        private const val DRONE_HIT_RADIUS_M = 0.44f
        private const val OCCLUSION_EPSILON_M = 0.04f
        private const val SCOPE_ZOOM = 1.85f
        private const val IMPACT_LIFE_MS = 3000L
        private const val HIDDEN_LIMIT_MS = 2500L
        private const val WALL_MARGIN_DRONE_M = 0.16f
        private const val WALL_MARGIN_PROJECTILE_M = 0.06f

        private const val CAM_VERT = """
            attribute vec2 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vTexCoord = aTexCoord;
            }
        """

        private const val CAM_FRAG = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES uCameraTex;
            void main() {
                gl_FragColor = texture2D(uCameraTex, vTexCoord);
            }
        """

        private const val DRONE_VERT = """
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            uniform mat4 uMvp;
            uniform mat4 uMv;
            varying vec3 vNormalView;
            varying float vViewDepth;
            void main() {
                vec4 mvPos = uMv * vec4(aPosition, 1.0);
                vViewDepth = -mvPos.z;
                vNormalView = normalize(mat3(uMv[0].xyz, uMv[1].xyz, uMv[2].xyz) * aNormal);
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """

        private const val DRONE_FRAG = """
            precision mediump float;
            varying vec3 vNormalView;
            varying float vViewDepth;
            uniform vec3 uColor;
            uniform float uEmissive;
            uniform vec2 uViewportSize;
            uniform sampler2D uDepthTex;
            uniform int uUseDepth;
            uniform vec2 uDepthOrigin;
            uniform vec2 uDepthAxisU;
            uniform vec2 uDepthAxisV;
            void main() {
                if (uUseDepth == 1) {
                    vec2 viewUv = vec2(gl_FragCoord.x / uViewportSize.x, 1.0 - (gl_FragCoord.y / uViewportSize.y));
                    vec2 depthUv = clamp(uDepthOrigin + viewUv.x * uDepthAxisU + viewUv.y * uDepthAxisV, 0.0, 1.0);
                    vec4 dSample = texture2D(uDepthTex, depthUv);
                    float realDepthMm = (dSample.r * 255.0) + (dSample.a * 255.0 * 256.0);
                    if (realDepthMm > 50.0 && realDepthMm < 20000.0) {
                        float realDepthM = realDepthMm * 0.001;
                        if (vViewDepth > realDepthM + 0.035) {
                            discard;
                        }
                    }
                }
                vec3 n = normalize(vNormalView);
                vec3 lightDir = normalize(vec3(0.4, 0.7, 0.6));
                float diff = max(dot(n, lightDir), 0.18);
                float rim = pow(1.0 - max(n.z, 0.0), 2.2);
                vec3 lit = uColor * (diff * 0.9 + uEmissive + rim * 0.45);
                gl_FragColor = vec4(clamp(lit, 0.0, 1.0), 1.0);
            }
        """
    }
}
