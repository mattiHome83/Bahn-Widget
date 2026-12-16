package de.dticket.bahn;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import org.json.JSONObject;

/** Prüft Auswertung und Filter mit erfundenen Beispieldaten im Format der Transitous-API. */
public class TimetableTest {
    static void is(Object want, Object got) { if (!want.equals(got)) throw new AssertionError("erwartet " + want + ", war " + got); }
    static JSONObject leg(String mode, String name, String firm) throws Exception { return new JSONObject().put("mode", mode).put("displayName", name).put("agencyName", firm); }
    public static void main(String[] a) throws Exception {
        List<Timetable.Journey> l = Timetable.journeys(new String(Files.readAllBytes(Paths.get("test/plan.json")), "UTF-8"));
        for (Timetable.Journey j : l) System.out.println(Timetable.clock(j.plan) + " +" + j.delay() + " " + j.meta() + " " + j.arrival());
        is(9, l.size()); // 10 Fahrten, der IC ist aussortiert
        is("05:31", Timetable.clock(l.get(0).plan)); is(5, l.get(0).delay()); is("RE5 · Gl. 8", l.get(0).meta()); is("an 06:01 +4", l.get(0).arrival());
        is("S11 · Gl. 10 · 1× um", l.get(2).meta());
        for (String bad : new String[] {"IC 2213", "ICE 5", "FLX 10", "EC 8", "NJ 401"}) is(false, Timetable.allowed(leg("REGIONAL_RAIL", bad, "")));
        for (String good : new String[] {"RE1", "RB 48", "S 6", "ME RE3", "ERB 37", "IRE 1"}) is(true, Timetable.allowed(leg("REGIONAL_RAIL", good, "DB Regio AG")));
        is(false, Timetable.allowed(leg("HIGHSPEED_RAIL", "X", ""))); is(false, Timetable.allowed(leg("COACH", "X", ""))); is(true, Timetable.allowed(leg("BUS", "SEV", "")));
        List<Timetable.Station> s = Timetable.stations("[{\"type\":\"STOP\",\"id\":\"b\",\"name\":\"Bonn Busbahnhof\",\"modes\":[\"BUS\"]},{\"type\":\"STOP\",\"id\":\"x\",\"name\":\"Wien\",\"country\":\"AT\",\"modes\":[\"REGIONAL_RAIL\"]},{\"type\":\"STOP\",\"id\":\"h\",\"name\":\"Bonn Hauptbahnhof\",\"country\":\"DE\",\"modes\":[\"REGIONAL_RAIL\"]}]");
        is(2, s.size()); is("Bonn Hbf", s.get(0).name);
        // Um 06:15 sind vier Fahrten weg: gezeigt werden die letzten zwei, jede einmal.
        String all = new String(Files.readAllBytes(Paths.get("test/plan.json")), "UTF-8");
        List<Timetable.Journey> e = Timetable.earlier(Timetable.time("2026-12-16T05:15:00Z"), "", all, all, "kaputt");
        is(2, e.size()); is("05:51", Timetable.clock(e.get(0).plan)); is("05:59", Timetable.clock(e.get(1).plan));
        is(0, Timetable.earlier(Timetable.time("2026-12-16T04:20:00Z"), all).size()); is(0, Timetable.earlier(Timetable.time("2026-12-16T12:00:00Z"), all).size());
        DbStations db = new DbStations(Files.newInputStream(Paths.get("assets/stations.txt")));
        is("8000207", db.find("Köln Hauptbahnhof", 50.9432, 6.9586).id); is("8000085", db.find("Düsseldorf Hbf", 51.2201, 6.7929).id);
        is("", db.find("Nirgendwo", 54.9, 3.0).id);
        // Reise mit Umstieg: S11 bis Neuss, weiter mit S8.
        Timetable.Journey j = l.get(2);
        j.raw.getJSONArray("legs").getJSONObject(0).getJSONObject("from").put("lat", 50.9432).put("lon", 6.9586);
        j.raw.getJSONArray("legs").getJSONObject(2).getJSONObject("to").put("lat", 51.2201).put("lon", 6.7929);
        j = Timetable.journey(j.raw);
        String u = Timetable.dbLink(db, j), key = j.key();
        System.out.println(u);
        is(true, u.contains("&soid=A%3D1%40O%3DK%C3%B6ln%20Hbf%40X%3D6958729%40Y%3D50943030%40U%3D80%40L%3D8000207%40B%3D1%40&zoid=") && u.contains("&soei=8000207&zoei=8000085&hd=2026-12-16T05:51:00&"));
        long min = 60000, start = Timetable.time("2026-12-16T04:51:00Z");
        is("S11 · Gl. 10 · 1× um", j.step(start - min).text); is(3, j.step(start).delay());
        is("an Neuss Hbf · dann S8 · Gl. 5", j.step(start + 10 * min).text); is(2, j.step(start + 10 * min).delay());
        is("ab Neuss Hbf · S8 · Gl. 5", j.step(start + 30 * min).text);
        is("an Düsseldorf Hbf", j.step(start + 40 * min).text); is(true, j.step(start + 60 * min).done); is(null == j.lost(start), true);
        // Neuer Stand der S11: 14 Minuten später in Neuss, anderes Gleis in Köln. Der Anschluss 06:28 ist weg.
        JSONObject trip = new JSONObject("{\"legs\":[{\"realTime\":true,\"from\":{\"name\":\"Bergisch Gladbach\",\"scheduledDeparture\":\"2026-12-16T04:20:00Z\",\"departure\":\"2026-12-16T04:20:00Z\"},\"intermediateStops\":[{\"name\":\"Köln Hbf\",\"track\":\"11\",\"scheduledArrival\":\"2026-12-16T04:50:00Z\",\"arrival\":\"2026-12-16T04:58:00Z\",\"scheduledDeparture\":\"2026-12-16T04:51:00Z\",\"departure\":\"2026-12-16T05:00:00Z\"},{\"name\":\"Neuss Hbf\",\"scheduledArrival\":\"2026-12-16T05:17:00Z\",\"arrival\":\"2026-12-16T05:31:00Z\"}],\"to\":{\"name\":\"Düsseldorf Flughafen\",\"scheduledArrival\":\"2026-12-16T05:50:00Z\",\"arrival\":\"2026-12-16T05:50:00Z\"}}]}");
        is(true, Timetable.merge(j.raw.getJSONArray("legs").getJSONObject(0), trip));
        j = Timetable.journey(new JSONObject(j.raw.toString()));
        is(key, j.key()); is(9, j.delay()); is("11", j.first().track); is(14, j.first().arrDelay()); is("S8", j.lost(start).line); is(true, j.missed(0));
        is(false, Timetable.merge(j.raw.getJSONArray("legs").getJSONObject(2), trip));
        System.out.println("OK");
    }
}
