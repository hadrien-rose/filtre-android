package fr.hadrienrose.filtre

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Le travail : trouver les nouvelles photos de l'appareil photo, en faire une COPIE filtrée (le moteur LightCraft,
 * `libfiltre.so`, applique les presets dans l'ordre), la ranger dans Pictures/Filtré. L'original n'est jamais écrit :
 * le moteur lit une copie dans le cache de l'app.
 */
object Filtre {
    private const val TAG = "Filtre"
    private const val PREF = "filtre"
    private const val K_ON = "on"
    private const val K_SINCE = "since"
    private const val K_DONE = "done"
    private const val K_PRESETS = "presets"
    private const val K_LOG = "log"
    private val lock = Any()

    fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun isOn(ctx: Context) = prefs(ctx).getBoolean(K_ON, false)

    /** Activer : seules les photos prises à partir de maintenant seront filtrées. */
    fun setOn(ctx: Context, on: Boolean) {
        val e = prefs(ctx).edit().putBoolean(K_ON, on)
        if (on) e.putLong(K_SINCE, System.currentTimeMillis() / 1000 - 5)
        e.apply()
    }

    // ---------- les presets (copiés dans l'espace privé de l'app, dans l'ordre d'application) ----------

    private fun presetDir(ctx: Context) = File(ctx.filesDir, "presets").apply { mkdirs() }

