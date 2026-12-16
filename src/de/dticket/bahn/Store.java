package de.dticket.bahn;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Strecke und letzter Fahrplan je Widget. Die Nummer 0 ist die Strecke der App, sie gilt auch für neue Widgets. */
final class Store {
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
                .remove(id + ".data").remove(id + ".past").remove(id + ".pastUntil").remove(id + ".at").remove(id + ".failed").commit();
    }

    void swap() { route(toId(), toName(), fromId(), fromName()); }

    /** Lädt neu. Bei einem Fehler bleibt der alte Fahrplan stehen. Gibt die Fehlermeldung oder null zurück. */
    String refresh() {
        if (!ready()) return "Bitte Strecke und Kontakt eintragen";
        String from = fromId(), to = toId();
        try {
            String data = Timetable.plan(from, to, "", contact());
            Timetable.journeys(data);
            // Frühere Fahrten braucht es nur, solange keine angepinnt ist. Scheitert der zweite Abruf, gelten die bekannten weiter.
            String before = "";
            String cursor = new JSONObject(data).optString("previousPageCursor");
            if (pinned() == null && !cursor.isEmpty())
                try { before = Timetable.plan(from, to, cursor, contact()); } catch (IOException ignored) { }
            JSONArray kept = new JSONArray();
            for (Timetable.Journey j : Timetable.earlier(System.currentTimeMillis(), before, s("data"), s("past"))) kept.put(j.raw);
            String past = new JSONObject().put("itineraries", kept).toString();
            // Wurde die Strecke inzwischen geändert, gehört die Antwort nicht mehr dazu.
            if (from.equals(fromId()) && to.equals(toId()))
                p.edit().putString(id + ".data", data).putString(id + ".past", past).putLong(id + ".at", System.currentTimeMillis()).putBoolean(id + ".failed", false).commit();
            return null;
        } catch (Exception e) {
            p.edit().putBoolean(id + ".failed", true).commit();
            return e.getMessage() == null ? "Keine Verbindung zum Server" : e.getMessage();
        }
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

    /** Die letzten zwei Abfahrten. */
    List<Timetable.Journey> earlier() { return Timetable.earlier(System.currentTimeMillis(), s("data"), s("past")); }

    /** Im niedrigen Widget blendet der Uhr-Knopf die früheren Fahrten für fünf Minuten ein. */
    boolean showPast() { return p.getLong(id + ".pastUntil", 0) > System.currentTimeMillis(); }
    long pastUntil() { return p.getLong(id + ".pastUntil", 0); }
    void showPast(boolean on) { p.edit().putLong(id + ".pastUntil", on ? System.currentTimeMillis() + 5 * 60000 : 0).commit(); }

    /** Nach der Ankunft würde sich die Fahrt gleich wieder lösen. */
    static boolean canPin(Timetable.Journey j) { return j.arrReal + 15 * 60000 > System.currentTimeMillis(); }

    /** Die Fahrt zu einem Schlüssel, auch wenn sie schon abgefahren ist, sonst null. */
    Timetable.Journey find(String key) {
        Timetable.Journey pin = pinned();
        if (pin != null && pin.key().equals(key)) return pin;
        for (String json : new String[] {s("data"), s("past")})
            try {
                if (!json.isEmpty()) for (Timetable.Journey j : Timetable.journeys(json)) if (j.key().equals(key)) return j;
            } catch (JSONException ignored) { }
        return null;
    }

    /** Alle Fahrten, die noch nicht abgefahren sind. */
    List<Timetable.Journey> coming() {
        String data = s("data");
        if (data.isEmpty()) return Collections.emptyList();
        List<Timetable.Journey> out = new ArrayList<Timetable.Journey>();
        try {
            for (Timetable.Journey j : Timetable.journeys(data)) if (j.real + 30000 > System.currentTimeMillis()) out.add(j);
        } catch (JSONException e) {
            return Collections.emptyList();
        }
        return out;
    }

    void clear() {
        SharedPreferences.Editor e = p.edit();
        for (String key : p.getAll().keySet()) if (key.startsWith(id + ".")) e.remove(key);
        e.commit();
    }
}
