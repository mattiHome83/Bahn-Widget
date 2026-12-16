package de.dticket.bahn;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONException;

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
                .remove(id + ".data").remove(id + ".at").remove(id + ".failed").commit();
    }

    void swap() { route(toId(), toName(), fromId(), fromName()); }

    /** Lädt neu. Bei einem Fehler bleibt der alte Fahrplan stehen. Gibt die Fehlermeldung oder null zurück. */
    String refresh() {
        if (!ready()) return "Bitte Strecke und Kontakt eintragen";
        String from = fromId(), to = toId();
        try {
            String data = Timetable.plan(from, to, contact());
            Timetable.journeys(data);
            // Wurde die Strecke inzwischen geändert, gehört die Antwort nicht mehr dazu.
            if (from.equals(fromId()) && to.equals(toId()))
                p.edit().putString(id + ".data", data).putLong(id + ".at", System.currentTimeMillis()).putBoolean(id + ".failed", false).commit();
            return null;
        } catch (Exception e) {
            p.edit().putBoolean(id + ".failed", true).commit();
            return e.getMessage() == null ? "Keine Verbindung zum Server" : e.getMessage();
        }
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
