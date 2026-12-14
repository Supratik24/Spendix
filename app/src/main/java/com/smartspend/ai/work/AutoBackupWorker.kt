package com.smartspend.ai.work

import com.smartspend.ai.i18n.tr

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.smartspend.ai.utils.BackupManager
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Writes a backup into a folder the user picked, once a week, and keeps the newest [KEEP] of them.
 * The folder can be anything the system folder picker offers (phone storage, SD card, or a cloud
 * app that supports folders).
 */
class AutoBackupWorker(private val appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        com.smartspend.ai.i18n.L10n.init(appContext)
        val prefs = appContext.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
        val tree = prefs.getString(PREF_FOLDER, null)?.let(Uri::parse) ?: return Result.success()
        return try {
            runBackup(appContext, tree)
            prefs.edit().putLong(PREF_LAST, System.currentTimeMillis()).remove(PREF_ERROR).apply()
            Result.success()
        } catch (e: Exception) {
            prefs.edit().putString(PREF_ERROR, e.message ?: tr("Backup failed")).apply()
            if (runAttemptCount < 3) Result.retry() else {
                Alerts.notify(
                    appContext, "auto_backup", tr("Automatic backup"), 7_100,
                    tr("Automatic backup failed"),
                    tr("Spendix couldn't write to your backup folder. Open Account → Automatic backup to pick it again.")
                )
                Result.failure()
            }
        }
    }

    companion object {
        const val PREF_FOLDER = "auto_backup_folder"
        const val PREF_LAST = "auto_backup_last"
        const val PREF_ERROR = "auto_backup_error"
        const val KEEP = 4
        private const val PREFIX = "spendix-auto-"
        private const val WORK = "AutoBackup"

        suspend fun runBackup(context: Context, tree: Uri): Int {
            val dir = DocumentFile.fromTreeUri(context, tree)
            if (dir == null || !dir.canWrite()) error(tr("The backup folder isn't available any more"))
            val name = "$PREFIX${LocalDate.now()}.json"
            dir.findFile(name)?.delete()
            val file = dir.createFile("application/json", name) ?: error(tr("Couldn't create a file in the backup folder"))
            val count = BackupManager.export(context, file.uri)
            dir.listFiles()
                .filter { it.name?.startsWith(PREFIX) == true }
                .sortedByDescending { it.name }
                .drop(KEEP)
                .forEach { it.delete() }
            return count
        }

        fun folderName(context: Context): String? {
            val uri = context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE).getString(PREF_FOLDER, null) ?: return null
            return DocumentFile.fromTreeUri(context, Uri.parse(uri))?.name ?: tr("Selected folder")
        }

        /** Saves the picked folder (keeping access after restarts) and schedules weekly backups. */
        fun enable(context: Context, tree: Uri) {
            context.contentResolver.takePersistableUriPermission(
                tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE).edit()
                .putString(PREF_FOLDER, tree.toString()).remove(PREF_ERROR).apply()
            schedule(context, replace = true)
            backUpNow(context)
        }

        fun disable(context: Context) {
            val prefs = context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
            prefs.getString(PREF_FOLDER, null)?.let { uri ->
                runCatching {
                    context.contentResolver.releasePersistableUriPermission(
                        Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }
            }
            prefs.edit().remove(PREF_FOLDER).remove(PREF_ERROR).apply()
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
        }

        fun schedule(context: Context, replace: Boolean = false) {
            val prefs = context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
            if (prefs.getString(PREF_FOLDER, null) == null) return
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK,
                if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<AutoBackupWorker>(7, TimeUnit.DAYS)
                    .setInitialDelay(7, TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build()
            )
        }

        fun backUpNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "$WORK-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<AutoBackupWorker>().build()
            )
        }
    }
}
