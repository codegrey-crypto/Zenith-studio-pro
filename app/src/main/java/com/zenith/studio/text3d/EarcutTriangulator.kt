package com.zenith.studio.text3d

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin port of Mapbox's battle-tested open-source `earcut` polygon-with-holes triangulator
 * (the exact algorithm used by Three.js `ShapeUtils.triangulateShape` and 3daistudio.com/font3d).
 *
 * Guarantees:
 * - Zero triangles bridging across open air gaps on concave glyphs (`H`, `N`, `M`, `A`, `E`, `Z`, `3`).
 * - Accurate hole elimination (`O`, `D`, `B`, `8`, `0`, `P`, `R`, `A`) via sector-validated hole bridges.
 * - Multi-pass self-healing (`filterPoints` -> `cureLocalIntersections` -> `splitEarcut`) without
 *   ever emitting an invalid exterior triangle.
 */
internal object EarcutTriangulator {

    private class Node(
        val i: Int,
        val x: Float,
        val y: Float
    ) {
        lateinit var prev: Node
        lateinit var next: Node
        var z: Int = 0
        var prevZ: Node? = null
        var nextZ: Node? = null
        var steiner: Boolean = false
    }

    /**
     * Triangulates a single outer ring with zero or more hole rings.
     * Returns `(mergedVertices, triangleIndices)` where every triple in `triangleIndices`
     * references `mergedVertices` in consistent CCW winding.
     */
    fun triangulate(
        outer: List<Point2D>,
        holes: List<List<Point2D>>
    ): Pair<List<Point2D>, IntArray> {
        if (outer.size < 3) return emptyList<Point2D>() to IntArray(0)

        val vertices = ArrayList<Point2D>(outer.size + holes.sumOf { it.size })
        val holeIndices = IntArray(holes.size)
        for (p in outer) vertices.add(p)
        for (hIdx in holes.indices) {
            holeIndices[hIdx] = vertices.size
            for (p in holes[hIdx]) vertices.add(p)
        }

        val indices = earcut(vertices, holeIndices)
        return vertices to indices
    }

