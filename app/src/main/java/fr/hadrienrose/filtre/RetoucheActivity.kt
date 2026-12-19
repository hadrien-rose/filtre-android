package fr.hadrienrose.filtre

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/**
 * « Retoucher » : ouvre LightCraft sur la DERNIÈRE photo prise (l'original, pas la copie filtrée), pour réappliquer le
 * preset, l'ajuster et enregistrer une nouvelle copie. Sans écran à elle : elle passe la main et se ferme.
 */
class RetoucheActivity : Activity() {
    companion object {
        const val LIGHTCRAFT = "io.github.artcraftandroid.lightcraft"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = try { Filtre.latestPhotoUri(this) } catch (_: SecurityException) { null }
        if (uri == null) {
            Toast.makeText(this, R.string.retouche_none, Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java))
        } else {
            val edit = Intent(Intent.ACTION_EDIT).setDataAndType(uri, "image/jpeg").setPackage(LIGHTCRAFT)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            try { startActivity(edit) } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, R.string.retouche_no_app, Toast.LENGTH_LONG).show()
            }
        }
        finish()
    }
}
