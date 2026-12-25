package app.pdfly.core.work

import android.content.Context
import androidx.work.*
import app.pdfly.core.domain.PdfInput
import app.pdfly.core.domain.usecase.RunWorkflowUseCase
import app.pdfly.core.model.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable internal data class JobInput(val path: String, val name: String, val password: String? = null)
@Serializable internal data class Job(val steps: List<ToolSpec>, val inputs: List<JobInput>, val folder: String)

sealed interface JobState {
    data class Running(val progress: Float) : JobState
    data class Done(val files: List<File>, val warnings: Set<ToolWarning>) : JobState
    data class Failed(val reason: ToolFailure?) : JobState
    data object Cancelled : JobState
}

/** Queues tools and workflows. They go on when the person leaves the app, with a notification that can cancel them. */
@Singleton
class Jobs @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager get() = WorkManager.getInstance(context)
    internal val base = File(context.cacheDir, "jobs")
    /** Jobs with passwords live only in memory and are never written to disk. */
    private val secret = ConcurrentHashMap<String, Job>()

    fun submit(steps: List<ToolSpec>, inputs: List<PdfInput>, folder: File): UUID {
        RunWorkflowUseCase.validate(steps)
        val request = OneTimeWorkRequestBuilder<ToolWorker>().addTag(TAG).build()
        val job = Job(steps, inputs.map { JobInput(it.file.path, it.name, it.password) }, folder.path)
        val id = request.id.toString()
        if (steps.any { it is ToolSpec.Protect } || inputs.any { it.password != null }) secret[id] = job
        else dir(id).apply { mkdirs() }.resolve(FILE).writeText(Json.encodeToString(Job.serializer(), job))
        manager.enqueue(request)
        return request.id
    }

    internal fun load(id: String): Job? = secret[id]
        ?: dir(id).resolve(FILE).takeIf { it.exists() }?.let { Json.decodeFromString(Job.serializer(), it.readText()) }
    internal fun dir(id: String) = File(base, id)
    internal fun clear(id: String) { secret.remove(id); dir(id).deleteRecursively() }

    fun cancel(id: UUID) { manager.cancelWorkById(id) }

    fun state(id: UUID): Flow<JobState> = manager.getWorkInfoByIdFlow(id).map { info ->
        when (info?.state) {
            WorkInfo.State.SUCCEEDED -> JobState.Done(
                info.outputData.getStringArray(FILES).orEmpty().map { File(it) },
                info.outputData.getStringArray(WARNINGS).orEmpty().map { ToolWarning.valueOf(it) }.toSet(),
            )
            WorkInfo.State.FAILED -> JobState.Failed(info.outputData.getString(REASON)?.let { ToolFailure.valueOf(it) })
            WorkInfo.State.CANCELLED -> JobState.Cancelled
            else -> JobState.Running(info?.progress?.getFloat(PROGRESS, 0f) ?: 0f)
        }
    }

    /** Daily cleaning of the trash, and of what crashed jobs left behind. */
    fun scheduleCleaning() {
        manager.enqueueUniquePeriodicWork("cleaning", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<CleaningWorker>(1, TimeUnit.DAYS).build())
    }

    companion object {
        internal const val TAG = "tool"; internal const val FILE = "job.json"
        internal const val FILES = "files"; internal const val WARNINGS = "warnings"
        internal const val REASON = "reason"; internal const val PROGRESS = "progress"
    }
}
