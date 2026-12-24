package com.example.solo

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedural 3D sci-fi drone geometry built cleanly for OpenGL ES 2.0.
 * Each vertex stores (x, y, z, nx, ny, nz) for crisp directional + rim lighting.
 */
object DroneMeshBuilder {

    const val FLOATS_PER_VERTEX = 6
    const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4

    class MeshPart(
        val vertexBuffer: FloatBuffer,
        val vertexCount: Int
    )

    private fun toBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }

    private fun MutableList<Float>.addTri(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float
    ) {
        val ux = bx - ax; val uy = by - ay; val uz = bz - az
        val vx = cx - ax; val vy = cy - ay; val vz = cz - az
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len; ny /= len; nz /= len
        add(ax); add(ay); add(az); add(nx); add(ny); add(nz)
        add(bx); add(by); add(bz); add(nx); add(ny); add(nz)
        add(cx); add(cy); add(cz); add(nx); add(ny); add(nz)
    }

    private fun MutableList<Float>.addQuad(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        dx: Float, dy: Float, dz: Float
    ) {
        addTri(ax, ay, az, bx, by, bz, cx, cy, cz)
        addTri(ax, ay, az, cx, cy, cz, dx, dy, dz)
    }

    /**
     * Sleek faceted armored drone chassis + twin angled stabilizer wings.
     */
    fun buildHull(): MeshPart {
        val v = mutableListOf<Float>()
        val r = 0.22f
        val h = 0.14f

        // Upper & lower faceted octagonal shell
        val segs = 8
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i / segs).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
            val x0 = cos(a0) * r; val z0 = sin(a0) * r * 0.85f
            val x1 = cos(a1) * r; val z1 = sin(a1) * r * 0.85f
            // Top cap
            v.addTri(0f, h, 0f, x1, 0f, z1, x0, 0f, z0)
            // Bottom cap
            v.addTri(0f, -h * 0.85f, 0f, x0, 0f, z0, x1, 0f, z1)
        }

        // Left & right swept sci-fi armor fins
        for (side in listOf(-1f, 1f)) {
            val xIn = side * 0.21f
            val xOut = side * 0.44f
            val yTop = 0.04f
            val yBot = -0.04f
            val zFront = 0.11f
            val zBack = -0.15f
            val zTip = -0.04f

            // Top wing surface
            if (side > 0) {
                v.addTri(xIn, yTop, zFront, xOut, yTop + 0.06f, zTip, xIn, yTop, zBack)
                v.addTri(xIn, yBot, zFront, xIn, yBot, zBack, xOut, yBot + 0.04f, zTip)
                v.addQuad(xIn, yTop, zFront, xIn, yBot, zFront, xOut, yBot + 0.04f, zTip, xOut, yTop + 0.06f, zTip)
                v.addQuad(xOut, yTop + 0.06f, zTip, xOut, yBot + 0.04f, zTip, xIn, yBot, zBack, xIn, yTop, zBack)
            } else {
                v.addTri(xIn, yTop, zFront, xIn, yTop, zBack, xOut, yTop + 0.06f, zTip)
                v.addTri(xIn, yBot, zFront, xOut, yBot + 0.04f, zTip, xIn, yBot, zBack)
                v.addQuad(xIn, yTop, zFront, xOut, yTop + 0.06f, zTip, xOut, yBot + 0.04f, zTip, xIn, yBot, zFront)
                v.addQuad(xOut, yTop + 0.06f, zTip, xIn, yTop, zBack, xIn, yBot, zBack, xOut, yBot + 0.04f, zTip)
            }
        }

        val arr = v.toFloatArray()
        return MeshPart(toBuffer(arr), arr.size / FLOATS_PER_VERTEX)
    }

    /**
     * Glowing plasma eye sensor mounted on the front face (+Z) of the drone.
     */
    fun buildEyeCore(): MeshPart {
        val v = mutableListOf<Float>()
        val rx = 0.085f
        val ry = 0.068f
        val zFront = 0.21f
        val zBase = 0.16f
        val segs = 12
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i / segs).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
            val x0 = cos(a0) * rx; val y0 = sin(a0) * ry
            val x1 = cos(a1) * rx; val y1 = sin(a1) * ry
            v.addTri(0f, 0f, zFront, x0, y0, zBase, x1, y1, zBase)
        }
        val arr = v.toFloatArray()
        return MeshPart(toBuffer(arr), arr.size / FLOATS_PER_VERTEX)
    }

    /**
     * Neon rotating halo thruster ring encircling the drone.
     */
    fun buildHaloRing(): MeshPart {
        val v = mutableListOf<Float>()
        val rInner = 0.27f
        val rOuter = 0.32f
        val halfH = 0.018f
        val segs = 24
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i / segs).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)

            // Outer wall
            v.addQuad(
                c0 * rOuter, halfH, s0 * rOuter,
                c0 * rOuter, -halfH, s0 * rOuter,
                c1 * rOuter, -halfH, s1 * rOuter,
                c1 * rOuter, halfH, s1 * rOuter
            )
            // Top lip
            v.addQuad(
                c0 * rInner, halfH, s0 * rInner,
                c0 * rOuter, halfH, s0 * rOuter,
                c1 * rOuter, halfH, s1 * rOuter,
                c1 * rInner, halfH, s1 * rInner
            )
            // Bottom lip
            v.addQuad(
                c0 * rOuter, -halfH, s0 * rOuter,
                c0 * rInner, -halfH, s0 * rInner,
                c1 * rInner, -halfH, s1 * rInner,
                c1 * rOuter, -halfH, s1 * rOuter
            )
        }
        val arr = v.toFloatArray()
        return MeshPart(toBuffer(arr), arr.size / FLOATS_PER_VERTEX)
    }

    /**
     * Faceted plasma bolt / octahedron projectile fired by drones.
     */
    fun buildProjectile(): MeshPart {
        val v = mutableListOf<Float>()
        val r = 0.068f
        val zLen = 0.14f
        val segs = 8
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i / segs).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
            val x0 = cos(a0) * r; val y0 = sin(a0) * r
            val x1 = cos(a1) * r; val y1 = sin(a1) * r
            v.addTri(0f, 0f, zLen, x0, y0, 0f, x1, y1, 0f)
            v.addTri(0f, 0f, -zLen, x1, y1, 0f, x0, y0, 0f)
        }
        val arr = v.toFloatArray()
        return MeshPart(toBuffer(arr), arr.size / FLOATS_PER_VERTEX)
    }

    /**
     * Armored sci-fi med-box cube (0.28m) placed around the room.
     */
    fun buildHealthBox(): MeshPart {
        val v = mutableListOf<Float>()
        val s = 0.14f
        // Front (+Z)
        v.addQuad(-s, -s, s, s, -s, s, s, s, s, -s, s, s)
        // Back (-Z)
        v.addQuad(s, -s, -s, -s, -s, -s, -s, s, -s, s, s, -s)
        // Right (+X)
        v.addQuad(s, -s, s, s, -s, -s, s, s, -s, s, s, s)
        // Left (-X)
        v.addQuad(-s, -s, -s, -s, -s, s, -s, s, s, -s, s, -s)
        // Top (+Y)
        v.addQuad(-s, s, s, s, s, s, s, s, -s, -s, s, -s)
        // Bottom (-Y)
        v.addQuad(-s, -s, -s, s, -s, -s, s, -s, s, -s, -s, s)
        val arr = v.toFloatArray()
        return MeshPart(toBuffer(arr), arr.size / FLOATS_PER_VERTEX)
    }

    /**
     * Glowing raised 3D cross emblem mounted on the front, back, left, and right faces of the health box.
     */
    fun buildHealthCross(): MeshPart {
        val v = mutableListOf<Float>()
        val d = 0.148f
        val barL = 0.085f
        val barW = 0.028f

        fun addFaceCrossZ(z: Float, flip: Boolean) {
            if (!flip) {
                v.addQuad(-barW, -barL, z, barW, -barL, z, barW, barL, z, -barW, barL, z)
                v.addQuad(-barL, -barW, z, barL, -barW, z, barL, barW, z, -barL, barW, z)
            } else {
                v.addQuad(barW, -barL, z, -barW, -barL, z, -barW, barL, z, barW, barL, z)
                v.addQuad(barL, -barW, z, -barL, -barW, z, -barL, barW, z, barL, barW, z)
            }
        }

        fun addFaceCrossX(x: Float, flip: Boolean) {
            if (!flip) {
                v.addQuad(x, -barL, barW, x, -barL, -barW, x, barL, -barW, x, barL, barW)
                v.addQuad(x, -barW, barL, x, -barW, -barL, x, barW, -barL, x, barW, barL)
            } else {
                v.addQuad(x, -barL, -barW, x, -barL, barW, x, barL, barW, x, barL, -barW)
                v.addQuad(x, -barW, -barL, x, -barW, barL, x, barW, barL, x, barW, -barL)
            }
        }

        addFaceCrossZ(d, flip = false)
        addFaceCrossZ(-d, flip = true)
        addFaceCrossX(d, flip = false)
        addFaceCrossX(-d, flip = true)

        val arr = v.toFloatArray()
        return MeshPart(toBuffer(arr), arr.size / FLOATS_PER_VERTEX)
    }
}
