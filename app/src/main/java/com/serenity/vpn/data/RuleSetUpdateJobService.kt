package com.serenity.vpn.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Lightweight periodic `.srs` rule updater using platform [JobScheduler] (API 26+)
 * with zero extra APK dependencies: runs every 12h on any network when battery is not low.
 */
class RuleSetUpdateJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        activeJob = serviceScope.launch {
            val updated = runCatching {
                RuleSetUpdater.ensureUpdated(applicationContext.filesDir)
            }.onFailure {
                Log.w(LOG_TAG, "periodic rule update failed: ${it.message}")
            }.getOrDefault(0)
            Log.i(LOG_TAG, "periodic rule update finished: updated=$updated")
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        activeJob?.cancel()
        activeJob = null
        return true
    }

    companion object {
        private const val LOG_TAG = "RuleSetJob"
        private const val JOB_ID = 4109
        private const val PERIOD_MS = 12L * 60L * 60L * 1000L

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val info = JobInfo.Builder(JOB_ID, ComponentName(context, RuleSetUpdateJobService::class.java))
                .setPeriodic(PERIOD_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setRequiresBatteryNotLow(true)
                .setPersisted(false)
                .build()
            runCatching { scheduler.schedule(info) }
                .onFailure { Log.w(LOG_TAG, "schedule failed: ${it.message}") }
        }
    }
}
