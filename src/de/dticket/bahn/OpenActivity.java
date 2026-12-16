package de.dticket.bahn;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** Ohne eigene Anzeige: öffnet die Verbindung im DB Navigator, ohne ihn auf bahn.de im Browser. */
public class OpenActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent view = new Intent(Intent.ACTION_VIEW, getIntent().getData()).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(new Intent(view).setPackage("de.hafas.android.db"));
        } catch (ActivityNotFoundException | SecurityException e) {
            try { startActivity(view); } catch (ActivityNotFoundException none) { Toast.makeText(this, "Weder DB Navigator noch Browser gefunden", Toast.LENGTH_LONG).show(); }
        }
        finish();
    }
}
