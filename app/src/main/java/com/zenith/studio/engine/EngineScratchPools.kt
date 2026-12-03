package com.zenith.studio.engine

/**
 * Thread-local preallocated primitive scratch pools for Zenith Studio hot paths.
 *
 * Eliminates per-frame heap allocations (`FloatArray`, `ArrayList`, `Pair`, `Triple`,
 * temporary `Offset` lists, candidate structs, and 3D matrix/vertex buffers) across:
 * - Pointer-move smart snapping (`RulerGuidelineManager`)
 * - Artboard/selection handle hit-testing (`HitTestUtils`)
 * - Analytical cubic Bezier root solving & bounds (`BezierUtils`)
 * - 3D matrix & vertex projection loops (`MatrixMath`, `Layer3DGeometryEngine`)
 *
 * All buffers grow monotonically if an unusually large document/mesh exceeds initial
 * capacity and are reused in-place on every subsequent frame with zero GC pressure.
 */
object EngineScratchPools {

    private const val INITIAL_SNAP_CANDIDATES = 256
    private const val INITIAL_VERTEX_CAPACITY = 2048

    /**
     * Reusable mutable snapping result struct (zero allocations per pointer move).
     */
    class MutableSnapResult {
        var snappedX: Float = 0f
        var snappedY: Float = 0f
        var didSnapX: Boolean = false
        var didSnapY: Boolean = false

        var hasVerticalGuide: Boolean = false
        var verticalPos: Float = 0f
        var verticalStart: Float = 0f
        var verticalEnd: Float = 0f

        var hasHorizontalGuide: Boolean = false
        var horizontalPos: Float = 0f
        var horizontalStart: Float = 0f
        var horizontalEnd: Float = 0f

        fun reset(x: Float, y: Float) {
            snappedX = x
            snappedY = y
            didSnapX = false
            didSnapY = false
            hasVerticalGuide = false
            hasHorizontalGuide = false
            verticalPos = 0f
            verticalStart = 0f
            verticalEnd = 0f
            horizontalPos = 0f
            horizontalStart = 0f
            horizontalEnd = 0f
        }
    }

    /**
     * Per-thread scratch storage. Using ThreadLocal ensures zero lock contention between
     * the UI/Choreographer thread and background Dispatchers.Default worker threads.
     */
    class ThreadScratch {
        // 1. Snapping SoA (Structure-of-Arrays) candidate pools
        var candX = FloatArray(INITIAL_SNAP_CANDIDATES)
        var candXMinY = FloatArray(INITIAL_SNAP_CANDIDATES)
        var candXMaxY = FloatArray(INITIAL_SNAP_CANDIDATES)
        var candXIsBound = BooleanArray(INITIAL_SNAP_CANDIDATES)

        var candY = FloatArray(INITIAL_SNAP_CANDIDATES)
        var candYMinX = FloatArray(INITIAL_SNAP_CANDIDATES)
        var candYMaxX = FloatArray(INITIAL_SNAP_CANDIDATES)
        var candYIsBound = BooleanArray(INITIAL_SNAP_CANDIDATES)

        val anchorsX = FloatArray(3)
        val anchorsY = FloatArray(3)
        val snapResult = MutableSnapResult()

        // 2. Selection handle & hit-test scratch (8 handles * 2 floats = 16)
        val handlePointsXY = FloatArray(16)
        val hitVec2 = FloatArray(2)

        // 3. Analytical cubic Bezier root solver & bounds scratch
        val bezierRoots = FloatArray(2)
        val bezierBounds = FloatArray(4) // [minX, minY, maxX, maxY]

        // 4. 3D Matrix & Vector scratch structs
        val mat3 = FloatArray(9)
        val mat4A = FloatArray(16)
        val mat4B = FloatArray(16)
        val vec3A = FloatArray(3)
        val vec3B = FloatArray(3)
        val vec3C = FloatArray(3)

        // 5. 3D Mesh vertex projection scratch arrays
        var worldX = FloatArray(INITIAL_VERTEX_CAPACITY)
        var worldY = FloatArray(INITIAL_VERTEX_CAPACITY)
        var worldZ = FloatArray(INITIAL_VERTEX_CAPACITY)
        var normX = FloatArray(INITIAL_VERTEX_CAPACITY)
        var normY = FloatArray(INITIAL_VERTEX_CAPACITY)
        var normZ = FloatArray(INITIAL_VERTEX_CAPACITY)
        var localProjX = FloatArray(INITIAL_VERTEX_CAPACITY)
        var localProjY = FloatArray(INITIAL_VERTEX_CAPACITY)
        var projZ = FloatArray(INITIAL_VERTEX_CAPACITY)

        fun ensureSnapCandidateCapacity(required: Int) {
            if (required <= candX.size) return
            var nextCap = candX.size
            while (nextCap < required) nextCap = nextCap shl 1
            candX = candX.copyOf(nextCap)
            candXMinY = candXMinY.copyOf(nextCap)
            candXMaxY = candXMaxY.copyOf(nextCap)
            candXIsBound = candXIsBound.copyOf(nextCap)
            candY = candY.copyOf(nextCap)
            candYMinX = candYMinX.copyOf(nextCap)
            candYMaxX = candYMaxX.copyOf(nextCap)
            candYIsBound = candYIsBound.copyOf(nextCap)
        }

        fun ensureVertexCapacity(required: Int) {
            if (required <= worldX.size) return
            var nextCap = worldX.size
            while (nextCap < required) nextCap = nextCap shl 1
            worldX = FloatArray(nextCap)
            worldY = FloatArray(nextCap)
            worldZ = FloatArray(nextCap)
            normX = FloatArray(nextCap)
            normY = FloatArray(nextCap)
            normZ = FloatArray(nextCap)
            localProjX = FloatArray(nextCap)
            localProjY = FloatArray(nextCap)
            projZ = FloatArray(nextCap)
        }
    }

    private val threadScratch = object : ThreadLocal<ThreadScratch>() {
        override fun initialValue(): ThreadScratch = ThreadScratch()
    }

    /** Returns the calling thread's preallocated scratch pool without heap allocation. */
    fun current(): ThreadScratch = threadScratch.get()!!
}
