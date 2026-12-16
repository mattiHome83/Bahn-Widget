package de.dticket.bahn;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.util.ArrayList;
import java.util.List;

public class BahnWidget extends AppWidgetProvider {
    private static final String REFRESH = "de.dticket.bahn.REFRESH", SWAP = "de.dticket.bahn.SWAP", DRAW = "de.dticket.bahn.DRAW", PIN = "de.dticket.bahn.PIN";

    @Override public void onReceive(final Context c, final Intent i) {
        final String action = i.getAction();
        final int id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
        if (DRAW.equals(action)) {
            Store s = new Store(c, id);
            if (s.pinned() != null && System.currentTimeMillis() - s.pinAt() > 4 * 60000) pinAndDraw(c); else drawAll(c);
        } else if (PIN.equals(action)) {
            Store s = new Store(c, id);
            Timetable.Journey j = s.find(i.getStringExtra("key"));
            if (j == null) return;
            if (s.isPinned(j)) { s.unpin(); drawAll(c); } else { s.pin(j); drawAll(c); pinAndDraw(c); }
        } else if ((REFRESH.equals(action) || SWAP.equals(action)) && id != 0) {
            if (SWAP.equals(action)) new Store(c, id).swap();
            load(c, new int[] {id});
        } else {
            super.onReceive(c, i);
        }
    }