    /** [{file, name}] dans l'ordre d'application. */
    fun presets(ctx: Context): List<Pair<File, String>> {
        val arr = try { JSONArray(prefs(ctx).getString(K_PRESETS, "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val f = File(presetDir(ctx), o.optString("file"))
            if (f.isFile) f to o.optString("name") else null
        }
    }

    private fun savePresets(ctx: Context, list: List<Pair<File, String>>) {
        val arr = JSONArray()
        list.forEach { (f, n) -> arr.put(JSONObject().put("file", f.name).put("name", n)) }
        prefs(ctx).edit().putString(K_PRESETS, arr.toString()).apply()
    }

    fun addPreset(ctx: Context, uri: Uri, displayName: String) {
        val f = File(presetDir(ctx), "p" + System.currentTimeMillis() + ".xmp")
        ctx.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        val head = f.readText().take(4000)
        require("crs:" in head || "camera-raw-settings" in head) { f.delete(); "ce fichier n'est pas un preset XMP (Lightroom)" }
        savePresets(ctx, presets(ctx) + (f to displayName.removeSuffix(".xmp")))
    }

    fun removePreset(ctx: Context, index: Int) {
        val l = presets(ctx).toMutableList()
        if (index in l.indices) { l.removeAt(index).first.delete(); savePresets(ctx, l) }
    }

    fun movePresetUp(ctx: Context, index: Int) {
        val l = presets(ctx).toMutableList()
        if (index in 1 until l.size) { val x = l.removeAt(index); l.add(index - 1, x); savePresets(ctx, l) }
    }

    // ---------- le journal (les 20 derniers résultats, pour l'écran) ----------

    fun log(ctx: Context): List<String> {
        val arr = try { JSONArray(prefs(ctx).getString(K_LOG, "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until arr.length()).map { arr.optString(it) }
    }

    private fun addLog(ctx: Context, line: String) {
        val stamp = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE).format(java.util.Date())
        val l = (listOf("$stamp  $line") + log(ctx)).take(20)
        prefs(ctx).edit().putString(K_LOG, JSONArray(l).toString()).apply()
        Log.i(TAG, line)
    }

    // ---------- le ménage des RAW ----------

    const val RAW_DAYS = 30
    private const val K_RAW = "raw_cleanup"

    fun rawCleanupOn(ctx: Context) = prefs(ctx).getBoolean(K_RAW, false)
    fun setRawCleanup(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_RAW, on).apply()

    /** « Accès à tous les fichiers » : sans lui, Android demanderait une confirmation à chaque suppression. */
    fun canManageFiles(): Boolean = android.os.Environment.isExternalStorageManager()

    /**
     * Met à la corbeille du téléphone les RAW (DNG) de DCIM/Camera de plus de [RAW_DAYS] jours ; les JPEG ne sont jamais
     * touchés. Corbeille d'abord (récupérable), suppression seulement si Android refuse la corbeille. Rend le nombre.
     */
    fun cleanupRaws(ctx: Context): Int = synchronized(lock) {
        if (!rawCleanupOn(ctx) || !canManageFiles()) return 0
        val cr = ctx.contentResolver
        val cols = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.SIZE,
        )
        val now = System.currentTimeMillis()
        val old = mutableListOf<Pair<Long, Long>>()
        cr.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols, "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?", arrayOf("DCIM/Camera/%"), null)?.use { c ->
            while (c.moveToNext()) {
                if (!Rules.isCameraRaw(c.getString(2), c.getString(3), c.getString(1))) continue
                if (!Rules.isOlderThan(c.getLong(4), c.getLong(5), now, prefs(ctx).getInt("raw_days", RAW_DAYS))) continue
                old += c.getLong(0) to c.getLong(6)
            }
        }
        var n = 0; var bytes = 0L
        for ((id, size) in old) {
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
            val ok = try {
                cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, 1) }, null, null) > 0
            } catch (_: Exception) { false } || try { cr.delete(uri, null, null) > 0 } catch (_: Exception) { false }
            if (ok) { n++; bytes += size }
        }
        if (n > 0) addLog(ctx, "$n RAW de plus de $RAW_DAYS jours mis à la corbeille (${bytes / 1_000_000} Mo)")
        n
    }

    // ---------- le traitement ----------

    private data class Photo(val id: Long, val name: String, val dateAdded: Long, val dateTaken: Long)

    private fun recentPhotos(ctx: Context, sinceSec: Long, limit: Int): List<Photo> {
        val cols = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.DATE_TAKEN,
        )
        val out = mutableListOf<Photo>()
        ctx.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols,
            "${MediaStore.Images.Media.DATE_ADDED} >= ?", arrayOf(sinceSec.toString()),
            "${MediaStore.Images.Media.DATE_ADDED} DESC",
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                if (!Rules.isCameraPhoto(c.getString(2), c.getString(3), c.getString(1))) continue
                out += Photo(c.getLong(0), c.getString(1), c.getLong(4), c.getLong(5))
            }
        }
        return out
    }

    private fun done(ctx: Context): MutableList<Long> {
        val arr = try { JSONArray(prefs(ctx).getString(K_DONE, "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until arr.length()).map { arr.optLong(it) }.toMutableList()
    }

    /** Réserve la photo AVANT de la traiter (écrit tout de suite) : deux passages qui se chevauchent n'en font qu'une copie. */
    private fun claim(ctx: Context, id: Long): Boolean {
        val d = done(ctx)
        if (id in d) return false
        prefs(ctx).edit().putString(K_DONE, JSONArray(Rules.trimDone(d + id)).toString()).commit()
        return true
    }

    /** La copie existe-t-elle déjà dans Pictures/Filtré ? */
    private fun copyExists(ctx: Context, name: String): Boolean =
        ctx.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID),
            "${MediaStore.Images.Media.DISPLAY_NAME} = ? AND ${MediaStore.Images.Media.RELATIVE_PATH} = ?",
            arrayOf(name, Rules.OUT_DIR), null,
        )?.use { it.count > 0 } ?: false

    /** Filtre les nouvelles photos (depuis l'activation). Rend le nombre de copies faites. */
    fun processNew(ctx: Context): Int = synchronized(lock) {
        if (!isOn(ctx)) return 0
        val since = prefs(ctx).getLong(K_SINCE, System.currentTimeMillis() / 1000)
        val done = done(ctx).toSet()
        val todo = recentPhotos(ctx, since, 50).filter { Rules.isNew(it.dateAdded, since, it.id, done) }.reversed()
        var n = 0
        for (p in todo) {
            if (!claim(ctx, p.id)) continue
            if (copyExists(ctx, Rules.outputName(p.name))) continue
            if (process(ctx, p)) n++
        }
        n
    }

    /** L'original de la dernière photo de l'appareil photo (pour « Retoucher » dans LightCraft). */
    fun latestPhotoUri(ctx: Context): Uri? =
        recentPhotos(ctx, 0, 1).firstOrNull()?.let { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.id) }

    /** « Filtrer la dernière photo » : la plus récente de l'appareil photo, même déjà faite, même avant l'activation. */
    fun processLatest(ctx: Context): Boolean = synchronized(lock) {
        val p = recentPhotos(ctx, 0, 1).firstOrNull() ?: run { addLog(ctx, "aucune photo dans DCIM/Camera"); return false }
        claim(ctx, p.id)
        if (copyExists(ctx, Rules.outputName(p.name))) { addLog(ctx, "${p.name} : la copie existe déjà dans Filtré"); return true }
        process(ctx, p)
    }

    private fun process(ctx: Context, p: Photo): Boolean {
        val presets = presets(ctx)
        if (presets.isEmpty()) { addLog(ctx, "aucun preset choisi : ${p.name} laissée telle quelle"); return false }
        val work = File(ctx.cacheDir, "travail").apply { deleteRecursively(); mkdirs() }
        val input = File(work, "photo.jpg")
        val output = File(work, "copie.jpg")
        val src = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, p.id)
        try {
            ctx.contentResolver.openInputStream(src)!!.use { i -> input.outputStream().use { i.copyTo(it) } }
            val t0 = System.currentTimeMillis()
            val r = run(ctx, input, output, presets.map { it.first })
            if (!output.isFile || output.length() == 0L) throw IllegalStateException(r)
            val uri = save(ctx, output, Rules.outputName(p.name), p.dateTaken)
            addLog(ctx, "${p.name} → Filtré (${(System.currentTimeMillis() - t0) / 100 / 10.0} s)")
            Log.i(TAG, "copie $uri")
            return true
        } catch (e: Exception) {
            addLog(ctx, "${p.name} : échec — ${(e.message ?: e.javaClass.simpleName).take(160)}")
            return false
        } finally {
            work.deleteRecursively()
        }
    }

    /** Lance le moteur (exécutable natif livré dans l'APK, extrait dans nativeLibraryDir). */
    private fun run(ctx: Context, input: File, output: File, presets: List<File>): String {
        val exe = File(ctx.applicationInfo.nativeLibraryDir, "libfiltre.so")
        val home = File(ctx.filesDir, "moteur").apply { mkdirs() }
        val pb = ProcessBuilder(listOf(exe.path, input.path, output.path) + presets.map { it.path })
            .directory(home).redirectErrorStream(true)
        pb.environment().apply {
            put("HOME", home.path); put("TMPDIR", ctx.cacheDir.path)
            put("XDG_CONFIG_HOME", File(home, "config").path); put("XDG_DATA_HOME", File(home, "data").path)
            put("XDG_CACHE_HOME", File(ctx.cacheDir, "moteur").path)
        }
        val proc = pb.start()
        val text = StringBuilder()
        val reader = Thread { proc.inputStream.bufferedReader().forEachLine { if (text.length < 4000) text.append(it).append('\n') } }.apply { start() }
        if (!proc.waitFor(4, TimeUnit.MINUTES)) { proc.destroyForcibly(); throw IllegalStateException("le moteur a dépassé 4 minutes") }
        reader.join(2000)
        if (proc.exitValue() != 0) throw IllegalStateException(text.toString().trim().lines().lastOrNull() ?: "code ${proc.exitValue()}")
        return text.toString().trim()
    }

    /** Range la copie dans Pictures/Filtré (visible dans Google Photos), datée comme l'original. */
    private fun save(ctx: Context, file: File, name: String, dateTaken: Long): Uri {
        val cr = ctx.contentResolver
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Rules.OUT_DIR)
            if (dateTaken > 0) put(MediaStore.Images.Media.DATE_TAKEN, dateTaken)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = cr.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v)
            ?: throw IllegalStateException("enregistrement refusé")
        try {
            cr.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
            cr.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) { cr.delete(uri, null, null); throw e }
        return uri
    }
}
