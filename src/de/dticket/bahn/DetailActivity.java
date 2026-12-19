package de.dticket.bahn;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Alle Züge, Gleise, Umstiege und Verspätungen einer Verbindung. Hier lässt sie sich auch anpinnen. */
public class DetailActivity extends Activity {
    private Store store;
    private String key;
    private LinearLayout box;

    static Intent intent(Context c, int id, Timetable.Journey j) {
        return new Intent(c, DetailActivity.class).setData(new Uri.Builder().scheme("bahn").authority("fahrt").appendPath("" + id).appendPath(j.key()).build())
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("key", j.key());
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this, getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0));
        key = getIntent().getStringExtra("key");
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(20), dp(20), dp(20));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        setContentView(scroll);
        setTitle("Verbindung");
        fill();
        Timetable.Journey j = store.find(key);
        if (j != null && store.isPinned(j)) refresh();
    }

    private void refresh() {
        new Thread(new Runnable() {
            @Override public void run() {
                BahnWidget.syncPin(getApplicationContext());
                runOnUiThread(new Runnable() { @Override public void run() { if (!isDestroyed()) fill(); } });
            }
        }).start();
    }

    private void fill() {
        box.removeAllViews();
        final Timetable.Journey j = store.find(key);
        if (j == null) { text("Diese Verbindung ist nicht mehr im Fahrplan.", 16, R.color.ink, 0); return; }
        long now = System.currentTimeMillis();
        final boolean pinned = store.isPinned(j);
        text(j.first().from + " → " + j.last().to, 20, R.color.ink, 0);
        text(Timetable.clock(j.plan) + " bis " + Timetable.clock(j.arrPlan) + (j.arrDelay() > 0 ? ", Ankunft +" + j.arrDelay() + " min" : ""), 16, j.arrDelay() > 0 ? R.color.late : R.color.soft, 4);
        ImageView lane = new ImageView(this);
        int wide = Math.min(600, getResources().getConfiguration().screenWidthDp - 40);
        lane.setImageBitmap(Lane.draw(this, j, wide, now));
        lane.setScaleType(ImageView.ScaleType.FIT_XY);
        lane.setContentDescription(Lane.words(j, now));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(16));
        size.setMargins(0, dp(16), 0, dp(8));
        box.addView(lane, size);
        for (int i = 0; i < j.legs.size(); i++) {
            Timetable.Leg l = j.legs.get(i);
            text(l.line + (l.cancelled ? " fällt aus" : l.live ? "" : " (ohne Echtzeit)"), 16, l.cancelled ? R.color.late : R.color.accent, 12);
            stop(l.dep, l.depDelay(), l.from, l.track);
            stop(l.arr, l.arrDelay(), l.to, l.arrTrack);
            if (i + 1 < j.legs.size()) {
                text(j.missed(i) ? "Anschluss nach jetzigem Stand nicht erreichbar" : "Umstieg: " + j.transfer(i) + " min", 14, j.tight(i) ? R.color.bad : j.snug(i) ? R.color.slow : R.color.soft, 8);
            }
        }
        text("Stand " + Timetable.clock(pinned ? store.pinAt() : store.at()) + " · Daten: Transitous", 13, R.color.soft, 16);
        if (Store.canPin(j)) button(pinned ? "Anpinnen aufheben" : "Anpinnen: bleibt oben im Widget", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (pinned) store.unpin(); else store.pin(j);
                store.hubAuto();
                BahnWidget.drawAll(DetailActivity.this);
                fill();
                if (!pinned) refresh();
            }
        });
        button("Im DB Navigator suchen", new View.OnClickListener() { @Override public void onClick(View v) { open(j, true); } });
        button("Auf bahn.de im Browser suchen", new View.OnClickListener() { @Override public void onClick(View v) { open(j, false); } });
    }

    private static final String[] NAVIGATOR = {"de.hafas.android.db", "de.hafas.android.db.huawei"};

    /**
     * Zum DB Navigator: zuerst den Teilen-Link der DB für genau diese Fahrt holen, das braucht das Netz und dauert kurz.
     * Klappt das nicht, der Suchlink, dann die alte Adresse der App, dann die App ohne Suche, zuletzt eine Auswahl.
     */
    private void open(final Timetable.Journey j, final boolean app) {
        if (!app) { fallback(j, false); return; }
        if (busy) return;
        busy = true;
        Toast.makeText(this, "Verbindung wird bei der DB gesucht", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                final String share = DbShare.link(j);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        if (isDestroyed()) return;
                        Intent view = share == null ? null : new Intent(Intent.ACTION_VIEW, Uri.parse(share)).addCategory(Intent.CATEGORY_BROWSABLE);
                        for (String pkg : NAVIGATOR)
                            try { if (view != null) { startActivity(new Intent(view).setPackage(pkg)); return; } } catch (ActivityNotFoundException | SecurityException ignored) { }
                        fallback(j, true);
                    }
                });
            }
        }).start();
    }

    private boolean busy;

    private void fallback(Timetable.Journey j, boolean app) {
        Uri link;
        try {
            link = Uri.parse(Timetable.dbLink(new DbStations(getAssets().open("stations.txt")), j));
        } catch (IOException e) {
            Toast.makeText(this, "Bahnhofsliste fehlt", Toast.LENGTH_LONG).show();
            return;
        }
        Intent view = new Intent(Intent.ACTION_VIEW, link).addCategory(Intent.CATEGORY_BROWSABLE);
        if (!app) {
            // Der Selektor wählt einen Browser, sonst finge der DB Navigator auch diesen Link ab.
            view.setSelector(new Intent(Intent.ACTION_VIEW, Uri.parse("http://")).addCategory(Intent.CATEGORY_BROWSABLE));
            try { startActivity(view); } catch (ActivityNotFoundException e) { Toast.makeText(this, "Kein Browser gefunden", Toast.LENGTH_LONG).show(); }
            return;
        }
        for (String pkg : NAVIGATOR)
            try { startActivity(new Intent(view).setPackage(pkg)); return; } catch (ActivityNotFoundException | SecurityException ignored) { }
        // Ältere, nicht dokumentierte Adresse der App mit Start, Ziel und Uhrzeit.
        SimpleDateFormat day = new SimpleDateFormat("dd.MM.yy", Locale.GERMANY), hour = new SimpleDateFormat("HH:mm", Locale.GERMANY);
        day.setTimeZone(TimeZone.getTimeZone("Europe/Berlin"));
        hour.setTimeZone(TimeZone.getTimeZone("Europe/Berlin"));
        Uri old = Uri.parse("dbnavigator://query.exe/dn?S=" + Uri.encode(j.first().from) + "&Z=" + Uri.encode(j.last().to) + "&date=" + day.format(new Date(j.plan))
                + "&time=" + hour.format(new Date(j.plan)) + "&timesel=depart&start=1");
        try { startActivity(new Intent(Intent.ACTION_VIEW, old)); return; } catch (ActivityNotFoundException | SecurityException ignored) { }
        for (String pkg : NAVIGATOR) {
            Intent start = getPackageManager().getLaunchIntentForPackage(pkg);
            if (start == null) continue;
            String route = j.first().from + " → " + j.last().to + ", ab " + Timetable.clock(j.plan);
            ClipboardManager clip = getSystemService(ClipboardManager.class);
            if (clip != null) clip.setPrimaryClip(ClipData.newPlainText("Verbindung", route));
            Toast.makeText(this, "Der DB Navigator nimmt keine Suche an. Bitte dort eingeben: " + route, Toast.LENGTH_LONG).show();
            try { startActivity(start); return; } catch (ActivityNotFoundException | SecurityException ignored) { }
        }
        try {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_VIEW, link), "Verbindung öffnen mit"));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Weder DB Navigator noch Browser gefunden", Toast.LENGTH_LONG).show();
        }
    }

    private void stop(long at, int delay, String name, String track) {
        text(Timetable.clock(at) + (delay > 0 ? " +" + delay : "") + "   " + name + (track.isEmpty() ? "" : " · Gl. " + track), 16, delay > 0 ? R.color.late : R.color.ink, 4);
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private void text(String words, int size, int color, int top) {
        TextView t = new TextView(this);
        t.setText(words);
        t.setTextSize(size);
        t.setTextColor(getColor(color));
        t.setPadding(0, dp(top), 0, 0);
        box.addView(t);
    }

    private void button(String label, View.OnClickListener tap) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setOnClickListener(tap);
        box.addView(b);
    }
}
