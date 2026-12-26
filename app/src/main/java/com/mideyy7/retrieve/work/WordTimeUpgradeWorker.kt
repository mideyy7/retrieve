package com.mideyy7.retrieve.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mideyy7.retrieve.ingest.WordTimeUpgrade
import com.mideyy7.retrieve.retrieveApp

/** Runs [WordTimeUpgrade] once per launch; it does nothing when every recording has word times. */
class WordTimeUpgradeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        WordTimeUpgrade(applicationContext.retrieveApp.database) { IndexDocumentWorker.readText(applicationContext, it) }.run()
        return Result.success()
    }

    companion object {
        fun enqueue(context: Context) {
            WorkManager.getInstance(context)
                .enqueueUniqueWork("word-time-upgrade", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<WordTimeUpgradeWorker>().build())
        }
    }
}
