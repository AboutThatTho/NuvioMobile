package com.nuvio.tv.updater

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class UpdateCheckIntervalTest {
    private val hour = 60 * 60_000L

    @Test
    fun `a check left by an older version moves to once a day`() {
        val app: Context = RuntimeEnvironment.getApplication()
        val jobs = app.getSystemService(JobScheduler::class.java)
        jobs.schedule(JobInfo.Builder(10_020, ComponentName(app, UpdateJobService::class.java)).setPeriodic(12 * hour).build())

        UpdateJobService.schedulePeriodicCheck(app)

        assertEquals(listOf(24 * hour), jobs.allPendingJobs.map { it.intervalMillis })
    }
}
