package app.pdfly.core.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.*
import app.pdfly.core.data.DocumentStore
import app.pdfly.core.data.SettingsStore
import app.pdfly.core.domain.*
import app.pdfly.core.domain.usecase.RunWorkflowUseCase
import app.pdfly.core.model.*
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

@HiltWorker
class ToolWorker @AssistedInject constructor(
    @Assisted context: Context, @Assisted parameters: WorkerParameters,
    private val jobs: Jobs, private val run: RunWorkflowUseCase, private val store: DocumentStore,
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val key = id.toString()
        // A job with passwords does not survive the end of the process.
        val job = jobs.load(key) ?: return Result.failure()
        // The system can refuse the foreground when the app is already in the background. The job still runs.
        runCatching { setForeground(getForegroundInfo()) }.onFailure { if (it is CancellationException) throw it }
        return try {
            val result = withContext(Dispatchers.Default) {
                val dir = File(jobs.dir(key), "out").apply { deleteRecursively(); mkdirs() }
                var shown = -1
                val progress = Progress { done, total ->
                    val percent = 100 * done / total.coerceAtLeast(1)
                    if (percent != shown) { shown = percent; publish(percent) }
                }
                run(job.steps, job.inputs.map { PdfInput(File(it.path), it.name, it.password) }, ToolContext(dir, progress))
            }
            val saved = result.outputs.map { store.publish(it, File(job.folder)).path }
            Result.success(workDataOf(Jobs.FILES to saved.toTypedArray().capped(), Jobs.WARNINGS to result.warnings.map { it.name }.toTypedArray()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ToolException) {
            Result.failure(workDataOf(Jobs.REASON to e.failure.name))
        } catch (e: Exception) {
            Log.e("PDFly", "Job failed: ${e.javaClass.simpleName}")
            Result.failure()
        } catch (e: OutOfMemoryError) {
            Result.failure()
        } finally { jobs.clear(key) }
    }

    /** WorkManager limits the result to 10 KB. A split into hundreds of files reports only the first ones. */
    private fun Array<String>.capped(): Array<String> {
        var size = 0
        return takeWhile { size += it.toByteArray().size + 4; size < 8000 }.toTypedArray()
    }

    private fun publish(percent: Int) {
        setProgressAsync(workDataOf(Jobs.PROGRESS to percent / 100f))
        if (percent % 5 == 0) applicationContext.getSystemService(NotificationManager::class.java).let { if (it.areNotificationsEnabled()) it.notify(notificationId, notification(percent)) }
    }

    private val notificationId = id.hashCode()

    override suspend fun getForegroundInfo(): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(notificationId, notification(0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(notificationId, notification(0))

    private fun notification(percent: Int) = applicationContext.run {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.work_channel), NotificationManager.IMPORTANCE_LOW))
        NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_work).setContentTitle(getString(R.string.work_running))
            .setProgress(100, percent, percent == 0).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.work_cancel), WorkManager.getInstance(this).createCancelPendingIntent(id)).build()
    }

    private companion object { const val CHANNEL = "jobs" }
}

@HiltWorker
class CleaningWorker @AssistedInject constructor(
    @Assisted context: Context, @Assisted parameters: WorkerParameters,
    private val store: DocumentStore, private val settings: SettingsStore,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        store.purge(settings.settings.first().trashDays)
        val old = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2)
        for (name in listOf("jobs", "picked")) File(applicationContext.cacheDir, name).listFiles().orEmpty().filter { it.lastModified() < old }.forEach { it.deleteRecursively() }
        Result.success()
    }
}
