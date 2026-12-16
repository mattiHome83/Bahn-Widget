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
        String u = Timetable.dbLink("Köln Hbf", "Frankfurt (Main) Süd", l.get(0).plan);
        System.out.println(u);
        is(true, u.startsWith("https://www.bahn.de/buchung/fahrplan/suche#sts=true&so=K%C3%B6ln%20Hbf&zo=Frankfurt%20%28Main%29%20S%C3%BCd&"));
        is(true, u.contains("&hd=2026-12-16T05:31:00&") && u.endsWith("&dltv=true"));
        System.out.println("OK");
    }
}
