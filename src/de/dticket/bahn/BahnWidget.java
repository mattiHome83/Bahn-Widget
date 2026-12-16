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
    private static final String REFRESH = "de.dticket.bahn.REFRESH", DRAW = "de.dticket.bahn.DRAW", HUB = "de.dticket.bahn.HUB", EARLIER = "de.dticket.bahn.EARLIER", LATER = "de.dticket.bahn.LATER";

    @Override public void onReceive(final Context c, final Intent i) {
        final String action = i.getAction();
        final int id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
        if (DRAW.equals(action)) {
            Store s = new Store(c, id);
            if (s.pinned() != null && System.currentTimeMillis() - s.pinAt() > 4 * 60000) pinAndDraw(c); else drawAll(c);
        } else if (EARLIER.equals(action) || LATER.equals(action)) {
            final int n = i.getIntExtra("n", 3);
            draw(c, id, true);
            final PendingResult pending = goAsync();
            new Thread(new Runnable() {
                @Override public void run() {
                    try { new Store(c, id).shown().turn(LATER.equals(action), n); } finally { draw(c, id, false); if (pending != null) pending.finish(); }
                }
            }).start();
        } else if (HUB.equals(action) && id != 0) {
            Store s = new Store(c, id);
            s.hubOn(!s.hubOn());
            if (System.currentTimeMillis() - s.shown().at() > 2 * 60000) load(c, new int[] {id}); else draw(c, id, false);
        } else if (REFRESH.equals(action) && id != 0) {
            new Store(c, id).shown().unpage();
            load(c, new int[] {id});
        } else {
            super.onReceive(c, i);
        }
    }

    private void pinAndDraw(final Context c) {
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            @Override public void run() {
                try { syncPin(c); } finally { if (pending != null) pending.finish(); }
            }
        }).start();
    }

    /** Holt den Stand der angepinnten Fahrt und zeichnet neu. Kommt der Zug später an, verschiebt sich auch die Weiterfahrt. Nicht im Hauptthread aufrufen. */
    static void syncPin(Context c) {
        new Store(c, 0).refreshPin();
        for (int id : ids(c)) { Store s = new Store(c, id).shown(); if (s.isHub()) s.refresh(); }
        drawAll(c);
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
                    for (int id : ids) { new Store(c, id).shown().refresh(); draw(c, id, false); }
                } finally {
                    if (pending != null) pending.finish();
                }
            }
        }).start();
    }

    static int[] ids(Context c) { return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, BahnWidget.class)); }

    static void draw(Context c, int id, boolean loading) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        Store own = new Store(c, id), s = own.shown();
        Bundle size = m.getAppWidgetOptions(id);
        int high = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110), wide = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250);
        long now = System.currentTimeMillis(), base = s.base();
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        Timetable.Journey pin = s.pinned();
        List<Timetable.Journey> list = s.list();
        int from = Timetable.start(list, s.pageKey(), base);
        boolean empty = from >= list.size(), ready = s.ready();

        // Platz in dp: 50 für Kopf und Rand, angepinnt 70 groß oder 36 als Zeile mit Linie. Der Rest gehört den Fahrten.
        boolean big = pin != null && high >= 220;
        int n = Math.max(1, Math.min(3, (high - 50 - (pin == null ? 0 : big ? 70 : 36)) / 18));
        boolean lanes = (high - 50 - (pin == null ? 0 : big ? 70 : 36)) / n >= 36;

        // Der Kopf öffnet die App, die Uhrzeit rechts ist der Stand und lädt neu.
        PendingIntent edit = screen(c, new Intent(c, MainActivity.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).setData(Uri.parse("bahn:" + id)));
        long at = pin != null ? Math.min(s.pinAt(), s.at() == 0 ? s.pinAt() : s.at()) : s.at();
        v.setTextViewText(R.id.route, s.fromId().isEmpty() ? "Bahn mit D-Ticket" : s.fromName() + "\n→ " + s.toName());
        boolean city = Store.city(c) && ready;
        v.setViewVisibility(R.id.hub, city ? View.VISIBLE : View.GONE);
        // Der Knopf nennt die jeweils andere Ansicht.
        v.setTextViewText(R.id.hub, s.isHub() ? "Ganze Reise" : own.hubName().equals(Timetable.HUB) ? "Ab Hbf" : "Ab " + own.hubName().replace("München-", "").replace("München ", ""));
        v.setOnClickPendingIntent(R.id.hub, tap(c, HUB, id));
        v.setTextViewText(R.id.stand, !ready ? "" : loading ? "Lädt" : at == 0 ? "Neu laden" : (s.failed() ? "Offline " : "") + Timetable.clock(at));
        v.setTextColor(R.id.stand, c.getColor(s.failed() && !loading ? R.color.late : R.color.soft));
        v.setContentDescription(R.id.stand, "Stand " + Timetable.clock(at) + ", tippen zum Aktualisieren");
        v.setOnClickPendingIntent(R.id.route, edit);
        v.setOnClickPendingIntent(R.id.stand, tap(c, REFRESH, id));
        v.removeAllViews(R.id.top);
        v.removeAllViews(R.id.rows);
        v.setViewVisibility(R.id.next, big || (pin == null && empty) ? View.VISIBLE : View.GONE);
        if (pin != null) {
            if (big) {
                top(c, v, pin, now);
                v.setOnClickPendingIntent(R.id.next, detail(c, id, pin));
            } else {
                v.addView(R.id.top, row(c, id, pin, true, false, wide, now));
            }
            v.addView(R.id.top, lane(c, pin, wide, now));
            v.setOnClickPendingIntent(R.id.top, detail(c, id, pin));
        } else if (empty) {
            v.setTextViewText(R.id.time, !ready ? "Einrichten" : loading ? "Lädt" : s.failed() ? "Keine Daten" : "Keine Fahrt");
            v.setTextViewText(R.id.delay, "");
            v.setTextViewText(R.id.meta, !ready ? "Zum Auswählen der Strecke tippen" : "Nur Nahverkehr");
            v.setTextViewText(R.id.arrival, "");
            v.setOnClickPendingIntent(R.id.next, edit);
        }
        for (int i = from; i < Math.min(list.size(), from + n); i++) {
            Timetable.Journey j = list.get(i);
            if (lanes) {
                RemoteViews item = new RemoteViews(c.getPackageName(), R.layout.item);
                item.addView(R.id.item, row(c, id, j, false, false, wide, now));
                item.addView(R.id.item, lane(c, j, wide, now));
                item.setOnClickPendingIntent(R.id.item, detail(c, id, j));
                v.addView(R.id.rows, item);
            } else {
                v.addView(R.id.rows, row(c, id, j, false, true, wide, now));
            }
        }

        for (int b : new int[] {R.id.earlier, R.id.later}) {
            v.setViewVisibility(b, ready ? View.VISIBLE : View.GONE);
            v.setOnClickPendingIntent(b, PendingIntent.getBroadcast(c, id, new Intent(c, BahnWidget.class).setAction(b == R.id.later ? LATER : EARLIER)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("n", n), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }

        // Zur nächsten Abfahrt oder Ankunft neu zeichnen. Eine angepinnte Fahrt holt etwa alle 5 Minuten neue Verspätungen, unterwegs rückt der Zug alle 2 Minuten weiter.
        // Der Wecker weckt das Handy nicht auf, er holt den Abruf beim nächsten Einschalten nach.
        int first = Timetable.start(list, "", base);
        long next = first < list.size() ? list.get(first).real + 31000 : now + 15 * 60000;
        if (pin != null) next = Math.min(next, pin.step(now).done ? now + 5 * 60000 : Math.min(now + (now > pin.real ? 2 : 5) * 60000, Math.max(now + 60000, pin.step(now).real + 31000)));
        if (s.paging()) next = Math.min(next, s.pageUntil() + 1000);
        c.getSystemService(AlarmManager.class).set(AlarmManager.RTC, next, tap(c, DRAW, id));

        m.updateAppWidget(id, v);
    }

    private static RemoteViews lane(Context c, Timetable.Journey j, int wide, long now) {
        RemoteViews lane = new RemoteViews(c.getPackageName(), R.layout.lane);
        lane.setImageViewBitmap(R.id.lane, Lane.draw(c, j, Math.min(400, wide - 24), now));
        lane.setContentDescription(R.id.lane, Lane.words(j, now));
        return lane;
    }

    /** Die angepinnte Fahrt, groß. Sie zeigt immer den nächsten Schritt der Reise. */
    private static void top(Context c, RemoteViews v, Timetable.Journey j, long now) {
        Timetable.Step s = j.step(now);
        String warning = j.warning(now);
        int late = s.delay();
        v.setTextViewText(R.id.time, Timetable.clock(s.plan));
        v.setTextViewText(R.id.delay, s.cancelled ? "fällt aus" : late > 0 ? "+" + late + " min" : s.live ? "pünktlich" : "ohne Echtzeit");
        v.setTextColor(R.id.delay, c.getColor(s.cancelled || late > 0 ? R.color.late : s.live ? R.color.good : R.color.soft));
        v.setTextViewText(R.id.meta, warning != null ? warning : s.text);
        v.setTextColor(R.id.meta, c.getColor(warning != null ? R.color.late : R.color.soft));
        v.setTextViewText(R.id.arrival, j.goal(s, now));
        v.setTextColor(R.id.arrival, c.getColor(j.arrDelay() > 0 ? R.color.late : R.color.ink));
    }

    private static RemoteViews row(Context c, int id, Timetable.Journey j, boolean mine, boolean fit, int wide, long now) {
        boolean gone = !mine && j.real + 30000 <= now;
        RemoteViews r = new RemoteViews(c.getPackageName(), fit ? R.layout.row_fit : R.layout.row);
        // Frühere Fahrten zeigen ihre Abfahrt, daran erkennt man den eigenen Zug.
        Timetable.Step s = j.step(mine ? now : j.real);
        String warning = mine ? j.warning(now) : null;
        String text = Store.city(c) && (!mine || now < j.real) ? j.chain() : s.text;
        if (wide < 300 && (!mine || now < j.real)) text = j.lines();
        r.setTextViewText(R.id.r_time, Timetable.when(s.plan, now));
        r.setTextViewText(R.id.r_delay, s.cancelled ? "entfällt" : s.delay() > 0 || s.live ? "+" + s.delay() : "");
        // "+0" in Grün heißt pünktlich laut Echtzeit. Ohne Echtzeitdaten bleibt die Stelle leer.
        r.setTextColor(R.id.r_delay, c.getColor(s.cancelled || s.delay() > 0 ? R.color.late : R.color.good));
        r.setTextViewText(R.id.r_meta, warning != null ? warning : text);
        r.setTextColor(R.id.r_meta, c.getColor(warning != null ? R.color.late : gone ? R.color.muted : R.color.soft));
        r.setTextColor(R.id.r_time, c.getColor(gone ? R.color.muted : R.color.ink));
        // Die Ankunft steht immer da, mit Verspätung. In schmalen Widgets weicht dafür das Gleis.
        String goal = mine ? j.goal(s, now) : j.arrival();
        r.setTextViewText(R.id.r_arrival, goal);
        r.setTextColor(R.id.r_arrival, c.getColor(gone ? R.color.muted : j.arrDelay() > 0 ? R.color.late : R.color.ink));
        r.setViewVisibility(R.id.r_arrival, goal.isEmpty() ? View.GONE : View.VISIBLE);
        r.setOnClickPendingIntent(R.id.row, detail(c, id, j));
        return r;
    }

    private static PendingIntent screen(Context c, Intent i) {
        return PendingIntent.getActivity(c, 0, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent detail(Context c, int id, Timetable.Journey j) { return screen(c, DetailActivity.intent(c, id, j)); }

    private static PendingIntent tap(Context c, String action, int id) {
        Intent i = new Intent(c, BahnWidget.class).setAction(action).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
