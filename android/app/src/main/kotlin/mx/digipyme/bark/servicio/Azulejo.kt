package mx.digipyme.bark.servicio

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import mx.digipyme.bark.Ajustes
import mx.digipyme.bark.ui.MainActivity

/** Botón en los ajustes rápidos (junto a Wi-Fi y Bluetooth) para apagar o encender la escucha. */
class Azulejo : TileService() {
    override fun onStartListening() {
        val si = Ajustes(this).atento && ServicioBark.actual != null
        qsTile?.apply { state = if (si) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; label = "Bark"; if (Build.VERSION.SDK_INT >= 29) subtitle = if (si) "Atento" else "Apagado"; updateTile() }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        if (ServicioBark.actual != null && Ajustes(this).atento) { ServicioBark.apagar(this); return }
        // El micrófono solo se puede encender con la app a la vista.
        val i = Intent(this, MainActivity::class.java).putExtra("encender", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 7, i, PendingIntent.FLAG_IMMUTABLE))
        else @Suppress("DEPRECATION") startActivityAndCollapse(i)
    }
}
