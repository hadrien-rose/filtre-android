package fr.hadrienrose.filtre

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.MediaStore

/**
 * Le déclencheur : Android réveille l'app quand une image est ajoutée (JobScheduler, « content trigger »), sans service
 * permanent ni notification. Le déclencheur ne sert qu'une fois : il est reposé à chaque passage, au démarrage du
 * téléphone et après une mise à jour de l'app.
 */
class PhotoJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            try { Filtre.processNew(applicationContext) } catch (_: Exception) { }
            schedule(applicationContext)
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val ID = 4242
        private const val RAW_ID = 4243

        /** Le ménage des RAW : une fois par jour, quand le téléphone est inactif. */
        fun scheduleRaw(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java)
            if (!Filtre.rawCleanupOn(ctx)) { js.cancel(RAW_ID); return }
            if (js.getPendingJob(RAW_ID) != null) return
            js.schedule(
                JobInfo.Builder(RAW_ID, ComponentName(ctx, RawJob::class.java))
                    .setPeriodic(24 * 3600 * 1000L).setRequiresDeviceIdle(true).setPersisted(true).build()
            )
        }

        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java)
            if (!Filtre.isOn(ctx)) { js.cancel(ID); return }
            val info = JobInfo.Builder(ID, ComponentName(ctx, PhotoJob::class.java))
                .addTriggerContentUri(JobInfo.TriggerContentUri(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                .setTriggerContentUpdateDelay(2_000)
                .setTriggerContentMaxDelay(15_000)
                .build()
            js.schedule(info)
        }
    }
}

/** Le ménage quotidien des RAW. */
class RawJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            try { Filtre.cleanupRaws(applicationContext) } catch (_: Exception) { }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}

/** Reposer le déclencheur au démarrage du téléphone et après une mise à jour de l'app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) { PhotoJob.schedule(ctx); PhotoJob.scheduleRaw(ctx) }
    }
}
