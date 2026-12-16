package de.dticket.bahn;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Strecke und letzter Fahrplan je Widget. Die Nummer 0 ist die Strecke der App, sie gilt auch für neue Widgets. */
final class Store {
    /** Abrufe laufen nacheinander, sonst überschriebe einer die Seiten des anderen. */
    private static final Object NET = new Object();
    private final SharedPreferences p;
    private final int id;

    Store(Context c, int id) {
        p = c.getSharedPreferences("bahn", Context.MODE_PRIVATE);
        this.id = id;
        if (id != 0 && !p.contains(id + ".fromId") && p.contains("0.fromId"))
            route(p.getString("0.fromId", ""), p.getString("0.fromName", ""), p.getString("0.toId", ""), p.getString("0.toName", ""));
    }

    private String s(String key) { return p.getString(id + "." + key, ""); }
    String fromId() { return s("fromId"); }
    String fromName() { return s("fromName"); }
    String toId() { return s("toId"); }
    String toName() { return s("toName"); }
    long at() { return p.getLong(id + ".at", 0); }
    boolean failed() { return p.getBoolean(id + ".failed", false); }
    String contact() { return p.getString("contact", ""); }
    void contact(String c) { p.edit().putString("contact", c).commit(); }
    boolean ready() { return !fromId().isEmpty() && !toId().isEmpty() && !contact().isEmpty(); }

    void route(String fromId, String fromName, String toId, String toName) {
        p.edit().putString(id + ".fromId", fromId).putString(id + ".fromName", fromName).putString(id + ".toId", toId).putString(id + ".toName", toName)
                .remove(id + ".data").remove(id + ".prev").remove(id + ".next").remove(id + ".page").remove(id + ".pageUntil").remove(id + ".at").remove(id + ".failed").commit();
    }

    void swap() { route(toId(), toName(), fromId(), fromName()); }

    /** Lädt neu ab jetzt. Bei einem Fehler bleibt der alte Fahrplan stehen. Gibt die Fehlermeldung oder null zurück. */
    String refresh() {
        if (!ready()) return "Bitte Strecke und Kontakt eintragen";
        synchronized (NET) {
            String from = fromId(), to = toId();
            try {
                JSONObject now = new JSONObject(Timetable.plan(from, to, "", contact()));
                List<Timetable.Journey> list = Timetable.journeys(now.toString());
                String prev = now.optString("previousPageCursor"), next = now.optString("nextPageCursor");
                if (paging() && !s("prev").isEmpty()) {
                    // Beim Blättern bleiben alle geladenen Seiten erhalten.
                    list = Timetable.join(list, pool());
                    prev = s("prev");
                    next = s("next");
                } else if (pinned() == null && !prev.isEmpty()) {
                    // Die Seite davor gleich mitladen, damit der erste Tipp auf Früher sofort wirkt.
                    try {
                        JSONObject before = new JSONObject(Timetable.plan(from, to, prev, contact()));
                        list = Timetable.join(list, Timetable.journeys(before.toString()));
                        prev = before.optString("previousPageCursor");
                    } catch (IOException ignored) { }
                }
                if (from.equals(fromId()) && to.equals(toId())) keep(list, prev, next).putLong(id + ".at", System.currentTimeMillis()).putBoolean(id + ".failed", false).commit();
                return null;
            } catch (Exception e) {
                p.edit().putBoolean(id + ".failed", true).commit();
                return e.getMessage() == null ? "Keine Verbindung zum Server" : e.getMessage();
            }
        }
    }

    /** Lädt die Seite davor oder danach dazu. Gibt die Fehlermeldung oder null zurück. */
    String more(boolean later) {
        synchronized (NET) {
            String from = fromId(), to = toId();
            try {
                // Eine Seite kann nur Fernzüge oder Bekanntes enthalten, dann gleich die nächste versuchen.
                for (int tries = 0; tries < 3; tries++) {
                    String prev = s("prev"), next = s("next"), cursor = later ? next : prev;
                    if (cursor.isEmpty()) return "Bitte zuerst aktualisieren";
                    JSONObject page = new JSONObject(Timetable.plan(from, to, cursor, contact()));
                    List<Timetable.Journey> old = pool(), all = Timetable.join(old, Timetable.journeys(page.toString()));
                    if (!from.equals(fromId()) || !to.equals(toId())) return null;
                    keep(all, later ? prev : page.optString("previousPageCursor"), later ? page.optString("nextPageCursor") : next).commit();
                    if (all.size() > old.size()) return null;
                }
                return "Keine weiteren Verbindungen gefunden";
            } catch (Exception e) {
                return e.getMessage() == null ? "Keine Verbindung zum Server" : e.getMessage();
            }
        }
    }

    private SharedPreferences.Editor keep(List<Timetable.Journey> list, String prev, String next) throws JSONException {
        return p.edit().putString(id + ".data", Timetable.pack(list)).putString(id + ".prev", prev).putString(id + ".next", next).remove(id + ".past").remove(id + ".pastUntil");
    }

