package com.zenith.studio.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Native Kotlin Coroutine Worker Coordinator for Zenith Studio.
 *
 * Uses pure native `Dispatchers.Default` (CPU-bound geometry, font parsing, pixel filters,
 * JSON serialization) and `Dispatchers.IO` (archive `.dproj`/ZIP packaging, MediaStore writes,
 * thumbnail disk I/O) with zero third-party worker wrapper libraries.
 *
 * Guarantees deterministic cancellation safety:
 * - Rapidly triggered jobs on the same keyed channel (e.g., 3D text bevel/extrusion updates,
 *   font contour extraction, thumbnail refreshes) immediately cancel and supersede any prior
 *   in-flight job via monotonic generation tokens so slow devices never build a backlog.
 * - Long-running export jobs expose an explicit cooperative cancellation token + `cancelActiveExport()`
 *   that responds immediately (<100ms) while keeping the main UI thread fully interactive.
 */
object StudioWorkerCoordinator {

    // Well-known keyed superseding channels
    const val CHANNEL_TEXT_3D_EXTRUSION = "worker_text3d_extrusion"
    const val CHANNEL_FONT_PARSE = "worker_font_parse"
    const val CHANNEL_PIXEL_FILTER = "worker_pixel_filter"
    const val CHANNEL_ARCHIVE_SERIALIZE = "worker_archive_serialize"
    const val CHANNEL_THUMBNAIL_PREFIX = "worker_thumbnail_"
    const val CHANNEL_EXPORT = "worker_export_pipeline"

    data class WorkerBoundaryDescriptor(
        val id: String,
        val runtime: String,
        val entryPoint: String,
        val dispatcherOrWorker: String,
        val supportsSuperseding: Boolean,
        val supportsCancellation: Boolean
    )

    /**
     * Explicit inventory of off-thread worker entry files and dynamic boundaries
     * ready for lazy module splitting in Session 5.
     */
    val WORKER_ENTRY_BOUNDARIES: List<WorkerBoundaryDescriptor> = listOf(
        WorkerBoundaryDescriptor(
            id = "font_parsing_and_glyph_contours",
            runtime = "Kotlin Native",
            entryPoint = "com.zenith.studio.text3d.Font3DExtruder / com.zenith.studio.data.repository.OpenTypeHeaderParser",
            dispatcherOrWorker = "Dispatchers.Default + Dispatchers.IO",
            supportsSuperseding = true,
            supportsCancellation = true
        ),
        WorkerBoundaryDescriptor(
            id = "text_3d_extrusion_geometry",
            runtime = "Kotlin Native",
            entryPoint = "com.zenith.studio.text3d.Font3DExtruder.buildExtrudedTextMesh",
            dispatcherOrWorker = "Dispatchers.Default (CHANNEL_TEXT_3D_EXTRUSION)",
            supportsSuperseding = true,
            supportsCancellation = true
        ),
        WorkerBoundaryDescriptor(
            id = "webgl_geometry_and_pixel_worker",
            runtime = "WebView Native Web Worker (Transferable ArrayBuffer)",
            entryPoint = "app/src/main/assets/zenith_geometry_worker.js",
            dispatcherOrWorker = "Native Web Worker + postMessage(buf, [buf])",
            supportsSuperseding = true,
            supportsCancellation = true
        ),
        WorkerBoundaryDescriptor(
            id = "export_and_pixel_encoding",
            runtime = "Kotlin Native",
            entryPoint = "com.zenith.studio.domain.rendering.ExportManager.exportDocumentWithStateMachine",
            dispatcherOrWorker = "Dispatchers.Default + Dispatchers.IO (CHANNEL_EXPORT)",
            supportsSuperseding = false,
            supportsCancellation = true
        ),
        WorkerBoundaryDescriptor(
            id = "project_archive_zip_json",
            runtime = "Kotlin Native",
            entryPoint = "com.zenith.studio.domain.serialization.ProjectArchiveManager",
            dispatcherOrWorker = "Dispatchers.IO (CHANNEL_ARCHIVE_SERIALIZE)",
            supportsSuperseding = true,
            supportsCancellation = true
        ),
        WorkerBoundaryDescriptor(
            id = "project_thumbnail_generator",
            runtime = "Kotlin Native",
            entryPoint = "com.zenith.studio.domain.rendering.ProjectThumbnailManager",
            dispatcherOrWorker = "Dispatchers.Default (CHANNEL_THUMBNAIL_*)",
            supportsSuperseding = true,
            supportsCancellation = true
        )
    )

    private class SupersedingChannel {
        val generation = AtomicLong(0L)
        val activeJob = AtomicReference<Job?>(null)
    }

    private val coordinatorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val channels = ConcurrentHashMap<String, SupersedingChannel>()

    // Telemetry counters for diagnostics & automated gate tests
    private val submittedCount = AtomicLong(0L)
    private val supersededCount = AtomicLong(0L)
    private val cancelledCount = AtomicLong(0L)
    private val completedCount = AtomicLong(0L)

    // Dedicated cancellable export slot
    private val exportJobRef = AtomicReference<Job?>(null)
    private val exportCancelFlag = AtomicBoolean(false)
    private val exportGeneration = AtomicLong(0L)

