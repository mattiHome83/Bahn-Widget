package de.dticket.bahn;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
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
                store.refreshPin();
                BahnWidget.drawAll(DetailActivity.this);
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
        lane.setContentDescription(Lane.words(j));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(12));
        size.setMargins(0, dp(16), 0, dp(8));
        box.addView(lane, size);
        for (int i = 0; i < j.legs.size(); i++) {
            Timetable.Leg l = j.legs.get(i);
            text(l.line + (l.cancelled ? " fällt aus" : l.live ? "" : " (ohne Echtzeit)"), 16, l.cancelled ? R.color.late : R.color.accent, 12);
            stop(l.dep, l.depDelay(), l.from, l.track);
            stop(l.arr, l.arrDelay(), l.to, l.arrTrack);
            if (i + 1 < j.legs.size()) {
                long min = Math.round((j.legs.get(i + 1).depReal - l.arrReal) / 60000.0);
                text(j.missed(i) ? "Anschluss nach jetzigem Stand nicht erreichbar" : "Umstieg: " + min + " min", 14, j.missed(i) ? R.color.late : R.color.soft, 8);
            }
        }
        text("Stand " + Timetable.clock(pinned ? store.pinAt() : store.at()) + " · Daten: Transitous", 13, R.color.soft, 16);
        if (Store.canPin(j)) button(pinned ? "Anpinnen aufheben" : "Anpinnen: bleibt oben im Widget", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (pinned) store.unpin(); else store.pin(j);
                BahnWidget.drawAll(DetailActivity.this);
                fill();
                if (!pinned) refresh();
            }
        });
        button("Im DB Navigator suchen", new View.OnClickListener() { @Override public void onClick(View v) { open(j, true); } });
        button("Auf bahn.de im Browser suchen", new View.OnClickListener() { @Override public void onClick(View v) { open(j, false); } });
    }

    private void open(Timetable.Journey j, boolean app) {
        try {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(Timetable.dbLink(new DbStations(getAssets().open("stations.txt")), j))).addCategory(Intent.CATEGORY_BROWSABLE);
            // Der Selektor wählt einen Browser, sonst finge der DB Navigator auch diesen Link ab.
            if (app) view.setPackage("de.hafas.android.db");
            else view.setSelector(new Intent(Intent.ACTION_VIEW, Uri.parse("http://")).addCategory(Intent.CATEGORY_BROWSABLE));
            startActivity(view);
        } catch (ActivityNotFoundException | IOException e) {
            Toast.makeText(this, app ? "DB Navigator nicht gefunden" : "Kein Browser gefunden", Toast.LENGTH_LONG).show();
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