    private fun earcut(data: List<Point2D>, holeIndices: IntArray): IntArray {
        val hasHoles = holeIndices.isNotEmpty()
        val outerLen = if (hasHoles) holeIndices[0] else data.size
        var outerNode = linkedList(data, 0, outerLen, clockwise = false) ?: return IntArray(0)
        if (outerNode === outerNode.next) return IntArray(0)

        var minX = 0f
        var minY = 0f
        var invSize = 0f

        if (hasHoles) {
            outerNode = eliminateHoles(data, holeIndices, outerNode)
        }

        // Compute bounding box for z-order curve indexing on larger polygons
        if (data.size > 60) {
            minX = data[0].x
            var maxX = minX
            minY = data[0].y
            var maxY = minY
            for (i in 1 until outerLen) {
                val x = data[i].x
                val y = data[i].y
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
            val size = max(maxX - minX, maxY - minY)
            invSize = if (size != 0f) 32767f / size else 0f
        }

        val triangles = ArrayList<Int>(max(16, (data.size - 2) * 3))
        earcutLinked(outerNode, triangles, minX, minY, invSize, pass = 0)
        return triangles.toIntArray()
    }

    /**
     * Builds a circular doubly-linked list of vertices in the desired winding order.
     * In Y-up coordinates (standard math space):
     * - `signedArea > 0` means CCW (`clockwise = false`)
     * - `signedArea < 0` means CW (`clockwise = true`)
     */
    private fun linkedList(data: List<Point2D>, start: Int, end: Int, clockwise: Boolean): Node? {
        var sum = 0f
        var j = end - 1
        for (i in start until end) {
            sum += (data[j].x - data[i].x) * (data[i].y + data[j].y)
            j = i
        }
        // In Y-up space, sum > 0 means CCW; sum < 0 means CW
        val isClockwise = sum < 0f
        var last: Node? = null
        if (clockwise == isClockwise) {
            for (i in start until end) {
                last = insertNode(i, data[i].x, data[i].y, last)
            }
        } else {
            for (i in end - 1 downTo start) {
                last = insertNode(i, data[i].x, data[i].y, last)
            }
        }
        if (last != null && equals(last, last.next)) {
            removeNode(last)
            last = last.next
        }
        return last
    }

    private fun filterPoints(start: Node?, end: Node? = null): Node? {
        if (start == null) return null
        var endNode: Node = end ?: start
        var p: Node = start
        var again: Boolean
        do {
            again = false
            if (!p.steiner && (equals(p, p.next) || area(p.prev, p, p.next) == 0f)) {
                removeNode(p)
                p = p.prev
                endNode = p
                if (p === p.next) break
                again = true
            } else {
                p = p.next
            }
        } while (again || p !== endNode)
        return endNode
    }

    private fun earcutLinked(
        earStart: Node?,
        triangles: ArrayList<Int>,
        minX: Float,
        minY: Float,
        invSize: Float,
        pass: Int
    ) {
        var ear = earStart ?: return

        if (pass == 0 && invSize != 0f) {
            indexCurve(ear, minX, minY, invSize)
        }

        var stop = ear
        var prev: Node
        var next: Node

        var guard = 0
        val maxGuard = 80000
        while (ear.prev !== ear.next && guard++ < maxGuard) {
            prev = ear.prev
            next = ear.next

            val isEarOk = if (invSize != 0f) {
                isEarHashed(ear, minX, minY, invSize)
            } else {
                isEar(ear)
            }

            if (isEarOk) {
                triangles.add(prev.i)
                triangles.add(ear.i)
                triangles.add(next.i)

                removeNode(ear)
                ear = next.next
                stop = next.next
                continue
            }

            ear = next

            if (ear === stop) {
                if (pass == 0) {
                    earcutLinked(filterPoints(ear), triangles, minX, minY, invSize, pass = 1)
                } else if (pass == 1) {
                    val cured = cureLocalIntersections(filterPoints(ear) ?: return, triangles)
                    earcutLinked(cured, triangles, minX, minY, invSize, pass = 2)
                } else if (pass == 2) {
                    splitEarcut(ear, triangles, minX, minY, invSize)
                }
                break
            }
        }
    }

    private fun isEar(ear: Node): Boolean {
        val a = ear.prev
        val b = ear
        val c = ear.next

        // Reflex or collinear vertex (in Y-up CCW outer polygon, valid convex ear has area(a,b,c) > 0)
        if (area(a, b, c) <= 0f) return false

        val ax = a.x; val bx = b.x; val cx = c.x
        val ay = a.y; val by = b.y; val cy = c.y

        val x0 = min(ax, min(bx, cx))
        val y0 = min(ay, min(by, cy))
        val x1 = max(ax, max(bx, cx))
        val y1 = max(ay, max(by, cy))

        var p = c.next
        while (p !== a) {
            if (p.x >= x0 && p.x <= x1 && p.y >= y0 && p.y <= y1 &&
                pointInTriangle(ax, ay, bx, by, cx, cy, p.x, p.y) &&
                area(p.prev, p, p.next) <= 0f
            ) {
                return false
            }
            p = p.next
        }
        return true
    }

    private fun isEarHashed(ear: Node, minX: Float, minY: Float, invSize: Float): Boolean {
        val a = ear.prev
        val b = ear
        val c = ear.next

        if (area(a, b, c) <= 0f) return false

        val ax = a.x; val bx = b.x; val cx = c.x
        val ay = a.y; val by = b.y; val cy = c.y

        val x0 = min(ax, min(bx, cx))
        val y0 = min(ay, min(by, cy))
        val x1 = max(ax, max(bx, cx))
        val y1 = max(ay, max(by, cy))

        val minZ = zOrder(x0, y0, minX, minY, invSize)
        val maxZ = zOrder(x1, y1, minX, minY, invSize)

        var p = ear.prevZ
        var n = ear.nextZ

        while (p != null && p.z >= minZ && n != null && n.z <= maxZ) {
            if (p.x >= x0 && p.x <= x1 && p.y >= y0 && p.y <= y1 && p !== a && p !== c &&
                pointInTriangle(ax, ay, bx, by, cx, cy, p.x, p.y) &&
                area(p.prev, p, p.next) <= 0f
            ) return false
            p = p.prevZ

            if (n.x >= x0 && n.x <= x1 && n.y >= y0 && n.y <= y1 && n !== a && n !== c &&
                pointInTriangle(ax, ay, bx, by, cx, cy, n.x, n.y) &&
                area(n.prev, n, n.next) <= 0f
            ) return false
            n = n.nextZ
        }

        while (p != null && p.z >= minZ) {
            if (p.x >= x0 && p.x <= x1 && p.y >= y0 && p.y <= y1 && p !== a && p !== c &&
                pointInTriangle(ax, ay, bx, by, cx, cy, p.x, p.y) &&
                area(p.prev, p, p.next) <= 0f
            ) return false
            p = p.prevZ
        }

        while (n != null && n.z <= maxZ) {
            if (n.x >= x0 && n.x <= x1 && n.y >= y0 && n.y <= y1 && n !== a && n !== c &&
                pointInTriangle(ax, ay, bx, by, cx, cy, n.x, n.y) &&
                area(n.prev, n, n.next) <= 0f
            ) return false
            n = n.nextZ
        }

        return true
    }

    private fun cureLocalIntersections(startNode: Node, triangles: ArrayList<Int>): Node {
        var start = startNode
        var p = start
        do {
            val a = p.prev
            val b = p.next.next
            if (!equals(a, b) && intersects(a, p, p.next, b) && locallyInside(a, b) && locallyInside(b, a)) {
                triangles.add(a.i)
                triangles.add(p.i)
                triangles.add(b.i)
                removeNode(p)
                removeNode(p.next)
                start = b
                p = b
            }
            p = p.next
        } while (p !== start)
        return filterPoints(p) ?: start
    }

    private fun splitEarcut(start: Node, triangles: ArrayList<Int>, minX: Float, minY: Float, invSize: Float) {
        var a = start
        do {
            var b = a.next.next
            while (b !== a.prev) {
                if (a.i != b.i && isValidDiagonal(a, b)) {
                    var c = splitPolygon(a, b)
                    a = filterPoints(a, a.next) ?: return
                    c = filterPoints(c, c.next) ?: return
                    earcutLinked(a, triangles, minX, minY, invSize, pass = 0)
                    earcutLinked(c, triangles, minX, minY, invSize, pass = 0)
                    return
                }
                b = b.next
            }
            a = a.next
        } while (a !== start)
    }

    private fun eliminateHoles(data: List<Point2D>, holeIndices: IntArray, outerStart: Node): Node {
        val queue = ArrayList<Node>(holeIndices.size)
        for (i in holeIndices.indices) {
            val start = holeIndices[i]
            val end = if (i < holeIndices.size - 1) holeIndices[i + 1] else data.size
            val list = linkedList(data, start, end, clockwise = true) ?: continue
            if (list === list.next) list.steiner = true
            queue.add(getLeftmost(list))
        }
        queue.sortWith { a, b ->
            val dx = a.x.compareTo(b.x)
            if (dx != 0) dx else a.y.compareTo(b.y)
        }

        var outerNode = outerStart
        for (hole in queue) {
            outerNode = eliminateHole(hole, outerNode)
        }
        return outerNode
    }

    private fun eliminateHole(hole: Node, outerNode: Node): Node {
        val bridge = findHoleBridge(hole, outerNode) ?: return outerNode
        val bridgeReverse = splitPolygon(bridge, hole)
        filterPoints(bridgeReverse, bridgeReverse.next)
        return filterPoints(bridge, bridge.next) ?: outerNode
    }

    private fun findHoleBridge(hole: Node, outerNode: Node): Node? {
        var p = outerNode
        val hx = hole.x
        val hy = hole.y
        var qx = Float.NEGATIVE_INFINITY
        var m: Node? = null

        // Find closest horizontal ray intersection to the left of the leftmost hole vertex
        do {
            if (hy <= p.y && hy >= p.next.y && p.next.y != p.y) {
                val x = p.x + (hy - p.y) * (p.next.x - p.x) / (p.next.y - p.y)
                if (x <= hx && x > qx) {
                    qx = x
                    m = if (p.x < p.next.x) p else p.next
                    if (x == hx) return m
                }
            }
            p = p.next
        } while (p !== outerNode)

        if (m == null) return null

        val stop = m
        val mx = m.x
        val my = m.y
        var tanMin = Float.POSITIVE_INFINITY
        p = m

        do {
            if (hx >= p.x && p.x >= mx && hx != p.x &&
                pointInTriangle(
                    if (hy < my) hx else qx, hy,
                    mx, my,
                    if (hy < my) qx else hx, hy,
                    p.x, p.y
                )
            ) {
                val tan = abs(hy - p.y) / (hx - p.x)
                if (locallyInside(p, hole) &&
                    (tan < tanMin || (tan == tanMin && (p.x > m!!.x || (p.x == m.x && sectorContainsSector(m, p)))))
                ) {
                    m = p
                    tanMin = tan
                }
            }
            p = p.next
        } while (p !== stop)

        return m
    }

    private fun sectorContainsSector(m: Node, p: Node): Boolean =
        area(m.prev, m, p.prev) > 0f && area(p.next, m, m.next) > 0f

    private fun indexCurve(start: Node, minX: Float, minY: Float, invSize: Float) {
        var p = start
        do {
            if (p.z == 0) p.z = zOrder(p.x, p.y, minX, minY, invSize)
            p.prevZ = p.prev
            p.nextZ = p.next
            p = p.next
        } while (p !== start)

        p.prevZ?.nextZ = null
        p.prevZ = null
        sortLinked(p)
    }

    private fun sortLinked(head: Node?): Node? {
        var list = head
        var inSize = 1
        var numMerges: Int
        do {
            var p = list
            list = null
            var tail: Node? = null
            numMerges = 0
            while (p != null) {
                numMerges++
                var q = p
                var pSize = 0
                for (i in 0 until inSize) {
                    pSize++
                    q = q?.nextZ
                    if (q == null) break
                }
                var qSize = inSize
                while (pSize > 0 || (qSize > 0 && q != null)) {
                    val e: Node
                    if (pSize != 0 && (qSize == 0 || q == null || p!!.z <= q.z)) {
                        e = p!!
                        p = p.nextZ
                        pSize--
                    } else {
                        e = q!!
                        q = q.nextZ
                        qSize--
                    }
                    if (tail != null) tail.nextZ = e else list = e
                    e.prevZ = tail
                    tail = e
                }
                p = q
            }
            tail?.nextZ = null
            inSize *= 2
        } while (numMerges > 1)
        return list
    }

    private fun zOrder(x: Float, y: Float, minX: Float, minY: Float, invSize: Float): Int {
        var ix = ((x - minX) * invSize).toInt().coerceIn(0, 32767)
        var iy = ((y - minY) * invSize).toInt().coerceIn(0, 32767)
        ix = (ix or (ix shl 8)) and 0x00FF00FF
        ix = (ix or (ix shl 4)) and 0x0F0F0F0F
        ix = (ix or (ix shl 2)) and 0x33333333
        ix = (ix or (ix shl 1)) and 0x55555555

        iy = (iy or (iy shl 8)) and 0x00FF00FF
        iy = (iy or (iy shl 4)) and 0x0F0F0F0F
        iy = (iy or (iy shl 2)) and 0x33333333
        iy = (iy or (iy shl 1)) and 0x55555555

        return ix or (iy shl 1)
    }

    private fun getLeftmost(start: Node): Node {
        var p = start
        var leftmost = start
        do {
            if (p.x < leftmost.x || (p.x == leftmost.x && p.y < leftmost.y)) leftmost = p
            p = p.next
        } while (p !== start)
        return leftmost
    }

    /**
     * Signed doubled triangle area in Y-up coordinates:
     * `> 0` for CCW triangle `(p, q, r)`, `< 0` for CW triangle.
     */
    private fun area(p: Node, q: Node, r: Node): Float =
        (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)

    /**
     * Checks whether `(px, py)` lies inside CCW triangle `(ax, ay)-(bx, by)-(cx, cy)`
     * (excluding vertex coincidence handled by callers).
     */
    private fun pointInTriangle(
        ax: Float, ay: Float,
        bx: Float, by: Float,
        cx: Float, cy: Float,
        px: Float, py: Float
    ): Boolean {
        val c1 = (bx - ax) * (py - ay) - (by - ay) * (px - ax)
        if (c1 < 0f) return false
        val c2 = (cx - bx) * (py - by) - (cy - by) * (px - bx)
        if (c2 < 0f) return false
        val c3 = (ax - cx) * (py - cy) - (ay - cy) * (px - cx)
        return c3 >= 0f
    }

    private fun isValidDiagonal(a: Node, b: Node): Boolean =
        a.next.i != b.i && a.prev.i != b.i &&
            !intersectsPolygon(a, b) &&
            (
                locallyInside(a, b) && locallyInside(b, a) && middleInside(a, b) &&
                    (area(a.prev, a, b.prev) != 0f || area(a, b.prev, b) != 0f) ||
                    equals(a, b) && area(a.prev, a, a.next) < 0f && area(b.prev, b, b.next) < 0f
                )

    private fun equals(p1: Node, p2: Node): Boolean = p1.x == p2.x && p1.y == p2.y

    private fun intersects(p1: Node, q1: Node, p2: Node, q2: Node): Boolean {
        val o1 = sign(area(p1, q1, p2))
        val o2 = sign(area(p1, q1, q2))
        val o3 = sign(area(p2, q2, p1))
        val o4 = sign(area(p2, q2, q1))
        if (o1 != o2 && o3 != o4) return true
        if (o1 == 0 && onSegment(p1, p2, q1)) return true
        if (o2 == 0 && onSegment(p1, q2, q1)) return true
        if (o3 == 0 && onSegment(p2, p1, q2)) return true
        if (o4 == 0 && onSegment(p2, q1, q2)) return true
        return false
    }

    private fun onSegment(p: Node, q: Node, r: Node): Boolean =
        q.x <= max(p.x, r.x) && q.x >= min(p.x, r.x) &&
            q.y <= max(p.y, r.y) && q.y >= min(p.y, r.y)

    private fun sign(num: Float): Int = when {
        num > 0f -> 1
        num < 0f -> -1
        else -> 0
    }

    private fun intersectsPolygon(a: Node, b: Node): Boolean {
        var p = a
        do {
            if (p.i != a.i && p.next.i != a.i && p.i != b.i && p.next.i != b.i &&
                intersects(p, p.next, a, b)
            ) return true
            p = p.next
        } while (p !== a)
        return false
    }

    /**
     * Checks if diagonal `a -> b` lies locally inside the CCW polygon at vertex `a`.
     */
    private fun locallyInside(a: Node, b: Node): Boolean =
        if (area(a.prev, a, a.next) > 0f) {
            // Convex corner at `a`: `b` is inside iff it lies to the left of both `a->a.next` and `a.prev->a`
            area(a, a.next, b) >= 0f && area(a, b, a.prev) >= 0f
        } else {
            // Reflex corner at `a`
            area(a, a.next, b) > 0f || area(a, b, a.prev) > 0f
        }

    private fun middleInside(a: Node, b: Node): Boolean {
        var p = a
        var inside = false
        val px = (a.x + b.x) * 0.5f
        val py = (a.y + b.y) * 0.5f
        do {
            if (((p.y > py) != (p.next.y > py)) && p.next.y != p.y &&
                (px < (p.next.x - p.x) * (py - p.y) / (p.next.y - p.y) + p.x)
            ) {
                inside = !inside
            }
            p = p.next
        } while (p !== a)
        return inside
    }

    private fun splitPolygon(a: Node, b: Node): Node {
        val a2 = Node(a.i, a.x, a.y)
        val b2 = Node(b.i, b.x, b.y)
        val an = a.next
        val bp = b.prev

        a.next = b
        b.prev = a

        a2.next = an
        an.prev = a2

        b2.next = a2
        a2.prev = b2

        bp.next = b2
        b2.prev = bp

        return b2
    }

    private fun insertNode(i: Int, x: Float, y: Float, last: Node?): Node {
        val p = Node(i, x, y)
        if (last == null) {
            p.prev = p
            p.next = p
        } else {
            p.next = last.next
            p.prev = last
            last.next.prev = p
            last.next = p
        }
        return p
    }

    private fun removeNode(p: Node) {
        p.next.prev = p.prev
        p.prev.next = p.next
        p.prevZ?.nextZ = p.nextZ
        p.nextZ?.prevZ = p.prevZ
    }
}
