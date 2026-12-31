package mx.digipyme.bark.falso;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;

/** En Java porque corre en su propio proceso, donde no está Kotlin. */
public class Tocadiscos extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Log.i("Tocadiscos", "pantalla|" + getIntent().getAction() + "|" + getIntent().getStringExtra("query") + "|" + getIntent().getStringExtra("android.intent.extra.title") + "|" + getIntent().getStringExtra("android.intent.extra.artist"));
        finish();
    }
}
