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
import java.util.List;

public class BahnWidget extends AppWidgetProvider {
    private static final String REFRESH = "de.dticket.bahn.REFRESH", SWAP = "de.dticket.bahn.SWAP", DRAW = "de.dticket.bahn.DRAW";

    @Override public void onReceive(final Context c, final Intent i) {
        final String action = i.getAction();
        final int id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
        if (DRAW.equals(action)) {
            for (int w : ids(c)) draw(c, w, false);
        } else if ((REFRESH.equals(action) || SWAP.equals(action)) && id != 0) {
            if (SWAP.equals(action)) new Store(c, id).swap();
            load(c, new int[] {id});
        } else {
            super.onReceive(c, i);
        }
    }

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
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        List<Timetable.Journey> list = s.coming();
        v.setTextViewText(R.id.route, s.fromId().isEmpty() ? "Bahn mit D-Ticket" : s.fromName() + "\n→ " + s.toName());
        v.removeAllViews(R.id.rows);
        // Unter 188 dp Höhe passt die große Anzeige nicht über zwei weitere Zeilen: dann drei gleich hohe Zeilen.
        boolean compact = high < 188 && !list.isEmpty();
        v.setViewVisibility(R.id.next, compact ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.foot, high < 133 && !list.isEmpty() && !s.failed() ? View.GONE : View.VISIBLE);
        if (list.isEmpty()) {
            boolean ready = s.ready();
            v.setTextViewText(R.id.time, !ready ? "Einrichten" : loading ? "Lädt" : s.failed() ? "Keine Daten" : "Keine Fahrt");
            v.setTextViewText(R.id.delay, "");
            v.setTextViewText(R.id.meta, !ready ? "Zum Auswählen der Strecke tippen" : "Nur Nahverkehr");
            v.setTextViewText(R.id.arrival, "");
        } else {
            Timetable.Journey j = list.get(0);
            int late = j.delay();
            v.setTextViewText(R.id.time, Timetable.clock(j.plan));
            v.setTextViewText(R.id.delay, j.cancelled ? "fällt aus" : late > 0 ? "+" + late + " min" : j.live ? "pünktlich" : "ohne Echtzeit");
            v.setTextColor(R.id.delay, c.getColor(j.cancelled || late > 0 ? R.color.late : R.color.soft));
            v.setTextViewText(R.id.meta, j.meta());
            v.setTextViewText(R.id.arrival, j.arrival());
            // Immer mindestens drei Fahrten, bei mehr Höhe weitere: 132 für Kopf, nächste Fahrt, Fußzeile und Rand, 28 je Zeile.
            int end = Math.min(list.size(), compact ? 3 : 1 + Math.max(2, Math.min(8, (high - 132) / 28)));
            for (int i = compact ? 0 : 1; i < end; i++) {
                Timetable.Journey r = list.get(i);
                RemoteViews row = new RemoteViews(c.getPackageName(), compact ? R.layout.row_fit : R.layout.row);
                row.setTextViewText(R.id.r_time, Timetable.clock(r.plan));
                row.setTextViewText(R.id.r_delay, r.cancelled ? "entfällt" : r.delay() > 0 ? "+" + r.delay() : "");
                row.setTextViewText(R.id.r_meta, r.meta());
                row.setTextViewText(R.id.r_arrival, "an " + Timetable.clock(r.arrPlan));
                row.setViewVisibility(R.id.r_arrival, wide < 230 ? View.GONE : View.VISIBLE);
                row.setOnClickPendingIntent(R.id.row, db(c, s, r));
                v.addView(R.id.rows, row);
            }
            // Nach der Abfahrt rückt die nächste Fahrt nach, auch ohne neuen Abruf.
            c.getSystemService(AlarmManager.class).set(AlarmManager.RTC, j.real + 31000,
                    PendingIntent.getBroadcast(c, 0, new Intent(c, BahnWidget.class).setAction(DRAW), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        String stand = s.at() == 0 ? "" : "Stand " + Timetable.clock(s.at()) + " · ";
        v.setTextViewText(R.id.foot, loading && s.ready() ? "Wird aktualisiert" : stand + (s.failed() ? "Abruf fehlgeschlagen" : "Daten: Transitous"));
        Intent open = new Intent(c, MainActivity.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).setData(Uri.parse("bahn:" + id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent show = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.edit, show);
        v.setOnClickPendingIntent(R.id.next, list.isEmpty() ? show : db(c, s, list.get(0)));
        v.setOnClickPendingIntent(R.id.swap, tap(c, SWAP, id));
        v.setOnClickPendingIntent(R.id.refresh, tap(c, REFRESH, id));
        m.updateAppWidget(id, v);
    }

    /** Öffnet diese Fahrt im DB Navigator. */
    private static PendingIntent db(Context c, Store s, Timetable.Journey j) {
        Intent i = new Intent(c, OpenActivity.class).setData(Uri.parse(Timetable.dbLink(s.fromName(), s.toName(), j.plan))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent tap(Context c, String action, int id) {
        Intent i = new Intent(c, BahnWidget.class).setAction(action).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
