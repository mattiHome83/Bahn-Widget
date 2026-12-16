package de.dticket.bahn;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

/** Strecke wählen und Verbindungen ansehen. Dient auch als Einrichtung eines Widgets. */
public class MainActivity extends Activity {
    private int id;
    private boolean configuring;
    private Store store;
    private String fromId, fromName, toId, toName;
    private Button from, to;
    private EditText contact;
    private TextView results;
    private LinearLayout rows;
    private int before = 0, after = 3;
    private boolean loading;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
        configuring = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE.equals(getIntent().getAction());
        if (configuring) setResult(RESULT_CANCELED, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        store = new Store(this, id);
        fromId = store.fromId(); fromName = store.fromName(); toId = store.toId(); toName = store.toName();

        int pad = dp(20);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, pad);
        from = button(box, "", new View.OnClickListener() { @Override public void onClick(View v) { ask(true); } });
        to = button(box, "", new View.OnClickListener() { @Override public void onClick(View v) { ask(false); } });
        button(box, "Richtung tauschen", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String i = fromId, n = fromName;
                fromId = toId; fromName = toName; toId = i; toName = n;
                label();
                // Eine schon gespeicherte Strecke gilt sofort in der neuen Richtung.
                if (!configuring && store.ready() && !fromId.isEmpty() && !toId.isEmpty()) save();
            }
        });
        text(box, "Dein Kontakt (E-Mail oder Website). Der Datendienst Transitous verlangt ihn bei jeder Anfrage. Er geht nur dorthin.", 13);
        contact = new EditText(this);
        contact.setSingleLine(true);
        contact.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        contact.setHint("name@beispiel.de");
        contact.setText(store.contact());
        box.addView(contact);
        button(box, id == 0 ? "Speichern und Verbindungen laden" : "Für dieses Widget speichern", new View.OnClickListener() { @Override public void onClick(View v) { save(); } });
        if (id == 0) button(box, "Widget zum Startbildschirm hinzufügen", new View.OnClickListener() { @Override public void onClick(View v) { pin(); } });
        results = text(box, "", 13);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        box.addView(rows);
        TextView source = text(box, "Nur Nahverkehr: RE, RB, S- und U-Bahn, Tram, Bus. Ohne Gewähr, dass das Deutschlandticket auf jeder Fahrt gilt.\n\nFahrplan: Transitous, Quellen und Lizenzen ansehen. Bahnhofsnummern: DB InfraGO, CC BY 4.0", 13);
        source.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://transitous.org/sources/"))); } catch (RuntimeException e) { toast("Kein Browser gefunden"); }
            }
        });
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        setContentView(scroll);
        label();
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private Button button(LinearLayout box, String label, View.OnClickListener tap) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setOnClickListener(tap);
        box.addView(b);
        return b;
    }

    private TextView text(LinearLayout box, String words, int size) {
        TextView t = new TextView(this);
        t.setText(words);
        t.setTextSize(size);
        t.setTextColor(getColor(R.color.soft));
        t.setPadding(0, dp(12), 0, dp(4));
        box.addView(t);
        return t;
    }

    private void label() {
        from.setText("Von: " + (fromId.isEmpty() ? "Bahnhof wählen" : fromName));
        to.setText("Nach: " + (toId.isEmpty() ? Store.city(this) ? "Haltestelle in München wählen" : "Bahnhof wählen" : toName));
    }

    private void toast(String words) { Toast.makeText(this, words, Toast.LENGTH_LONG).show(); }

    /** Der Kontakt aus dem Feld, oder null mit Hinweis. */
    private String checkedContact() {
        String c = contact.getText().toString().trim();
        if (c.matches("\\S+@\\S+\\.\\S+|(https?://)?\\S+\\.\\S+")) return c;
        toast("Bitte zuerst eine E-Mail-Adresse oder Website als Kontakt eintragen");
        contact.requestFocus();
        return null;
    }

    private void ask(final boolean start) {
        final String who = checkedContact();
        if (who == null) return;
        final EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(!Store.city(this) ? "z. B. Bremen Hbf" : start ? "z. B. Augsburg Hbf" : "Haltestelle, z. B. Odeonsplatz");
        new AlertDialog.Builder(this).setTitle(start ? "Abfahrt" : "Ziel").setView(field).setNegativeButton("Abbrechen", null)
                .setPositiveButton("Suchen", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String name = field.getText().toString().trim();
                        if (!name.isEmpty()) find(start, name, who);
                    }
                }).show();
    }

    private void find(final boolean start, final String name, final String who) {
        new Thread(new Runnable() {
            @Override public void run() {
                List<Timetable.Station> found = null;
                String problem = null;
                try { found = Store.city(MainActivity.this) && !start ? Timetable.searchCity(name, who) : Timetable.search(name, who); } catch (Exception e) { problem = "Suche fehlgeschlagen: " + e.getMessage(); }
                final List<Timetable.Station> list = found;
                final String error = problem;
                runOnUiThread(new Runnable() { @Override public void run() { if (!isFinishing() && !isDestroyed()) choose(start, list, error); } });
            }
        }).start();
    }

    private void choose(final boolean start, final List<Timetable.Station> list, String error) {
        if (error != null) { toast(error); return; }
        if (list.isEmpty()) { toast("Nichts gefunden"); return; }
        String[] names = new String[Math.min(10, list.size())];
        for (int i = 0; i < names.length; i++) {
            Timetable.Station s = list.get(i);
            names[i] = s.name + (s.area.isEmpty() || s.name.contains(s.area) ? "" : ", " + s.area) + (Store.city(this) ? (s.modes.isEmpty() ? "" : "\n" + s.modes) : s.rail ? "" : " (kein Zughalt)");
        }
        new AlertDialog.Builder(this).setTitle(Store.city(this) ? "Haltestelle wählen" : "Bahnhof wählen").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                Timetable.Station s = list.get(i);
                if (start) { fromId = s.id; fromName = s.name; } else { toId = s.id; toName = s.name; }
                label();
            }
        }).show();
    }

    private void save() {
        String who = checkedContact();
        if (who == null) return;
        if (fromId.isEmpty() || toId.isEmpty()) { toast("Bitte Start und Ziel wählen"); return; }
        store.contact(who);
        store.route(fromId, fromName, toId, toName);
        if (id != 0) {
            BahnWidget.draw(this, id, false);
            sendBroadcast(new Intent(this, BahnWidget.class).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[] {id}));
            if (configuring) setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
            finish();
            return;
        }
        rows.removeAllViews();
        before = 0;
        after = 3;
        results.setText("Verbindungen werden geladen");
        new Thread(new Runnable() {
            @Override public void run() {
                final String error = store.refresh();
                runOnUiThread(new Runnable() { @Override public void run() { show(error); } });
            }
        }).start();
    }

    private void show(String error) {
        rows.removeAllViews();
        if (error != null) { results.setText("Abruf fehlgeschlagen: " + error); return; }
        if (store.at() == 0) { results.setText(""); return; }
        long now = System.currentTimeMillis();
        List<Timetable.Journey> list = store.list();
        Timetable.Journey pin = store.pinned();
        int next = Timetable.start(list, "", now);
        results.setText("Stand " + Timetable.clock(store.at()) + ". Antippen zeigt Umstiege und Gleise, die Nadel pinnt deine Fahrt oben im Widget an.\nBalken: grün pünktlich, gelb Umstieg 5 bis 10 min oder über 5 min Verspätung, rot Umstieg unter 5 min, grau ohne Echtzeitdaten.");
        if (pin != null) entry(pin, "Angepinnt: " + pin.first().from + " → " + pin.last().to + "\n", R.color.accent, true, now);
        button(rows, "Früher", new View.OnClickListener() { @Override public void onClick(View v) { more(false); } });
        for (int i = Math.max(0, next - before); i < Math.min(list.size(), next + after); i++) entry(list.get(i), "", i < next ? R.color.muted : R.color.ink, false, now);
        if (next >= list.size()) text(rows, "Keine weitere Abfahrt geladen", 14);
        button(rows, "Später", new View.OnClickListener() { @Override public void onClick(View v) { more(true); } });
    }

    /** Zeigt drei Fahrten mehr davor oder danach und lädt sie bei Bedarf nach. */
    private void more(final boolean later) {
        if (loading) return;
        loading = true;
        results.setText("Verbindungen werden geladen");
        new Thread(new Runnable() {
            @Override public void run() {
                List<Timetable.Journey> list = store.list();
                int next = Timetable.start(list, "", System.currentTimeMillis());
                final String error = (later ? next + after + 3 > list.size() : next < before + 3) ? store.more(later) : null;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        loading = false;
                        if (error != null) toast(error);
                        else if (later) after += 3; else before += 3;
                        show(null);
                    }
                });
            }
        }).start();
    }

    private void entry(final Timetable.Journey j, String before, int color, final boolean pinned, long now) {
        TypedValue touch = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, touch, true);
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        rows.addView(line);
        TextView t = text(line, before + Timetable.when(j.plan, now) + (j.cancelled ? " fällt aus" : j.delay() > 0 ? " +" + j.delay() : "") + "   " + (Store.city(this) ? j.chain() : j.meta()) + "   " + j.arrival(), 16);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        t.setTextColor(getColor(color));
        t.setBackgroundResource(touch.resourceId);
        t.setPadding(0, dp(12), 0, dp(12));
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(DetailActivity.intent(MainActivity.this, id, j)); }
        });
        ImageView lane = new ImageView(this);
        lane.setImageBitmap(Lane.draw(this, j, Math.min(600, getResources().getConfiguration().screenWidthDp - 40), now));
        lane.setScaleType(ImageView.ScaleType.FIT_XY);
        lane.setContentDescription(Lane.words(j, now));
        rows.addView(lane, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(14)));
        if (!Store.canPin(j)) return;
        ImageView p = new ImageView(this);
        p.setImageResource(R.drawable.ic_pin);
        p.setColorFilter(getColor(pinned ? R.color.accent : R.color.muted));
        p.setPadding(dp(12), dp(12), dp(12), dp(12));
        p.setContentDescription(pinned ? "Anpinnen aufheben" : "Verbindung anpinnen");
        p.setBackgroundResource(touch.resourceId);
        line.addView(p, new LinearLayout.LayoutParams(dp(48), dp(48)));
        p.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (pinned) store.unpin(); else store.pin(j);
                store.hubAuto();
                show(null);
                new Thread(new Runnable() {
                    @Override public void run() {
                        BahnWidget.syncPin(getApplicationContext());
                        runOnUiThread(new Runnable() { @Override public void run() { if (!isDestroyed()) show(null); } });
                    }
                }).start();
            }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        show(null);
        if (!store.ready() || loading || System.currentTimeMillis() - store.at() < 5 * 60000) return;
        loading = true;
        new Thread(new Runnable() {
            @Override public void run() {
                store.refreshPin();
                final String error = store.refresh();
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        loading = false;
                        before = 0;
                        after = 3;
                        show(null);
                        if (error != null) toast("Abruf fehlgeschlagen: " + error);
                    }
                });
            }
        }).start();
    }

    /** requestPinAppWidget gibt es ab Android 8. Der Aufruf geht über Reflection, weil gegen API 23 gebaut wird. */
    private void pin() {
        if (!store.ready()) { toast("Bitte zuerst die Strecke speichern"); return; }
        try {
            Object ok = AppWidgetManager.class.getMethod("requestPinAppWidget", ComponentName.class, Bundle.class, PendingIntent.class)
                    .invoke(AppWidgetManager.getInstance(this), new ComponentName(this, BahnWidget.class), null, null);
            if (Boolean.TRUE.equals(ok)) return;
        } catch (ReflectiveOperationException ignored) { }
        toast("Bitte lange auf den Startbildschirm drücken und unter Widgets hinzufügen");
    }
}