    /**
     * Submits a latest-wins superseding background job on [channelKey].
     * Any previously queued/running job on the same [channelKey] is immediately cancelled
     * and its `isCancelled()` predicate immediately flips to `true`.
     *
     * Returns the monotonic generation token assigned to this job.
     */
    fun <T> submitSuperseding(
        channelKey: String,
        dispatcher: CoroutineDispatcher = Dispatchers.Default,
        scope: CoroutineScope = coordinatorScope,
        onCancelled: () -> Unit = {},
        onError: (Throwable) -> Unit = {},
        onSuccess: (T) -> Unit = {},
        block: suspend (isCancelled: () -> Boolean) -> T
    ): Long {
        val channel = channels.computeIfAbsent(channelKey) { SupersedingChannel() }
        val myGen = channel.generation.incrementAndGet()
        submittedCount.incrementAndGet()

        val previousJob = channel.activeJob.getAndSet(null)
        if (previousJob != null && previousJob.isActive) {
            supersededCount.incrementAndGet()
            previousJob.cancel(CancellationException("Superseded by generation $myGen on $channelKey"))
        }

        val job = scope.launch(dispatcher) {
            val isStale: () -> Boolean = { channel.generation.get() != myGen }
            try {
                if (isStale()) {
                    cancelledCount.incrementAndGet()
                    onCancelled()
                    return@launch
                }
                val result = block(isStale)
                if (isStale()) {
                    cancelledCount.incrementAndGet()
                    onCancelled()
                    return@launch
                }
                completedCount.incrementAndGet()
                onSuccess(result)
            } catch (_: CancellationException) {
                cancelledCount.incrementAndGet()
                onCancelled()
            } catch (t: Throwable) {
                if (isStale()) {
                    cancelledCount.incrementAndGet()
                    onCancelled()
                } else {
                    onError(t)
                }
            }
        }
        channel.activeJob.set(job)
        return myGen
    }

    /**
     * Deterministically cancels any active job on [channelKey] and bumps its generation token.
     */
    fun cancelChannel(channelKey: String): Boolean {
        val channel = channels[channelKey] ?: return false
        channel.generation.incrementAndGet()
        val prev = channel.activeJob.getAndSet(null)
        return if (prev != null && prev.isActive) {
            cancelledCount.incrementAndGet()
            prev.cancel(CancellationException("Explicitly cancelled channel $channelKey"))
            true
        } else {
            false
        }
    }

    /**
     * Launches a cancellable export job on [dispatcher] (default `Dispatchers.Default` for rendering
     * and encoding, offloading blocking work off the main thread).
     * Returns the export generation token.
     */
    fun launchCancellableExport(
        scope: CoroutineScope = coordinatorScope,
        dispatcher: CoroutineDispatcher = Dispatchers.Default,
        block: suspend (isCancelled: () -> Boolean) -> Unit
    ): Long {
        val token = exportGeneration.incrementAndGet()
        exportCancelFlag.set(false)
        submittedCount.incrementAndGet()

        val prev = exportJobRef.getAndSet(null)
        if (prev != null && prev.isActive) {
            supersededCount.incrementAndGet()
            prev.cancel(CancellationException("Superseded export $token"))
        }

        val job = scope.launch(dispatcher) {
            val checkCancelled: () -> Boolean = {
                exportCancelFlag.get() || exportGeneration.get() != token
            }
            try {
                block(checkCancelled)
                if (!checkCancelled()) {
                    completedCount.incrementAndGet()
                }
            } catch (_: CancellationException) {
                cancelledCount.incrementAndGet()
            }
        }
        exportJobRef.set(job)
        return token
    }

    /**
     * Immediately flags and cancels the active export job.
     * Safe to invoke directly from the main UI thread (executes in <1ms).
     */
    fun cancelActiveExport(): Boolean {
        exportCancelFlag.set(true)
        exportGeneration.incrementAndGet()
        val job = exportJobRef.getAndSet(null)
        val wasActive = job != null && job.isActive
        if (wasActive) {
            cancelledCount.incrementAndGet()
            job?.cancel(CancellationException("Export cancelled by user"))
        }
        return wasActive || exportCancelFlag.get()
    }

    fun isExportCancellationRequested(): Boolean = exportCancelFlag.get()

    fun isExportJobActive(): Boolean = exportJobRef.get()?.isActive == true

    data class WorkerTelemetrySnapshot(
        val submitted: Long,
        val superseded: Long,
        val cancelled: Long,
        val completed: Long,
        val activeChannelCount: Int
    )

    fun snapshotTelemetry(): WorkerTelemetrySnapshot = WorkerTelemetrySnapshot(
        submitted = submittedCount.get(),
        superseded = supersededCount.get(),
        cancelled = cancelledCount.get(),
        completed = completedCount.get(),
        activeChannelCount = channels.values.count { it.activeJob.get()?.isActive == true }
    )

    fun resetTelemetryForTest() {
        submittedCount.set(0L)
        supersededCount.set(0L)
        cancelledCount.set(0L)
        completedCount.set(0L)
    }
}
