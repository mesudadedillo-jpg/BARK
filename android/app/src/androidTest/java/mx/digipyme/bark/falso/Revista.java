package mx.digipyme.bark.falso;

import android.app.Activity;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Una app cualquiera con un artículo, un código QR, un enlace, un teléfono y un código de verificación: lo que Bark ve desde encima. */
public class Revista extends Activity {
    private TextView t(LinearLayout c, String s, int tam) { TextView v = new TextView(this); v.setText(s); v.setTextSize(tam); v.setTextColor(0xFF222222); v.setPadding(0, 12, 0, 12); c.addView(v); return v; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(48, 48, 48, 48);
        t(c, "La fonda de doña Mari", 26);
        t(c, "Comida corrida de lunes a sábado, de una a cinco de la tarde. Hoy hay mole de olla, chiles rellenos y agua de jamaica.", 17);
        Button p = new Button(this); p.setText("Pedir mesa"); p.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { Log.i("Revista", "toque|Pedir mesa"); ((Button) v).setText("Mesa pedida"); } }); c.addView(p);
        ImageView q = new ImageView(this); try { q.setImageBitmap(BitmapFactory.decodeStream(getAssets().open("qr.png"))); } catch (Exception e) { Log.w("Revista", e); } q.setContentDescription(null); c.addView(q, new LinearLayout.LayoutParams(420, 420));
        t(c, "Menú completo en www.ejemplo.mx/menu. Pedidos al 775 123 4567.", 17);
        t(c, "Tu código de verificación es 482913.", 17);
        EditText e = new EditText(this); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); e.setText("secretisimo"); c.addView(e);
        for (int i = 1; i <= 40; i++) t(c, "Platillo " + i, 17);
        ScrollView s = new ScrollView(this); s.setBackgroundColor(Color.WHITE); s.addView(c); s.setFitsSystemWindows(true); s.setFocusableInTouchMode(true); setContentView(s); s.requestFocus();
        s.setOnScrollChangeListener(new View.OnScrollChangeListener() { @Override public void onScrollChange(View v, int x, int y, int ax, int ay) { Log.i("Revista", "deslizó|" + y); } });
    }
}
