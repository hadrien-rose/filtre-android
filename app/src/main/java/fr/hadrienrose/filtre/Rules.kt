package fr.hadrienrose.filtre

/**
 * Les règles PURES de l'app (testées sans Android, app/src/test) : quelles photos on filtre, le nom de la copie, les
 * versions.
 */
object Rules {
    /** Les adresses des APK publiées (l'Updater n'en télécharge aucune autre). */
    const val RELEASES = "https://github.com/hadrien-rose/filtre-android/releases/download/"
    /** Le dossier des copies filtrées (MediaStore, RELATIVE_PATH). */
    const val OUT_DIR = "Pictures/Filtré/"
    /** Ce qui s'ajoute au nom de la photo : PXL_…_123.jpg → PXL_…_123_filtre.jpg. */
    const val SUFFIX = "_filtre"

    const val DAY_MS = 24 * 3600 * 1000L

    /**
     * Une photo de l'appareil photo à filtrer : un JPEG dans DCIM/Camera (jamais une copie déjà filtrée, ni une capture
     * d'écran, ni une photo d'une autre app).
     */
    fun isCameraPhoto(relativePath: String?, mime: String?, name: String?): Boolean {
        if (relativePath == null || name == null) return false
        val rp = relativePath.trimEnd('/') + "/"
        if (!rp.equals("DCIM/Camera/", ignoreCase = true)) return false
        if (!mime.equals("image/jpeg", ignoreCase = true)) return false
        return !name.substringBeforeLast('.').endsWith(SUFFIX)
    }

    /** Un RAW de l'appareil photo (DNG dans DCIM/Camera, ou un sous-dossier comme DCIM/Camera/raw). */
    fun isCameraRaw(relativePath: String?, mime: String?, name: String?): Boolean {
        if (relativePath == null || name == null) return false
        val rp = relativePath.trimEnd('/') + "/"
        if (!rp.startsWith("DCIM/Camera/", ignoreCase = true)) return false
        return mime.equals("image/x-adobe-dng", ignoreCase = true) || name.endsWith(".dng", ignoreCase = true)
    }

    /** Plus vieux que [days] jours (date de prise de vue, ou d'ajout sans elle) ? */
    fun isOlderThan(takenMs: Long, addedSec: Long, nowMs: Long, days: Int): Boolean {
        val t = if (takenMs > 0) takenMs else addedSec * 1000
        return t > 0 && nowMs - t > days * DAY_MS
    }

    /** Le nom de la copie : le même que l'original, plus le suffixe, toujours en .jpg. */
    fun outputName(name: String): String {
        val base = name.substringBeforeLast('.', name).replace('/', '_')
        return base + SUFFIX + ".jpg"
    }

    /** Une photo prise APRÈS l'activation (on ne refiltre pas tout l'historique) et pas déjà faite. */
    fun isNew(dateAddedSec: Long, sinceSec: Long, id: Long, done: Set<Long>): Boolean = dateAddedSec >= sinceSec && id !in done

    /** Garde les N derniers identifiants faits (la liste ne grossit pas sans fin). */
    fun trimDone(done: List<Long>, keep: Int = 500): List<Long> = if (done.size <= keep) done else done.takeLast(keep)

    // ---------- les versions ----------

    fun isNewer(latestCode: Int, installedCode: Int): Boolean = latestCode > installedCode

    fun shouldPrompt(latestCode: Int, installedCode: Int, promptedCode: Int, promptedAt: Long, now: Long): Boolean =
        isNewer(latestCode, installedCode) && (promptedCode != latestCode || now - promptedAt >= DAY_MS)

    /** Un chemin propre : absolu, sans « . » ni « .. », sans point, barre ou antislash encodés, sans « // ». */
    fun isCleanPath(path: String?): Boolean {
        if (path == null || !path.startsWith("/")) return false
        val low = path.lowercase()
        if ('\\' in path || "//" in path || "%2e" in low || "%2f" in low || "%5c" in low) return false
        return path.split('/').none { it == "." || it == ".." }
    }

    /** Une APK publiée par ce dépôt, en HTTPS, et rien d'autre. */
    fun isReleaseApk(url: String?): Boolean =
        url != null && url.startsWith(RELEASES) && url.endsWith(".apk") && isCleanPath(url.removePrefix("https://github.com"))
}
