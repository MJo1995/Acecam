package com.acecam.app.battery

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import com.acecam.app.AceCamApp
import com.acecam.app.util.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight built-in Android JobService handling both:
 * - Periodic 15-minute idle battery checks ([JOB_ID])
 * - Immediate ANR-safe battery/power checks delegated from [BatteryAlertReceiver] ([JOB_ID_IMMEDIATE])
 *
 * Tracks active coroutines in a [ConcurrentHashMap] keyed by `params.jobId` so periodic and
 * immediate jobs never overwrite or cancel each other.
 */
class BatteryMonitorJobService : JobService() {

    private val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<Int, Job>()

    override fun onStartJob(params: JobParameters?): Boolean {
        val jobParams = params ?: return false
        val jobId = jobParams.jobId
        val isPowerConnected = jobParams.extras.getInt(EXTRA_IS_POWER_CONNECTED, 0) == 1

        activeJobs.remove(jobId)?.cancel()
        val launchedJob = jobScope.launch {
            try {
                val appCtx = applicationContext
                val settings = AceCamApp.settingsRepository(appCtx)
                val cfg = runCatchingCancellable { settings.sosConfigFlow.first() }.getOrNull()
                if (cfg != null) {
                    settings.syncBatteryAlertMirror(
                        enabled = cfg.batteryAlertEnabled,
                        thresholdPercent = cfg.batteryAlertThresholdPercent
                    )
                    if (!cfg.batteryAlertEnabled) {
                        BatteryAlertMonitor.stopMonitoring(appCtx)
                        return@launch
                    }
                }
                BatteryAlertMonitor.ensureLiveReceiverRegistered(appCtx)
                schedule(appCtx)
                if (isPowerConnected) {
                    runCatchingCancellable { BatteryAlertMonitor.checkAfterChargerConnected(appCtx) }
                } else {
                    runCatchingCancellable { BatteryAlertMonitor.checkAndAlert(appCtx) }
                }
            } finally {
                val currentJob = coroutineContext[Job]
                if (currentJob != null) {
                    activeJobs.remove(jobId, currentJob)
                } else {
                    activeJobs.remove(jobId)
                }
                jobFinished(jobParams, false)
            }
        }
        activeJobs[jobId] = launchedJob
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        val jobId = params?.jobId ?: return false
        activeJobs.remove(jobId)?.cancel()
        return false
    }

    override fun onDestroy() {
        activeJobs.clear()
        jobScope.cancel()
        super.onDestroy()
    }

    companion object {
        internal const val JOB_ID = 4401
        internal const val JOB_ID_IMMEDIATE = 4403
        private const val PERIOD_MS = 15L * 60L * 1000L
        private const val EXTRA_IS_POWER_CONNECTED = "is_power_connected"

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

        fun scheduleImmediate(context: Context, isPowerConnected: Boolean = false) {
            val appCtx = context.applicationContext
            runCatching {
                val scheduler = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
                val component = ComponentName(appCtx, BatteryMonitorJobService::class.java)
                val extras = PersistableBundle().apply {
                    putInt(EXTRA_IS_POWER_CONNECTED, if (isPowerConnected) 1 else 0)
                }
                val info = JobInfo.Builder(JOB_ID_IMMEDIATE, component)
                    .setMinimumLatency(0L)
                    .setOverrideDeadline(0L)
                    .setExtras(extras)
                    .build()
                scheduler.schedule(info)
            }
        }

        fun cancel(context: Context) {
            runCatching {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
                scheduler.cancel(JOB_ID)
                scheduler.cancel(JOB_ID_IMMEDIATE)
            }
        }
    }
}
