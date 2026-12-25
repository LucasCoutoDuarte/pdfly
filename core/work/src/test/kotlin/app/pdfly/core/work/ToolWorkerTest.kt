package app.pdfly.core.work

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.*
import androidx.work.testing.*
import app.pdfly.core.data.*
import app.pdfly.core.domain.*
import app.pdfly.core.domain.usecase.*
import app.pdfly.core.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ToolWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = DocumentStore(context, Room.inMemoryDatabaseBuilder(context, PdflyDatabase::class.java).allowMainThreadQueries().build().trash())
    private val jobs = Jobs(context)
    private var body: suspend (ToolContext) -> ToolResult = { c -> c.progress.report(1, 2); ToolResult(listOf(ToolOutput(File(c.dir, "o").apply { writeText("ok") }, "r.zip"))) }

    @Before fun setUp() {
        val zip = object : ToolOperation<ToolSpec.ToZip> {
            override val spec = ToolSpec.ToZip::class
            override suspend fun run(spec: ToolSpec.ToZip, inputs: List<PdfInput>, context: ToolContext) = body(context)
        }
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                ToolWorker(appContext, workerParameters, jobs, RunWorkflowUseCase(RunToolUseCase(setOf(zip))), store)
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setWorkerFactory(factory).setExecutor(SynchronousExecutor()).build())
    }

    private fun finish(password: String? = null): JobState = runBlocking {
        val input = File(context.cacheDir, "a.pdf").apply { writeText("a") }
        val id = jobs.submit(listOf(ToolSpec.ToZip), listOf(PdfInput(input, "a.pdf", password)), store.root)
        if (password != null) assertFalse(jobs.dir(id.toString()).exists())
        jobs.state(id).first { it !is JobState.Running }
    }

    @Test fun `publishes the result and cleans up`() {
        val done = finish() as JobState.Done
        assertEquals("ok", done.files.single().readText()); assertEquals(store.root, done.files.single().parentFile)
        assertTrue(jobs.base.list().orEmpty().isEmpty())
    }

    @Test fun `passwords never reach the disk`() { assertTrue(finish("segredo") is JobState.Done) }

    @Test fun `failures keep their reason and leave nothing behind`() {
        body = { c -> File(c.dir, "lixo").writeText("x"); throw ToolException(ToolFailure.NO_TEXT) }
        assertEquals(JobState.Failed(ToolFailure.NO_TEXT), finish())
        body = { error("boom") }
        assertEquals(JobState.Failed(null), finish())
        assertTrue(jobs.base.list().orEmpty().isEmpty()); assertTrue(store.root.list().orEmpty().isEmpty())
    }
}
