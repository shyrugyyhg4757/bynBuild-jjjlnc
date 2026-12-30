package com.sham.store

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.sham.updates.*
import java.io.File

class MainActivity : Activity() {
    private lateinit var info: TextView
    private lateinit var status: TextView
    private lateinit var notes: TextView
    private lateinit var progress: ProgressBar
    private lateinit var main: Button
    private lateinit var remove: Button
    private var update: Update? = null
    private var busy = false
    private var wanted = false // كبس تثبيت وراح يفعّل الإذن

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val column = page()
        column.add(ImageView(this).apply { setImageResource(R.drawable.icon) }, 8, dp(120))
        column.add(label("مهمات سورية", 26f, bold = true))
        info = label("", 14f, SOFT)
        column.add(info, 4)
        progress = bar()
        column.add(progress, 24)
        status = label("")
        column.add(status, 12)
        main = button("") { press() }
        column.add(main, 16)
        remove = button("احذف النسخة القديمة", RED) {
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$GAME_PACKAGE")))
        }
        column.add(remove)
        notes = label("", 14f, SOFT).apply { background = shape(CARD, 14); setPadding(dp(16), dp(16), dp(16), dp(16)) }
        column.add(notes, 24)
        column.add(button("تحقّق من التحديثات", CARD) { refresh() }, 24)

        Installer.done = { error ->
            runOnUiThread {
                busy = false
                show()
                if (error != null) status.text = error
            }
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        if (BuildConfig.REPO.isNotEmpty()) CheckJob.schedule(this)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (busy) return
        if (wanted && packageManager.canRequestPackageInstalls()) {
            wanted = false
            press()
        } else if (update != null) show()
    }

    override fun onDestroy() {
        Installer.done = null
        super.onDestroy()
    }

    private fun refresh() {
        if (busy) return
        main.visibility = View.GONE
        remove.visibility = View.GONE
        notes.visibility = View.GONE
        info.text = ""
        if (BuildConfig.REPO.isEmpty()) {
            status.text = "المتجر لسا مو مربوط بمستودع التحديثات"
            return
        }
        status.text = "عم نتحقّق..."
        Thread {
            val result = runCatching { Releases(BuildConfig.REPO).latest() }
            runOnUiThread {
                update = result.getOrNull()
                val error = result.exceptionOrNull()
                if (update != null) show()
                else {
                    status.text = if (error != null) message(error) else "لسا ما انتشرت اللعبة، ارجع بعدين"
                    // بلا نت بتقدر تلعب النسخة المنزّلة
                    if (Installer.installed(this) != null) {
                        main.text = "العب"
                        main.visibility = View.VISIBLE
                    }
                }
            }
        }.start()
    }

    private fun show() {
        val latest = update ?: return
        val game = Installer.installed(this)
        val foreign = Installer.foreign(this)
        val newer = game == null || latest.code > Installer.version(game)
        info.text = "الإصدار ${latest.name}   |   الحجم ${megabytes(latest.size)}"
        notes.text = latest.notes
        notes.visibility = if (latest.notes.isBlank()) View.GONE else View.VISIBLE
        progress.visibility = View.GONE
        status.text = when {
            foreign -> "عندك نسخة قديمة منزّلة من برّا المتجر. احذفها مرة وحدة وبعدها ثبّت من هون"
            game == null -> ""
            newer -> "في تحديث جديد. المنزّل عندك ${game.versionName}"
            else -> "اللعبة محدّثة"
        }
        main.text = when {
            game == null -> "تثبيت"
            newer -> "تحديث"
            else -> "العب"
        }
        main.visibility = if (foreign) View.GONE else View.VISIBLE
        remove.visibility = if (foreign) View.VISIBLE else View.GONE
    }

    private fun press() {
        if (busy) return
        if (main.text.toString() == "العب") {
            packageManager.getLaunchIntentForPackage(GAME_PACKAGE)?.let { startActivity(it) }
            return
        }
        val latest = update ?: return
        if (!packageManager.canRequestPackageInstalls()) {
            wanted = true
            status.text = "فعّل \"السماح من هذا المصدر\" وارجع"
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        busy = true
        main.visibility = View.GONE
        progress.visibility = View.VISIBLE
        progress.progress = 0
        status.text = "عم ينزل..."
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val folder = File(cacheDir, "downloads").apply { mkdirs() }
        Thread {
            val result = runCatching {
                var last = 0L
                val apk = Releases(BuildConfig.REPO).download(latest, folder) { done ->
                    val now = System.currentTimeMillis()
                    if (now - last > 200) {
                        last = now
                        runOnUiThread {
                            progress.progress = (done * 1000 / latest.size).toInt()
                            status.text = "${megabytes(done)} من ${megabytes(latest.size)}"
                        }
                    }
                }
                runOnUiThread { progress.progress = 1000; status.text = "عم يتثبّت..." }
                Installer.install(this, apk)
            }
            runOnUiThread {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                // إذا نجح الإرسال للنظام، منستنى رده. وإذا المستخدم طنّش النافذة بيقدر يكبّس تاني
                busy = false
                result.exceptionOrNull()?.let {
                    show()
                    status.text = message(it)
                } ?: run {
                    main.visibility = View.VISIBLE
                    progress.visibility = View.GONE
                }
            }
        }.start()
    }
}
