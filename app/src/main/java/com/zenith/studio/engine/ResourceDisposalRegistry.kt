package com.zenith.studio.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * Canonical GPU, bitmap, and canvas resource categories managed by [ResourceDisposalRegistry].
 */
enum class ResourceKind {
    TEXTURE,
    BUFFER_GEOMETRY,
    MATERIAL,
    RENDER_TARGET,
    IMAGE_BITMAP,
    OFFSCREEN_CANVAS,
    LAYER_BITMAP,
    ALPHA_MASK
}

/**
 * Immutable descriptor for a single registered GPU/RAM resource handle.
 */
data class ManagedResourceDescriptor(
    val id: String,
    val ownerId: String,
    val projectId: String,
    val kind: ResourceKind,
    val byteEstimate: Long,
    val label: String,
    val registeredAtMs: Long = System.currentTimeMillis()
)

/**
 * Aggregated live telemetry snapshot emitted by [ResourceDisposalRegistry].
 */
data class ResourceRegistrySnapshot(
    val activeProjectId: String,
    val totalActiveCount: Int,
    val totalTrackedBytes: Long,
    val countByKind: Map<ResourceKind, Int>,
    val totalRegisteredEver: Long,
    val totalDisposedEver: Long
)

/**
 * Centralized deterministic disposal registry for all native and WebGL GPU/RAM handles.
 *
 * - Pure engine module (zero Compose / presentation UI imports).
 * - Tracks every allocated Texture, BufferGeometry, Material, RenderTarget, ImageBitmap,
 *   pooled OffscreenCanvas, baked LayerBitmap, and AlphaMask by owner (`layerId`) and `projectId`.
 * - Layer deletion (`disposeByOwner`), template switches, and project closes (`disposeByProject`)
 *   deterministically invoke each resource's disposer immediately with idempotency protection.
 */
object ResourceDisposalRegistry {

    const val DEFAULT_PROJECT_ID = "project_default"

    private data class Entry(
        val descriptor: ManagedResourceDescriptor,
        val disposer: () -> Unit
    )

    private val sequence = AtomicLong(1L)
    private val entries = LinkedHashMap<String, Entry>()
    private val observers = CopyOnWriteArrayList<(ResourceRegistrySnapshot) -> Unit>()

    @Volatile
    private var activeProjectId: String = DEFAULT_PROJECT_ID

    private var totalRegisteredEver: Long = 0L
    private var totalDisposedEver: Long = 0L

    private val _snapshot = MutableStateFlow(
        ResourceRegistrySnapshot(
            activeProjectId = DEFAULT_PROJECT_ID,
            totalActiveCount = 0,
            totalTrackedBytes = 0L,
            countByKind = emptyMap(),
            totalRegisteredEver = 0L,
            totalDisposedEver = 0L
        )
    )
    val snapshot: StateFlow<ResourceRegistrySnapshot> = _snapshot.asStateFlow()

    @Synchronized
    fun setActiveProjectId(projectId: String) {
        activeProjectId = projectId.ifBlank { DEFAULT_PROJECT_ID }
        publishSnapshotLocked()
    }

    fun getActiveProjectId(): String = activeProjectId

    fun addObserver(observer: (ResourceRegistrySnapshot) -> Unit) {
        observers.addIfAbsent(observer)
    }

    fun removeObserver(observer: (ResourceRegistrySnapshot) -> Unit) {
        observers.remove(observer)
    }

    /**
     * Registers a live GPU/RAM resource handle under [ownerId] and [projectId].
     * Returns the assigned registry handle ID.
     */
    fun register(
        ownerId: String,
        kind: ResourceKind,
        byteEstimate: Long = 0L,
        label: String = "",
        projectId: String = activeProjectId,
        explicitId: String? = null,
        disposer: () -> Unit
    ): String {
        val resolvedId = explicitId?.takeIf { it.isNotBlank() }
            ?: "res_${kind.name.lowercase()}_${sequence.getAndIncrement()}"
        val resolvedProject = projectId.ifBlank { activeProjectId }
        val descriptor = ManagedResourceDescriptor(
            id = resolvedId,
            ownerId = ownerId.ifBlank { "global" },
            projectId = resolvedProject,
            kind = kind,
            byteEstimate = byteEstimate.coerceAtLeast(0L),
            label = label
        )
        var replaced: Entry? = null
        synchronized(this) {
            replaced = entries.put(resolvedId, Entry(descriptor, disposer))
            totalRegisteredEver++
            publishSnapshotLocked()
        }
        replaced?.let { prev ->
            runCatching { prev.disposer() }
            synchronized(this) {
                totalDisposedEver++
                publishSnapshotLocked()
            }
        }
        return resolvedId
    }

