package fr.hadrienrose.filtre

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/**
 * L'écran de Filtre : l'interrupteur, les presets (dans l'ordre où ils s'appliquent), « Filtrer la dernière photo »
 * pour essayer, le journal des dernières copies, la mise à jour. Le travail lui-même se fait en arrière-plan (PhotoJob).
 */
class MainActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var toggle: Switch
    private lateinit var presetBox: LinearLayout
    private lateinit var logView: TextView
    private lateinit var rawToggle: Switch

    companion object {
        private const val PICK = 1
        private const val PERM = 2
        const val ACTION_CHECK = "fr.hadrienrose.filtre.CHECK_UPDATE"
        private const val INK = 0xFF101010.toInt()
        private const val PAPER = 0xFFFDFBF0.toInt()
        private const val MUTED = 0xFF6B675F.toInt()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String, size: Float = 16f, color: Int = INK, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun button(s: String, onClick: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; setOnClickListener { onClick() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(28), dp(22), dp(28)) }
        root.addView(text(getString(R.string.app_name), 28f, bold = true))
        root.addView(text(getString(R.string.intro), 15f, MUTED))

        toggle = Switch(this).apply {
            text = getString(R.string.toggle); textSize = 18f; setTextColor(INK); setPadding(0, dp(14), 0, dp(14))
            setOnCheckedChangeListener { _, on -> if (on != Filtre.isOn(this@MainActivity)) setOn(on) }
        }
        root.addView(toggle)
        status = text("", 14f, MUTED)
        root.addView(status)

        root.addView(text(getString(R.string.presets_title), 18f, bold = true).apply { setPadding(0, dp(18), 0, dp(4)) })
        root.addView(text(getString(R.string.presets_hint), 13f, MUTED))
        presetBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(presetBox)
        root.addView(button(getString(R.string.add_preset)) { pick() })

        root.addView(text(getString(R.string.try_title), 18f, bold = true).apply { setPadding(0, dp(18), 0, dp(4)) })
        root.addView(button(getString(R.string.try_latest)) { tryLatest() })
        root.addView(button(getString(R.string.retouche_button)) { startActivity(Intent(this, RetoucheActivity::class.java)) })
        root.addView(text(getString(R.string.retouche_hint), 13f, MUTED))

        root.addView(text(getString(R.string.raw_title), 18f, bold = true).apply { setPadding(0, dp(18), 0, dp(4)) })
        rawToggle = Switch(this).apply {
            text = getString(R.string.raw_toggle); textSize = 16f; setTextColor(INK); setPadding(0, dp(10), 0, dp(10))
            setOnCheckedChangeListener { _, on -> if (on != Filtre.rawCleanupOn(this@MainActivity)) setRaw(on) }
        }
        root.addView(rawToggle)
        root.addView(text(getString(R.string.raw_hint), 13f, MUTED))
        root.addView(button(getString(R.string.raw_now)) { rawNow() })

        root.addView(text(getString(R.string.log_title), 18f, bold = true).apply { setPadding(0, dp(18), 0, dp(4)) })
        logView = text("", 13f, MUTED).apply { typeface = Typeface.MONOSPACE }
        root.addView(logView)

        root.addView(button(getString(R.string.check_updates)) { checkNow() }.apply { (layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(24) })
        root.addView(text(getString(R.string.version, BuildConfig.VERSION_NAME), 12f, MUTED).apply { gravity = Gravity.CENTER })

        setContentView(ScrollView(this).apply { setBackgroundColor(PAPER); fitsSystemWindows = true; addView(root) })
        if (intent?.action == ACTION_CHECK) checkNow() else Updater.checkLater(this) { info -> main.post { if (Updater.shouldPrompt(this, info)) offer(info) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_CHECK) checkNow()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        PhotoJob.schedule(this)
        PhotoJob.scheduleRaw(this)
    }

    private fun hasPhotos() = checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED

    private fun refresh() {
        val on = Filtre.isOn(this)
        toggle.isChecked = on
        val presets = Filtre.presets(this)
        status.text = when {
            !hasPhotos() -> getString(R.string.need_perm)
            presets.isEmpty() -> getString(R.string.need_preset)
            on -> getString(R.string.status_on)
            else -> getString(R.string.status_off)
        }
        presetBox.removeAllViews()
        presets.forEachIndexed { i, (_, name) ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(text("${i + 1}. $name", 16f).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            if (i > 0) row.addView(button("↑") { Filtre.movePresetUp(this, i); refresh() })
            row.addView(button("✕") {
                AlertDialog.Builder(this).setMessage(getString(R.string.remove_q, name))
                    .setPositiveButton(R.string.remove) { _, _ -> Filtre.removePreset(this, i); refresh() }
                    .setNegativeButton(R.string.cancel, null).show()
            })
            presetBox.addView(row)
        }
        rawToggle.isChecked = Filtre.rawCleanupOn(this) && Filtre.canManageFiles()
        val log = Filtre.log(this)
        logView.text = if (log.isEmpty()) getString(R.string.log_empty) else log.joinToString("\n")
    }

    private fun setOn(on: Boolean) {
        if (on && !hasPhotos()) { toggle.isChecked = false; askPhotos(); return }
        if (on && Filtre.presets(this).isEmpty()) { toggle.isChecked = false; Toast.makeText(this, R.string.need_preset, Toast.LENGTH_LONG).show(); return }
        Filtre.setOn(this, on)
        PhotoJob.schedule(this)
        refresh()
    }

    private fun setRaw(on: Boolean) {
        if (on && !Filtre.canManageFiles()) {
            rawToggle.isChecked = false
            Filtre.setRawCleanup(this, true) // repris au retour du réglage
            AlertDialog.Builder(this).setMessage(R.string.raw_need_perm)
                .setPositiveButton(R.string.open_settings) { _, _ ->
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                }
                .setNegativeButton(R.string.cancel) { _, _ -> Filtre.setRawCleanup(this, false) }.show()
            return
        }
        Filtre.setRawCleanup(this, on)
        PhotoJob.scheduleRaw(this)
        if (on) rawNow() else refresh()
    }

    private fun rawNow() {
        if (!Filtre.rawCleanupOn(this) || !Filtre.canManageFiles()) { setRaw(true); return }
        Thread {
            val n = try { Filtre.cleanupRaws(this) } catch (_: Exception) { 0 }
            main.post { refresh(); Toast.makeText(this, getString(R.string.raw_done, n), Toast.LENGTH_LONG).show() }
        }.start()
    }

    private fun askPhotos() {
        if (shouldShowRequestPermissionRationale(Manifest.permission.READ_MEDIA_IMAGES) || !getPreferences(MODE_PRIVATE).getBoolean("asked", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            requestPermissions(arrayOf(Manifest.permission.READ_MEDIA_IMAGES), PERM)
        } else {
            // refusée « pour de bon » : seul le réglage de l'app peut la rendre
            AlertDialog.Builder(this).setMessage(R.string.perm_settings)
                .setPositiveButton(R.string.open_settings) { _, _ -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
                .setNegativeButton(R.string.cancel, null).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERM && hasPhotos() && Filtre.presets(this).isNotEmpty()) setOn(true) else refresh()
    }

    private fun pick() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }, PICK)
    }

    @Deprecated("Activity sans AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != PICK || resultCode != RESULT_OK || uri == null) return
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "preset"
        try { Filtre.addPreset(this, uri, name) } catch (e: Exception) { Toast.makeText(this, e.message ?: "?", Toast.LENGTH_LONG).show() }
        refresh()
    }

    private fun tryLatest() {
        if (!hasPhotos()) { askPhotos(); return }
        if (Filtre.presets(this).isEmpty()) { Toast.makeText(this, R.string.need_preset, Toast.LENGTH_LONG).show(); return }
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        Thread {
            val ok = try { Filtre.processLatest(this) } catch (_: Exception) { false }
            main.post { refresh(); Toast.makeText(this, if (ok) R.string.try_ok else R.string.try_failed, Toast.LENGTH_LONG).show() }
        }.start()
    }

    // ---------- la mise à jour ----------

    private fun checkNow() {
        Toast.makeText(this, R.string.checking, Toast.LENGTH_SHORT).show()
        Thread {
            val r = try { Updater.check(this) } catch (e: Exception) { JSONObject().put("error", e.message) }
            main.post {
                when {
                    r.optBoolean("available") -> offer(r)
                    r.has("error") -> Toast.makeText(this, getString(R.string.check_failed, r.optString("error")), Toast.LENGTH_LONG).show()
                    else -> Toast.makeText(this, getString(R.string.up_to_date, BuildConfig.VERSION_NAME), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun offer(info: JSONObject) {
        Updater.markPrompted(this, info)
        val latest = info.optJSONObject("latest") ?: return
        val msg = StringBuilder()
        latest.optString("notes").takeIf { it.isNotBlank() }?.let { msg.append(it).append("\n\n") }
        msg.append(getString(R.string.upd_installed, BuildConfig.VERSION_NAME))
        AlertDialog.Builder(this).setTitle(getString(R.string.upd_title, latest.optString("name"))).setMessage(msg)
            .setPositiveButton(R.string.upd_go) { _, _ -> install() }.setNegativeButton(R.string.later, null).show()
    }

    private fun install() {
        val r = Updater.install(this) { ev, d ->
            main.post {
                when (ev) {
                    "update-ready" -> Toast.makeText(this, R.string.upd_confirm, Toast.LENGTH_LONG).show()
                    "update-error" -> Toast.makeText(this, getString(R.string.upd_refused, d.optString("error")), Toast.LENGTH_LONG).show()
                }
            }
        }
        when (r.optString("error")) {
            "unknown-sources" -> AlertDialog.Builder(this).setTitle(R.string.unknown_title).setMessage(R.string.unknown_body)
                .setPositiveButton(R.string.unknown_open) { _, _ -> startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) }
                .setNegativeButton(R.string.later, null).show()
            "", "busy" -> if (r.optBoolean("started")) Toast.makeText(this, R.string.upd_running, Toast.LENGTH_SHORT).show()
            else -> Toast.makeText(this, getString(R.string.upd_refused, r.optString("error")), Toast.LENGTH_LONG).show()
        }
    }
}
