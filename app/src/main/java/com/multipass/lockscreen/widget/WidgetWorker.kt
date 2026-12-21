package com.multipass.lockscreen.widget

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class WidgetWorker(
    context: Context,
    params: WorkerParameters,
) : Worker(context, params) {

    override fun doWork(): Result {
        WidgetUpdater.updateAll(applicationContext)
        return Result.success()
    }
}