    /**
     * Unregisters [resourceId] without invoking its disposer (used when the owning manager
     * has already released or recycled the underlying handle directly).
     */
    fun unregister(resourceId: String): Boolean {
        if (resourceId.isBlank()) return false
        val removed = synchronized(this) {
            val ex = entries.remove(resourceId)
            if (ex != null) {
                totalDisposedEver++
                publishSnapshotLocked()
            }
            ex != null
        }
        return removed
    }

    /**
     * Deterministically disposes a single registered resource by [resourceId].
     */
    fun disposeResource(resourceId: String): Boolean {
        if (resourceId.isBlank()) return false
        val entry = synchronized(this) {
            val removed = entries.remove(resourceId)
            if (removed != null) {
                totalDisposedEver++
                publishSnapshotLocked()
            }
            removed
        } ?: return false
        runCatching { entry.disposer() }
        return true
    }

    /**
     * Deterministically disposes all resources owned by [ownerId] (e.g., on layer deletion).
     * Returns the count of disposed handles.
     */
    fun disposeByOwner(ownerId: String): Int {
        if (ownerId.isBlank()) return 0
        val toDispose = ArrayList<Entry>()
        synchronized(this) {
            val iter = entries.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next().value
                if (entry.descriptor.ownerId == ownerId) {
                    toDispose.add(entry)
                    iter.remove()
                }
            }
            if (toDispose.isNotEmpty()) {
                totalDisposedEver += toDispose.size
                publishSnapshotLocked()
            }
        }
        for (entry in toDispose) {
            runCatching { entry.disposer() }
        }
        return toDispose.size
    }

    /**
     * Deterministically disposes all resources associated with [projectId]
     * (e.g., on template switch or project close).
     */
    fun disposeByProject(projectId: String): Int {
        if (projectId.isBlank()) return 0
        val toDispose = ArrayList<Entry>()
        synchronized(this) {
            val iter = entries.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next().value
                if (entry.descriptor.projectId == projectId) {
                    toDispose.add(entry)
                    iter.remove()
                }
            }
            if (toDispose.isNotEmpty()) {
                totalDisposedEver += toDispose.size
                publishSnapshotLocked()
            }
        }
        for (entry in toDispose) {
            runCatching { entry.disposer() }
        }
        return toDispose.size
    }

    /**
     * Deterministically disposes every registered resource across all owners and projects.
     */
    fun disposeAll(): Int {
        val toDispose = ArrayList<Entry>()
        synchronized(this) {
            toDispose.addAll(entries.values)
            entries.clear()
            if (toDispose.isNotEmpty()) {
                totalDisposedEver += toDispose.size
                publishSnapshotLocked()
            }
        }
        for (entry in toDispose) {
            runCatching { entry.disposer() }
        }
        return toDispose.size
    }

    @Synchronized
    fun activeCount(): Int = entries.size

    @Synchronized
    fun activeCountForOwner(ownerId: String): Int =
        entries.values.count { it.descriptor.ownerId == ownerId }

    @Synchronized
    fun activeCountForProject(projectId: String): Int =
        entries.values.count { it.descriptor.projectId == projectId }

    @Synchronized
    fun activeCountByKind(kind: ResourceKind): Int =
        entries.values.count { it.descriptor.kind == kind }

    @Synchronized
    fun trackedBytes(): Long =
        entries.values.sumOf { it.descriptor.byteEstimate }

    @Synchronized
    fun listDescriptors(ownerId: String? = null): List<ManagedResourceDescriptor> {
        return if (ownerId == null) {
            entries.values.map { it.descriptor }
        } else {
            entries.values.filter { it.descriptor.ownerId == ownerId }.map { it.descriptor }
        }
    }

    fun getSnapshot(): ResourceRegistrySnapshot = _snapshot.value

    private fun publishSnapshotLocked() {
        val counts = LinkedHashMap<ResourceKind, Int>()
        var bytes = 0L
        for (entry in entries.values) {
            val k = entry.descriptor.kind
            counts[k] = (counts[k] ?: 0) + 1
            bytes += entry.descriptor.byteEstimate
        }
        val snap = ResourceRegistrySnapshot(
            activeProjectId = activeProjectId,
            totalActiveCount = entries.size,
            totalTrackedBytes = bytes,
            countByKind = counts,
            totalRegisteredEver = totalRegisteredEver,
            totalDisposedEver = totalDisposedEver
        )
        _snapshot.value = snap
        for (observer in observers) {
            runCatching { observer(snap) }
        }
    }

    internal fun resetForTest() {
        disposeAll()
        synchronized(this) {
            activeProjectId = DEFAULT_PROJECT_ID
            totalRegisteredEver = 0L
            totalDisposedEver = 0L
            publishSnapshotLocked()
        }
    }
}
