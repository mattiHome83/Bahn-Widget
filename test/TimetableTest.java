package de.dticket.bahn;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import org.json.JSONArray;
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
        // Blättern: um 06:15 ist 06:19 die nächste, davor liegen vier Abfahrten.
        long six = Timetable.time("2026-12-16T05:15:00Z");
        is(4, Timetable.start(l, "", six)); is(1, Timetable.start(l, l.get(1).key(), six)); is(4, Timetable.start(l, "weg", six));
        is(9, Timetable.start(l, "", six + 24 * 3600000L)); is(0, Timetable.start(l, "", six - 3600000L));
        // Seiten überlappen: jede Fahrt einmal, in zeitlicher Folge. Gepackt bleibt alles Nötige erhalten.
        List<Timetable.Journey> both = Timetable.join(l.subList(3, 9), l.subList(0, 5)), packed = Timetable.journeys(Timetable.pack(both));
        is(9, both.size()); is(9, packed.size());
        for (int i = 0; i < 9; i++) { is(l.get(i).key(), packed.get(i).key()); is(l.get(i).arrival(), packed.get(i).arrival()); is(l.get(i).meta(), packed.get(i).meta()); }
        is("06:15", Timetable.when(six, six)); is("Do 06:15", Timetable.when(six + 24 * 3600000L, six));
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
        is("an Düsseldorf Hbf", j.step(start + 40 * min).text); is(true, j.step(start + 60 * min).done); is(-1, j.risk(start)); is(9, j.transfer(0)); is(true, j.snug(0)); is(-1, j.risk(start + 40 * min));
        // Neuer Stand der S11: 14 Minuten später in Neuss, anderes Gleis in Köln. Der Anschluss 06:28 ist weg.
        JSONObject trip = new JSONObject("{\"legs\":[{\"realTime\":true,\"from\":{\"name\":\"Bergisch Gladbach\",\"scheduledDeparture\":\"2026-12-16T04:20:00Z\",\"departure\":\"2026-12-16T04:20:00Z\"},\"intermediateStops\":[{\"name\":\"Köln Hbf\",\"track\":\"11\",\"scheduledArrival\":\"2026-12-16T04:50:00Z\",\"arrival\":\"2026-12-16T04:58:00Z\",\"scheduledDeparture\":\"2026-12-16T04:51:00Z\",\"departure\":\"2026-12-16T05:00:00Z\"},{\"name\":\"Neuss Hbf\",\"scheduledArrival\":\"2026-12-16T05:17:00Z\",\"arrival\":\"2026-12-16T05:31:00Z\"}],\"to\":{\"name\":\"Düsseldorf Flughafen\",\"scheduledArrival\":\"2026-12-16T05:50:00Z\",\"arrival\":\"2026-12-16T05:50:00Z\"}}]}");
        is(true, Timetable.merge(j.raw.getJSONArray("legs").getJSONObject(0), trip));
        j = Timetable.journey(new JSONObject(j.raw.toString()));
        is(key, j.key()); is(9, j.delay()); is("11", j.first().track); is(14, j.first().arrDelay()); is(true, j.missed(0)); is(true, j.tight(0)); is("Anschluss S8 nicht erreichbar", j.warning(start));
        // Umstieg: 4 Minuten rot, 5 bis 10 gelb, ab 11 grün.
        JSONArray two = j.raw.getJSONArray("legs");
        two.getJSONObject(0).put("endTime", "2026-12-16T05:26:00Z"); Timetable.Journey k = Timetable.journey(j.raw);
        is(true, k.tight(0)); is("Umstieg zu S8 nur 2 min", k.warning(start));
        for (int wait = 4; wait <= 11; wait++) {
            two.getJSONObject(0).put("startTime", "2026-12-16T04:51:00Z").put("endTime", Timetable.iso(Timetable.time("2026-12-16T05:28:00Z") - wait * min)).put("scheduledEndTime", Timetable.iso(Timetable.time("2026-12-16T05:28:00Z") - wait * min));
            k = Timetable.journey(j.raw); is(wait < 5, k.tight(0)); is(wait >= 5 && wait <= 10, k.snug(0)); is(wait >= 5, k.warning(start) == null);
        }
        two.getJSONObject(0).put("startTime", "2026-12-16T05:00:00Z").put("scheduledEndTime", "2026-12-16T05:17:00Z");
        is(5, l.get(0).delay());
        two.getJSONObject(0).put("endTime", "2026-12-16T05:31:00Z");
        is(false, Timetable.merge(j.raw.getJSONArray("legs").getJSONObject(2), trip));
        // München: Regionalzug bis Hbf, weiter mit U5 oder Bus.
        String reg = "{\"mode\":\"REGIONAL_RAIL\",\"displayName\":\"RE9\",\"realTime\":true,\"scheduledStartTime\":\"2026-12-16T06:00:00Z\",\"startTime\":\"2026-12-16T06:00:00Z\",\"scheduledEndTime\":\"2026-12-16T06:40:00Z\",\"endTime\":\"2026-12-16T06:47:00Z\",\"from\":{\"name\":\"Augsburg Hbf\",\"track\":\"4\"},\"to\":{\"name\":\"München Hauptbahnhof\",\"lat\":48.14,\"lon\":11.56}}";
        String sub = reg.replace("REGIONAL_RAIL", "SUBWAY").replace("RE9", "U5").replace("T06:40", "T07:02").replace("T06:47", "T07:02").replace("T06:00", "T06:52").replace("München Hauptbahnhof", "Odeonsplatz").replace("Augsburg Hbf", "Hauptbahnhof").replace(",\"track\":\"4\"", "");
        Timetable.Journey m = Timetable.journey(new JSONObject("{\"legs\":[" + reg + "," + sub + "]}"));
        is("RE9 · Gl. 4 → U5", m.chain()); is("München Hbf", m.hub().to); is(Timetable.time("2026-12-16T06:47:00Z"), m.hub().arrReal); is(11.56, m.hub().toLon);
        long six0 = Timetable.time("2026-12-16T06:00:00Z");
        is("RE9 → U5", m.lines()); is("an 08:02", m.goal(m.step(six0 - min), six0 - min)); is("Ziel 08:02", m.goal(m.step(six0 + 20 * min), six0 + 20 * min)); is("", m.goal(m.step(six0 + 55 * min), six0 + 55 * min));
        is("an 06:01 +4", l.get(0).goal(l.get(0).step(0), 0)); is("RE5", l.get(0).lines());
        is(true, Timetable.journey(new JSONObject("{\"legs\":[" + sub + "]}")).hub() == null);
        is("Bus 100", Timetable.journey(new JSONObject("{\"legs\":[" + sub.replace("SUBWAY", "BUS").replace("U5", "100") + "]}")).first().line);
        is("2026-12-16T06:47:00Z", Timetable.iso(m.hub().arrReal));
        s = Timetable.nearFirst(Timetable.stations("[{\"type\":\"STOP\",\"id\":\"k\",\"name\":\"Marienplatz\",\"lat\":50,\"lon\":8,\"modes\":[\"REGIONAL_RAIL\"]},{\"type\":\"STOP\",\"id\":\"m\",\"name\":\"Marienplatz\",\"lat\":48.137,\"lon\":11.575,\"modes\":[\"SUBWAY\",\"SUBURBAN\",\"BUS\"]}]"));
        is("m", s.get(0).id); is("U-Bahn, S-Bahn, Bus", s.get(0).modes);
        is("", db.find("Odeonsplatz", 48.1425, 11.5775, false).id);
        // DB-Teilen: gleiche Soll-Zeiten finden, auch wenn die DB sie an anderer Stelle nennt.
        Timetable.Journey re = l.get(0);
        JSONArray dbv = new JSONArray("[{\"ctxRecon\":\"falsch\",\"verbindungsAbschnitte\":[{\"verkehrsmittel\":{\"typ\":\"PUBLICTRANSPORT\"},\"abfahrtsZeitpunkt\":\"2026-12-16T05:19:00\",\"ankunftsZeitpunkt\":\"2026-12-16T05:45:00\"}]},"
            + "{\"ctxRecon\":\"richtig\",\"verbindungsAbschnitte\":[{\"verkehrsmittel\":{\"typ\":\"WALK\"}},{\"verkehrsmittel\":{\"typ\":\"PUBLICTRANSPORT\"},\"halte\":[{\"abfahrt\":{\"sollzeit\":\"2026-12-16T05:31:00\"}},{\"ankunft\":{\"sollzeit\":\"2026-12-16T06:01:00\"}}]}]}]");
        is("richtig", DbShare.match(dbv, re)); is("2026-12-16T05:31:00", DbShare.local(re.plan)); is("+01:00", DbShare.offset(re.plan)); is("+02:00", DbShare.offset(Timetable.time("2026-07-01T10:00:00Z")));
        is("falsch", DbShare.match(new JSONArray("[" + dbv.getJSONObject(0).toString().replace("05:19", "05:33").replace("05:45", "06:01") + "]"), re));
        System.out.println("OK");
    }
}
