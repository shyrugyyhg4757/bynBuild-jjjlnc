package com.sham.store

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import com.sham.updates.GAME_PACKAGE
import java.io.File

object Installer {
    /** بتنادى لما يخلص التثبيت: null يعني نجح */
    var done: ((String?) -> Unit)? = null

    @Suppress("DEPRECATION")
    fun installed(context: Context): PackageInfo? = try {
        context.packageManager.getPackageInfo(GAME_PACKAGE, PackageManager.GET_SIGNATURES)
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    @Suppress("DEPRECATION")
    fun version(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    /** نسخة قديمة بتوقيع تاني ما بتقبل التحديث، لازم تنحذف */
    @Suppress("DEPRECATION")
    fun foreign(context: Context): Boolean {
        val theirs = installed(context)?.signatures ?: return false
        val mine = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
        return mine != null && !theirs.contentEquals(mine)
    }

    fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(GAME_PACKAGE)
        params.setSize(apk.length())
        // أندرويد 12 وطالع: التحديثات اللي بعد أول تثبيت بتنزل بلا سؤال إذا النظام سمح
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("game.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val intent = Intent(context, InstallReceiver::class.java)
            session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Installer.done?.invoke(null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> Installer.done?.invoke("ألغيت التثبيت")
            PackageInstaller.STATUS_FAILURE_STORAGE -> Installer.done?.invoke("ما في مساحة كافية بالموبايل")
            PackageInstaller.STATUS_FAILURE_CONFLICT -> Installer.done?.invoke("في نسخة قديمة متعارضة، احذفها وجرّب مرة تانية")
            else -> Installer.done?.invoke("ما زبط التثبيت: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        }
    }
}
