package com.acecam.app.battery

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lightweight built-in Android JobService (every 15 minutes) that checks battery level
 * when the app is idle, with near-zero battery impact and zero persistent notification.
 */
class BatteryMonitorJobService : JobService() {

    private val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        activeJob = jobScope.launch {
            runCatching { BatteryAlertMonitor.checkAndAlert(applicationContext) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        return false
    }

    override fun onDestroy() {
        jobScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val JOB_ID = 4401
        private const val PERIOD_MS = 15L * 60L * 1000L

        fun schedule(context: Context) {
            runCatching {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
                val existing = scheduler.getPendingJob(JOB_ID)
                if (existing != null) return
                val component = ComponentName(context, BatteryMonitorJobService::class.java)
                val info = runCatching {
                    JobInfo.Builder(JOB_ID, component)
                        .setPeriodic(PERIOD_MS)
                        .setPersisted(true)
                        .build()
                }.getOrElse {
                    JobInfo.Builder(JOB_ID, component)
                        .setPeriodic(PERIOD_MS)
                        .setPersisted(false)
                        .build()
                }
                scheduler.schedule(info)
            }
        }

        fun cancel(context: Context) {
            runCatching {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
                scheduler.cancel(JOB_ID)
            }
        }
    }
}