    /** Alle geladenen Fahrten, frühere und spätere. */
    private List<Timetable.Journey> pool() {
        try {
            if (!s("data").isEmpty()) return Timetable.journeys(s("data"));
        } catch (JSONException ignored) { }
        return new ArrayList<Timetable.Journey>();
    }

    /** Alle geladenen Fahrten ohne die angepinnte, die steht schon oben. */
    List<Timetable.Journey> list() {
        Timetable.Journey pin = pinned();
        List<Timetable.Journey> out = new ArrayList<Timetable.Journey>();
        for (Timetable.Journey j : pool()) if (pin == null || !pin.key().equals(j.key())) out.add(j);
        return out;
    }

    /** Geblättert bleibt das Widget zehn Minuten, danach zeigt es wieder die nächsten Fahrten. */
    boolean paging() { return pageUntil() > System.currentTimeMillis(); }
    long pageUntil() { return p.getLong(id + ".pageUntil", 0); }
    String pageKey() { return paging() ? s("page") : ""; }
    void unpage() { p.edit().remove(id + ".page").remove(id + ".pageUntil").commit(); }

    /** Blättert um n Fahrten und lädt bei Bedarf nach. */
    void turn(boolean later, int n) {
        // Wer schnell zweimal tippt, blättert nacheinander zwei Seiten weiter.
        synchronized (NET) { turnPage(later, n); }
    }

    private void turnPage(boolean later, int n) {
        long now = System.currentTimeMillis();
        List<Timetable.Journey> list = list();
        int at = Timetable.start(list, pageKey(), now);
        String key = at < list.size() ? list.get(at).key() : "";
        if (later ? at + 2 * n > list.size() : at < n) {
            more(later);
            list = list();
            // Am Ende der Liste gibt es keine erste Fahrt, dann zählt die Uhrzeit.
            at = Timetable.start(list, key, now);
        }
        // Stand die Anzeige leer am Ende, sind die eben geladenen Fahrten schon die nächsten drei.
        int to = !later ? Math.max(0, at - n) : key.isEmpty() ? at : at + n;
        if (to >= list.size()) return;
        if (to == Timetable.start(list, "", now)) unpage();
        else p.edit().putString(id + ".page", list.get(to).key()).putLong(id + ".pageUntil", System.currentTimeMillis() + 10 * 60000).commit();
    }

    /** Die angepinnte Fahrt gilt für die App und alle Widgets. Eine Viertelstunde nach der Ankunft löst sie sich von selbst. */
    Timetable.Journey pinned() {
        String raw = p.getString("pin", "");
        if (raw.isEmpty()) return null;
        try {
            Timetable.Journey j = Timetable.journey(new JSONObject(raw));
            if (j != null && j.arrReal + 15 * 60000 > System.currentTimeMillis()) return j;
        } catch (JSONException ignored) { }
        unpin();
        return null;
    }

    long pinAt() { return p.getLong("pinAt", 0); }
    void pin(Timetable.Journey j) { p.edit().putString("pin", j.raw.toString()).putLong("pinAt", at()).commit(); }
    void unpin() { p.edit().remove("pin").remove("pinAt").commit(); }

    boolean isPinned(Timetable.Journey j) {
        Timetable.Journey pin = pinned();
        return pin != null && pin.key().equals(j.key());
    }

    /** Holt den Stand jedes Zugs der angepinnten Fahrt, der noch nicht am Ziel ist. Es bleiben immer die gewählten Züge. */
    void refreshPin() {
        Timetable.Journey j = pinned();
        if (j == null || contact().isEmpty()) return;
        boolean fresh = true;
        try {
            JSONArray legs = j.raw.getJSONArray("legs");
            for (int i = 0; i < legs.length(); i++) {
                JSONObject leg = legs.getJSONObject(i);
                String trip = leg.optString("tripId");
                if (trip.isEmpty() || Timetable.time(leg.getString("endTime")) + 5 * 60000 < System.currentTimeMillis()) continue;
                try {
                    fresh &= Timetable.merge(leg, new JSONObject(Timetable.trip(trip, contact())));
                } catch (IOException e) {
                    fresh = false;
                }
            }
        } catch (JSONException e) {
            fresh = false;
        }
        // Inzwischen gelöst oder eine andere Fahrt angepinnt: nichts überschreiben.
        if (!isPinned(j)) return;
        SharedPreferences.Editor e = p.edit().putString("pin", j.raw.toString());
        if (fresh) e.putLong("pinAt", System.currentTimeMillis());
        e.commit();
    }

    /** Nach der Ankunft würde sich die Fahrt gleich wieder lösen. */
    static boolean canPin(Timetable.Journey j) { return j.arrReal + 15 * 60000 > System.currentTimeMillis(); }

    /** Die Fahrt zu einem Schlüssel, auch wenn sie schon abgefahren ist, sonst null. */
    Timetable.Journey find(String key) {
        Timetable.Journey pin = pinned();
        if (pin != null && pin.key().equals(key)) return pin;
        for (Timetable.Journey j : pool()) if (j.key().equals(key)) return j;
        return null;
    }

    void clear() {
        SharedPreferences.Editor e = p.edit();
        for (String key : p.getAll().keySet()) if (key.startsWith(id + ".")) e.remove(key);
        e.commit();
    }
}