    private void pinAndDraw(final Context c) {
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            @Override public void run() {
                try { new Store(c, 0).refreshPin(); drawAll(c); } finally { if (pending != null) pending.finish(); }
            }
        }).start();
    }

    static void drawAll(Context c) { for (int id : ids(c)) draw(c, id, false); }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        RefreshJob.schedule(c);
        load(c, ids);
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) { draw(c, id, false); }
    @Override public void onDeleted(Context c, int[] ids) { for (int id : ids) new Store(c, id).clear(); }
    @Override public void onDisabled(Context c) { RefreshJob.cancel(c); }

    private void load(final Context c, final int[] ids) {
        for (int id : ids) draw(c, id, true);
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    new Store(c, 0).refreshPin();
                    for (int id : ids) { new Store(c, id).refresh(); draw(c, id, false); }
                } finally {
                    if (pending != null) pending.finish();
                }
            }
        }).start();
    }

    static int[] ids(Context c) { return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, BahnWidget.class)); }

    static void draw(Context c, int id, boolean loading) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        Store s = new Store(c, id);
        Bundle size = m.getAppWidgetOptions(id);
        int high = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110), wide = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250);
        long now = System.currentTimeMillis();
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        // Die angepinnte Fahrt steht oben, darunter die nächsten anderen.
        Timetable.Journey pin = s.pinned();
        List<Timetable.Journey> list = new ArrayList<Timetable.Journey>();
        if (pin != null) list.add(pin);
        for (Timetable.Journey j : s.coming()) if (pin == null || !pin.key().equals(j.key())) list.add(j);
        // Unter 202 dp Höhe passt die große Anzeige nicht über zwei weitere Zeilen: dann drei gleich hohe Zeilen.
        boolean compact = high < 202 && !list.isEmpty();
        v.setViewVisibility(R.id.next, compact ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.foot, high < 150 && !list.isEmpty() && !s.failed() ? View.GONE : View.VISIBLE);
        v.setTextViewText(R.id.route, s.fromId().isEmpty() ? "Bahn mit D-Ticket" : s.fromName() + "\n→ " + s.toName());
        v.removeAllViews(R.id.rows);
        PendingIntent edit = screen(c, new Intent(c, MainActivity.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).setData(Uri.parse("bahn:" + id)));
        if (list.isEmpty()) {
            boolean ready = s.ready();
            v.setTextViewText(R.id.time, !ready ? "Einrichten" : loading ? "Lädt" : s.failed() ? "Keine Daten" : "Keine Fahrt");
            v.setTextViewText(R.id.delay, "");
            v.setTextViewText(R.id.meta, !ready ? "Zum Auswählen der Strecke tippen" : "Nur Nahverkehr");
            v.setTextViewText(R.id.arrival, "");
            v.setViewVisibility(R.id.pin, View.GONE);
            v.setOnClickPendingIntent(R.id.next, edit);
        } else {
            // Immer mindestens drei Fahrten, bei mehr Höhe weitere: 146 für Kopf, oberste Fahrt, Linie, Fußzeile und Rand, 28 je Zeile.
            int end = Math.min(list.size(), compact ? 3 : 1 + Math.max(2, Math.min(8, (high - 146) / 28)));
            for (int i = 0; i < end; i++) {
                Timetable.Journey j = list.get(i);
                boolean mine = j == pin;
                if (i == 0 && !compact) {
                    top(c, v, j, mine, now);
                    v.setOnClickPendingIntent(R.id.next, detail(c, id, j));
                    v.setOnClickPendingIntent(R.id.pin, pin(c, id, j));
                } else {
                    v.addView(R.id.rows, row(c, id, j, mine, compact, wide, now));
                }
                if (i == 0 && high >= 120) {
                    RemoteViews lane = new RemoteViews(c.getPackageName(), R.layout.lane);
                    lane.setImageViewBitmap(R.id.lane, Lane.draw(c, j, Math.min(500, wide - 24), now));
                    lane.setContentDescription(R.id.lane, Lane.words(j));
                    v.addView(R.id.rows, lane);
                }
            }
            // Zur nächsten Abfahrt oder Ankunft neu zeichnen. Eine angepinnte Fahrt holt etwa alle 5 Minuten neue Verspätungen.
            // Der Wecker weckt das Handy nicht auf, er holt den Abruf beim nächsten Einschalten nach.
            long next = pin == null ? list.get(0).real + 31000 : pin.step(now).done ? now + 5 * 60000 : Math.min(now + 5 * 60000, Math.max(now + 60000, pin.step(now).real + 31000));
            c.getSystemService(AlarmManager.class).set(AlarmManager.RTC, next, tap(c, DRAW, id));
        }
        long at = pin != null ? Math.min(s.pinAt(), s.at() == 0 ? s.pinAt() : s.at()) : s.at();
        v.setTextViewText(R.id.foot, loading && s.ready() ? "Wird aktualisiert" : (at == 0 ? "" : "Stand " + Timetable.clock(at) + " · ") + (s.failed() ? "Abruf fehlgeschlagen" : "Daten: Transitous"));
        v.setOnClickPendingIntent(R.id.edit, edit);
        v.setOnClickPendingIntent(R.id.swap, tap(c, SWAP, id));
        v.setOnClickPendingIntent(R.id.refresh, tap(c, REFRESH, id));
        m.updateAppWidget(id, v);
    }

    /** Die oberste Fahrt, groß. Angepinnt zeigt sie immer den nächsten Schritt der Reise. */
    private static void top(Context c, RemoteViews v, Timetable.Journey j, boolean mine, long now) {
        Timetable.Step s = j.step(now);
        Timetable.Leg lost = mine ? j.lost(now) : null;
        int late = s.delay();
        v.setTextViewText(R.id.time, Timetable.clock(s.plan));
        v.setTextViewText(R.id.delay, s.cancelled ? "fällt aus" : late > 0 ? "+" + late + " min" : s.live ? "pünktlich" : "ohne Echtzeit");
        v.setTextColor(R.id.delay, c.getColor(s.cancelled || late > 0 ? R.color.late : R.color.soft));
        v.setTextViewText(R.id.meta, lost != null ? "Anschluss " + lost.line + " nicht erreichbar" : s.text);
        v.setTextColor(R.id.meta, c.getColor(lost != null ? R.color.late : R.color.soft));
        v.setTextViewText(R.id.arrival, j.arrival());
        mark(c, v, R.id.pin, mine);
    }

    private static RemoteViews row(Context c, int id, Timetable.Journey j, boolean mine, boolean fit, int wide, long now) {
        RemoteViews r = new RemoteViews(c.getPackageName(), fit ? R.layout.row_fit : R.layout.row);
        Timetable.Step s = j.step(now);
        Timetable.Leg lost = mine ? j.lost(now) : null;
        r.setTextViewText(R.id.r_time, Timetable.clock(s.plan));
        r.setTextViewText(R.id.r_delay, s.cancelled ? "entfällt" : s.delay() > 0 ? "+" + s.delay() : "");
        r.setTextViewText(R.id.r_meta, lost != null ? "Anschluss " + lost.line + " weg" : s.text);
        r.setTextColor(R.id.r_meta, c.getColor(lost != null ? R.color.late : R.color.soft));
        r.setTextViewText(R.id.r_arrival, "an " + Timetable.clock(j.arrPlan));
        r.setViewVisibility(R.id.r_arrival, wide < 300 || (mine && now > j.real) ? View.GONE : View.VISIBLE);
        mark(c, r, R.id.r_pin, mine);
        r.setOnClickPendingIntent(R.id.row, detail(c, id, j));
        r.setOnClickPendingIntent(R.id.r_pin, pin(c, id, j));
        return r;
    }

    private static void mark(Context c, RemoteViews v, int view, boolean mine) {
        v.setViewVisibility(view, View.VISIBLE);
        v.setInt(view, "setColorFilter", c.getColor(mine ? R.color.accent : R.color.passed));
        v.setContentDescription(view, mine ? "Anpinnen aufheben" : "Verbindung anpinnen");
    }

    private static PendingIntent screen(Context c, Intent i) {
        return PendingIntent.getActivity(c, 0, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent detail(Context c, int id, Timetable.Journey j) { return screen(c, DetailActivity.intent(c, id, j)); }

    private static PendingIntent pin(Context c, int id, Timetable.Journey j) {
        Intent i = new Intent(DetailActivity.intent(c, id, j)).setClass(c, BahnWidget.class).setAction(PIN);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent tap(Context c, String action, int id) {
        Intent i = new Intent(c, BahnWidget.class).setAction(action).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
