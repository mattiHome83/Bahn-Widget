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
    private static final String REFRESH = "de.dticket.bahn.REFRESH", SWAP = "de.dticket.bahn.SWAP", DRAW = "de.dticket.bahn.DRAW", PIN = "de.dticket.bahn.PIN", EARLIER = "de.dticket.bahn.EARLIER", LATER = "de.dticket.bahn.LATER";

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
                    try { new Store(c, id).turn(LATER.equals(action), n); } finally { draw(c, id, false); if (pending != null) pending.finish(); }
                }
            }).start();
        } else if (PIN.equals(action)) {
            Store s = new Store(c, id);
            Timetable.Journey j = s.find(i.getStringExtra("key"));
            if (j == null) return;
            if (s.isPinned(j)) { s.unpin(); drawAll(c); } else { s.pin(j); s.unpage(); drawAll(c); pinAndDraw(c); }
        } else if ((REFRESH.equals(action) || SWAP.equals(action)) && id != 0) {
            if (SWAP.equals(action)) new Store(c, id).swap(); else new Store(c, id).unpage();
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
        Timetable.Journey pin = s.pinned();
        List<Timetable.Journey> list = s.list();
        int from = Timetable.start(list, s.pageKey(), now);
        boolean empty = from >= list.size(), ready = s.ready();

        // Platz in dp: 52 für Kopf und Rand, 15 Fußzeile, 24 je Knopf, angepinnt 74 groß oder 40 als Zeile mit Linie. Der Rest gehört den Fahrten.
        boolean foot = high >= 170 || s.failed(), split = high >= 145, big = pin != null && high >= 259;
        int room = high - 52 - (foot ? 15 : 0) - (split ? 48 : 24) - (pin == null ? 0 : big ? 74 : 40);
        int n = Math.max(1, Math.min(3, room / 18));
        boolean lanes = room / n >= 42;
        int pad = Math.round((room / n >= 50 ? 8 : 4) * c.getResources().getDisplayMetrics().density);

        v.setTextViewText(R.id.route, s.fromId().isEmpty() ? "Bahn mit D-Ticket" : s.fromName() + "\n→ " + s.toName());
        PendingIntent edit = screen(c, new Intent(c, MainActivity.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).setData(Uri.parse("bahn:" + id)));
        v.removeAllViews(R.id.top);
        v.removeAllViews(R.id.rows);
        v.setViewVisibility(R.id.next, big || (pin == null && empty) ? View.VISIBLE : View.GONE);
        if (pin != null) {
            if (big) {
                top(c, v, pin, now);
                v.setOnClickPendingIntent(R.id.next, detail(c, id, pin));
                v.setOnClickPendingIntent(R.id.pin, pin(c, id, pin));
            } else {
                v.addView(R.id.top, row(c, id, pin, true, false, wide, now));
            }
            v.addView(R.id.top, lane(c, pin, wide, now));
        } else if (empty) {
            v.setTextViewText(R.id.time, !ready ? "Einrichten" : loading ? "Lädt" : s.failed() ? "Keine Daten" : "Keine Fahrt");
            v.setTextViewText(R.id.delay, "");
            v.setTextViewText(R.id.meta, !ready ? "Zum Auswählen der Strecke tippen" : "Nur Nahverkehr");
            v.setTextViewText(R.id.arrival, "");
            v.setViewVisibility(R.id.pin, View.GONE);
            v.setOnClickPendingIntent(R.id.next, edit);
        }
        for (int i = from; i < Math.min(list.size(), from + n); i++) {
            Timetable.Journey j = list.get(i);
            if (lanes) {
                RemoteViews item = new RemoteViews(c.getPackageName(), R.layout.item);
                item.addView(R.id.item, row(c, id, j, false, false, wide, now));
                item.addView(R.id.item, lane(c, j, wide, now));
                v.addView(R.id.rows, item);
            } else {
                v.addView(R.id.rows, row(c, id, j, false, true, wide, now));
            }
        }

        // Unter 145 dp Höhe stehen beide Knöpfe nebeneinander unter den Fahrten.
        v.setViewVisibility(R.id.earlier_bar, ready && split ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.later_bar, ready && split ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.both_bar, ready && !split ? View.VISIBLE : View.GONE);
        for (int b : new int[] {R.id.earlier, R.id.earlier2, R.id.later, R.id.later2}) {
            boolean later = b == R.id.later || b == R.id.later2;
            v.setTextViewText(b, loading ? "Lädt" : later ? "▼ Später" : "▲ Früher");
            v.setViewPadding(b, 0, pad, 0, pad);
            v.setOnClickPendingIntent(b, PendingIntent.getBroadcast(c, id, new Intent(c, BahnWidget.class).setAction(later ? LATER : EARLIER)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("n", n), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }

        // Zur nächsten Abfahrt oder Ankunft neu zeichnen. Eine angepinnte Fahrt holt etwa alle 5 Minuten neue Verspätungen.
        // Der Wecker weckt das Handy nicht auf, er holt den Abruf beim nächsten Einschalten nach.
        int first = Timetable.start(list, "", now);
        long next = first < list.size() ? list.get(first).real + 31000 : now + 15 * 60000;
        if (pin != null) next = Math.min(next, pin.step(now).done ? now + 5 * 60000 : Math.min(now + 5 * 60000, Math.max(now + 60000, pin.step(now).real + 31000)));
        if (s.paging()) next = Math.min(next, s.pageUntil() + 1000);
        c.getSystemService(AlarmManager.class).set(AlarmManager.RTC, next, tap(c, DRAW, id));

        long at = pin != null ? Math.min(s.pinAt(), s.at() == 0 ? s.pinAt() : s.at()) : s.at();
        v.setViewVisibility(R.id.foot, foot ? View.VISIBLE : View.GONE);
        v.setTextViewText(R.id.foot, loading && ready ? "Wird geladen" : (at == 0 ? "" : "Stand " + Timetable.clock(at) + " · ") + (s.failed() ? "Abruf fehlgeschlagen" : "Daten: Transitous"));
        v.setOnClickPendingIntent(R.id.edit, edit);
        v.setOnClickPendingIntent(R.id.swap, tap(c, SWAP, id));
        v.setOnClickPendingIntent(R.id.refresh, tap(c, REFRESH, id));
        m.updateAppWidget(id, v);
    }

    private static RemoteViews lane(Context c, Timetable.Journey j, int wide, long now) {
        RemoteViews lane = new RemoteViews(c.getPackageName(), R.layout.lane);
        lane.setImageViewBitmap(R.id.lane, Lane.draw(c, j, Math.min(400, wide - 24), now));
        lane.setContentDescription(R.id.lane, Lane.words(j));
        return lane;
    }

    /** Die angepinnte Fahrt, groß. Sie zeigt immer den nächsten Schritt der Reise. */
    private static void top(Context c, RemoteViews v, Timetable.Journey j, long now) {
        Timetable.Step s = j.step(now);
        Timetable.Leg lost = j.lost(now);
        int late = s.delay();
        v.setTextViewText(R.id.time, Timetable.clock(s.plan));
        v.setTextViewText(R.id.delay, s.cancelled ? "fällt aus" : late > 0 ? "+" + late + " min" : s.live ? "pünktlich" : "ohne Echtzeit");
        v.setTextColor(R.id.delay, c.getColor(s.cancelled || late > 0 ? R.color.late : R.color.soft));
        v.setTextViewText(R.id.meta, lost != null ? "Anschluss " + lost.line + " nicht erreichbar" : s.text);
        v.setTextColor(R.id.meta, c.getColor(lost != null ? R.color.late : R.color.soft));
        v.setTextViewText(R.id.arrival, j.arrival());
        mark(c, v, R.id.pin, true);
    }

    private static RemoteViews row(Context c, int id, Timetable.Journey j, boolean mine, boolean fit, int wide, long now) {
        boolean gone = !mine && j.real + 30000 <= now;
        RemoteViews r = new RemoteViews(c.getPackageName(), fit ? R.layout.row_fit : R.layout.row);
        // Frühere Fahrten zeigen ihre Abfahrt, daran erkennt man den eigenen Zug.
        Timetable.Step s = j.step(mine ? now : j.real);
        Timetable.Leg lost = mine ? j.lost(now) : null;
        r.setTextViewText(R.id.r_time, Timetable.when(s.plan, now));
        r.setTextViewText(R.id.r_delay, s.cancelled ? "entfällt" : s.delay() > 0 ? "+" + s.delay() : "");
        r.setTextViewText(R.id.r_meta, lost != null ? "Anschluss " + lost.line + " weg" : s.text);
        r.setTextColor(R.id.r_meta, c.getColor(lost != null ? R.color.late : gone ? R.color.muted : R.color.soft));
        r.setTextColor(R.id.r_time, c.getColor(gone ? R.color.muted : R.color.ink));
        r.setTextViewText(R.id.r_arrival, "an " + Timetable.clock(j.arrPlan));
        r.setViewVisibility(R.id.r_arrival, wide < 300 || (mine && now > j.real) ? View.GONE : View.VISIBLE);
        mark(c, r, R.id.r_pin, mine);
        if (!Store.canPin(j)) r.setViewVisibility(R.id.r_pin, View.INVISIBLE);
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
