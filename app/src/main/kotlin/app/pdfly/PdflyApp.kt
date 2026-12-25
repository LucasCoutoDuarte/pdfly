package app.pdfly

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.pdfly.core.work.Jobs
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PdflyApp : Application(), Configuration.Provider {
    @Inject lateinit var workers: HiltWorkerFactory
    @Inject lateinit var jobs: Jobs
    override val workManagerConfiguration get() = Configuration.Builder().setWorkerFactory(workers).build()
    override fun onCreate() { super.onCreate(); jobs.scheduleCleaning() }
}
