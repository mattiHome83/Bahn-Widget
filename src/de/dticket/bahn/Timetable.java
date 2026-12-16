package de.dticket.bahn;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Fahrplandaten von Transitous (MOTIS-API), gefiltert auf Nahverkehr. Ohne Android-Klassen, damit testbar. */
final class Timetable {
    static final String API = "https://api.transitous.org/api/";
    private static final String MODES = "REGIONAL_RAIL,SUBURBAN,SUBWAY,TRAM,BUS";
    private static final Set<String> LOCAL = new HashSet<String>(Arrays.asList("REGIONAL_RAIL", "REGIONAL_FAST_RAIL", "SUBURBAN", "SUBWAY", "TRAM", "BUS"));
    private static final Set<String> TRAINS = new HashSet<String>(Arrays.asList("REGIONAL_RAIL", "REGIONAL_FAST_RAIL", "SUBURBAN"));
    /** Zweite Sicherung, falls ein Fernzug in den Daten als Regionalzug geführt wird. */
    private static final Pattern FAR = Pattern.compile("^(ICE|ECE|IC|EC|RJX?|NJ|EN|FLX|TGV|EST|WB|ES|D)\\s?\\d*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern FAR_FIRM = Pattern.compile("flix|fernverkehr|westbahn|eurostar", Pattern.CASE_INSENSITIVE);

    static final class Station {
        final String id, name, area, modes;
        final boolean rail;
        final double lat, lon;
        Station(String id, String name, String area, String modes, boolean rail, double lat, double lon) {
            this.id = id; this.name = name; this.area = area; this.modes = modes; this.rail = rail; this.lat = lat; this.lon = lon;
        }
    }

    /** Eine Fahrt ohne Umstieg. */
    static final class Leg {
        long dep, depReal, arr, arrReal;
        String line, from, to, track, arrTrack, tripId, mode;
        double toLat, toLon;
        boolean live, cancelled;
        int depDelay() { return delay(dep, depReal); }
        int arrDelay() { return delay(arr, arrReal); }
        String lineTrack() { return line + (track.isEmpty() ? "" : " · Gl. " + track); }
    }

    /** Was als Nächstes ansteht: Abfahrt, Ankunft zum Umsteigen oder Ankunft am Ziel. */
    static final class Step {
        long plan, real;
        String text;
        boolean live, cancelled, done;
        int delay() { return Timetable.delay(plan, real); }
    }

    static final String HUB = "München Hbf";
    static final double HUB_LAT = 48.140232, HUB_LON = 11.558335;
    static final int NONE = 0, GOOD = 1, SLOW = 2, BAD = 3;

    static final class Journey {
        final List<Leg> legs = new ArrayList<Leg>();
        JSONObject raw;
        long plan, real, arrPlan, arrReal;
        int changes;
        boolean live, cancelled;
        double fromLat, fromLon, toLat, toLon;

        int delay() { return Timetable.delay(plan, real); }
        int arrDelay() { return Timetable.delay(arrPlan, arrReal); }
        Leg first() { return legs.get(0); }
        Leg last() { return legs.get(legs.size() - 1); }
        String meta() { return first().lineTrack() + (changes > 0 ? " · " + changes + "× um" : ""); }
        /** Ankunft am Ziel fürs Widget. Unterwegs heißt sie "Ziel", weil links schon die nächste Ankunft steht. Leer, wenn das dieselbe ist. */
        String goal(Step s, long now) {
            if (now <= real + 30000 || s.plan != arrPlan) return now > real + 30000 ? arrival().replaceFirst("^an", "Ziel") : arrival();
            return "";
        }

        /** Nur die Linien, für schmale Widgets: "RE5 → U5". */
        String lines() { return chain().replaceFirst(" · Gl\\. [^ ]+", ""); }

        String arrival() { return "an " + clock(arrPlan) + (arrDelay() > 0 ? " +" + arrDelay() : ""); }

        /** Alle Linien in Folge, für den Stadtverkehr: "RE5 · Gl. 18 → U5". */
        String chain() {
            StringBuilder s = new StringBuilder(first().lineTrack());
            for (int i = 1; i < legs.size(); i++) s.append(" → ").append(legs.get(i).line);
            return s.toString();
        }

        /** Wo die Reise vom Zug in den Stadtverkehr wechselt: Ankunft des letzten Regionalzugs vor dem Ziel. null, wenn es das nicht gibt. */
        Leg hub() {
            for (int i = legs.size() - 2; i >= 0; i--) if (legs.get(i).mode.startsWith("REGIONAL")) return legs.get(i);
            return null;
        }

        /** Bleibt bei neuen Verspätungen gleich, denn nur Planzeiten und Linien gehen ein. */
        String key() {
            StringBuilder k = new StringBuilder();
            for (Leg l : legs) k.append(l.line).append('@').append(l.dep / 60000).append(';');
            return k.toString();
        }

        /** Nach heutigem Stand fährt der Anschluss nach Fahrt i vor der Ankunft ab. */
        boolean missed(int i) { return i + 1 < legs.size() && legs.get(i).arrReal > legs.get(i + 1).depReal; }

        /** Umstiegszeit nach Fahrt i in ganzen Minuten, nach jetzigem Stand. */
        int transfer(int i) { return (int) Math.floor((legs.get(i + 1).depReal - legs.get(i).arrReal) / 60000.0); }

        boolean tight(int i) { return transfer(i) < 5; }

        /** 5 bis 10 Minuten: machbar, aber ohne viel Reserve. */
        boolean snug(int i) { return !tight(i) && transfer(i) <= 10; }

        /** Der nächste noch offene Umstieg mit weniger als 5 Minuten, sonst -1. */
        int risk(long now) {
            for (int i = 0; i + 1 < legs.size(); i++) if (legs.get(i + 1).depReal > now && tight(i)) return i;
            return -1;
        }

        /** Farbe des Balkens: BAD bei Umstieg unter 5 Minuten oder Ausfall, SLOW bei Umstieg von 5 bis 10 Minuten oder über 5 Minuten Verspätung, GOOD sonst, NONE ohne Echtzeitdaten. */
        int tone(long now) {
            if (cancelled || risk(now) >= 0) return BAD;
            for (int i = 0; i + 1 < legs.size(); i++) if (legs.get(i + 1).depReal > now && snug(i)) return SLOW;
            boolean known = false;
            int late = 0;
            for (Leg l : legs) {
                if (l.arrReal <= now && l != last()) continue;
                known |= l.live;
                late = Math.max(late, Math.max(l.depReal > now ? l.depDelay() : 0, l.arrDelay()));
            }
            return late > 5 ? SLOW : known ? GOOD : NONE;
        }

        /** Kurzer Hinweis auf einen gefährdeten Anschluss, sonst null. */
        String warning(long now) {
            int i = risk(now);
            if (i < 0) return null;
            String line = legs.get(i + 1).line;
            return missed(i) ? "Anschluss " + line + " nicht erreichbar" : "Umstieg zu " + line + " nur " + transfer(i) + " min";
        }

        Step step(long now) {
            Step s = new Step();
            for (int i = 0; i < legs.size(); i++) {
                Leg l = legs.get(i);
                s.live = l.live;
                s.cancelled = l.cancelled;
                if (now < l.depReal + 30000) {
                    s.plan = l.dep; s.real = l.depReal;
                    s.text = i == 0 ? meta() : "ab " + l.from + " · " + l.lineTrack();
                    return s;
                }
                if (now < l.arrReal) {
                    s.plan = l.arr; s.real = l.arrReal;
                    s.text = "an " + l.to + (i + 1 < legs.size() ? " · dann " + legs.get(i + 1).lineTrack() : l.arrTrack.isEmpty() ? "" : " · Gl. " + l.arrTrack);
                    return s;
                }
            }
            s.plan = arrPlan; s.real = arrReal; s.text = "Angekommen in " + last().to; s.done = true;
            return s;
        }
    }

    static int delay(long plan, long real) { return (int) Math.max(0, Math.round((real - plan) / 60000.0)); }

    static String clock(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.GERMANY);
        f.setTimeZone(TimeZone.getTimeZone("Europe/Berlin"));
        return f.format(new Date(ms));
    }

    /** Suche auf bahn.de mit Bahnhofsnummern, aufgebaut wie ein dort geteilter Link. Der DB Navigator nimmt solche Links an. */
    static String dbLink(DbStations db, Journey j) {
        DbStations.Entry a = db.find(j.first().from, j.fromLat, j.fromLon, TRAINS.contains(j.first().mode)), z = db.find(j.last().to, j.toLat, j.toLon, TRAINS.contains(j.last().mode));
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("Europe/Berlin"));
        return "https://www.bahn.de/buchung/fahrplan/suche#sts=true&so=" + part(a.name) + "&zo=" + part(z.name) + "&kl=2&r=13:16:KLASSENLOS:1&soid=" + part(a.lid()) + "&zoid=" + part(z.lid())
                + "&sot=ST&zot=ST" + (a.id.isEmpty() || z.id.isEmpty() ? "" : "&soei=" + a.id + "&zoei=" + z.id)
                + "&hd=" + f.format(new Date(j.plan)) + "&hza=D&hz=%5B%5D&ar=false&s=true&d=false&vm=00,01,02,03,04,05,06,07,08,09&fm=false&bp=false&dlt=true&nfv=false&dltv=true";
    }

    private static String part(String s) {
        try { return enc(s).replace("+", "%20"); } catch (IOException e) { throw new IllegalStateException(e); }
    }

    /** Der aktuelle Stand einer einzelnen Zugfahrt. */
    static String trip(String tripId, String contact) throws IOException { return get("v6/trip?detailedLegs=false&language=de&tripId=" + enc(tripId), contact); }

    static List<Station> search(String text, String contact) throws IOException, JSONException {
        return stations(get("v1/geocode?type=STOP&language=de&text=" + enc(text), contact));
    }

    /** Haltestellen rund um München, die im Umkreis von 50 km zuerst. */
    static List<Station> searchCity(String text, String contact) throws IOException, JSONException {
        return nearFirst(stations(get("v1/geocode?type=STOP&language=de&placeBias=5&place=" + enc(HUB_LAT + "," + HUB_LON) + "&text=" + enc(text), contact)));
    }

    static List<Station> nearFirst(List<Station> all) {
        List<Station> near = new ArrayList<Station>(), far = new ArrayList<Station>();
        for (Station s : all) (meters(s.lat, s.lon, HUB_LAT, HUB_LON) < 50000 ? near : far).add(s);
        near.addAll(far);
        return near;
    }

    static double meters(double lat, double lon, double lat2, double lon2) {
        double y = (lat - lat2) * 111320, x = (lon - lon2) * 111320 * Math.cos(Math.toRadians(lat));
        return Math.sqrt(x * x + y * y);
    }

    /** cursor leer: ab jetzt. Sonst die Seite davor oder danach, dabei bleiben alle anderen Angaben gleich. */
    static String plan(String from, String to, long at, String cursor, String contact) throws IOException {
        return get("v6/plan?fromPlace=" + enc(from) + "&toPlace=" + enc(to) + "&transitModes=" + MODES
                + "&numItineraries=12&maxItineraries=14&detailedLegs=false&language=de" + (at == 0 ? "" : "&time=" + enc(iso(at))) + (cursor.isEmpty() ? "" : "&pageCursor=" + enc(cursor)), contact);
    }

    static List<Station> stations(String json) throws JSONException {
        JSONArray list = new JSONArray(json);
        List<Station> rail = new ArrayList<Station>(), other = new ArrayList<Station>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject s = list.getJSONObject(i);
            if (!"STOP".equals(s.optString("type")) || !"DE".equals(s.optString("country", "DE"))) continue;
            JSONArray modes = s.optJSONArray("modes"), areas = s.optJSONArray("areas");
            boolean train = false;
            Set<String> kinds = new LinkedHashSet<String>();
            for (int m = 0; modes != null && m < modes.length(); m++) {
                String mode = modes.optString(m);
                train |= TRAINS.contains(mode);
                if (mode.startsWith("REGIONAL")) kinds.add("Regio");
                else if (mode.equals("SUBURBAN")) kinds.add("S-Bahn");
                else if (mode.equals("SUBWAY")) kinds.add("U-Bahn");
                else if (mode.equals("TRAM")) kinds.add("Tram");
                else if (mode.equals("BUS")) kinds.add("Bus");
            }
            String area = "";
            for (int a = 0; areas != null && a < areas.length(); a++)
                if (areas.getJSONObject(a).optBoolean("default")) area = areas.getJSONObject(a).optString("name");
            (train ? rail : other).add(new Station(s.getString("id"), s.getString("name").replace("Hauptbahnhof", "Hbf"), area, kinds.toString().replaceAll("[\\[\\]]", ""), train, s.optDouble("lat", 0), s.optDouble("lon", 0)));
        }
        rail.addAll(other);
        return rail;
    }

    /** Führt Seiten zusammen. Jede Fahrt kommt einmal vor, der zuerst genannte Stand gilt. */
    static List<Journey> join(List<Journey> newer, List<Journey> older) {
        Map<String, Journey> all = new LinkedHashMap<String, Journey>();
        for (Journey j : newer) if (!all.containsKey(j.key())) all.put(j.key(), j);
        for (Journey j : older) if (!all.containsKey(j.key())) all.put(j.key(), j);
        List<Journey> out = new ArrayList<Journey>(all.values());
        sort(out);
        return out;
    }

    /** Wo die Anzeige beginnt: bei der geblätterten Fahrt, sonst bei der nächsten Abfahrt. Am Ende der Liste deren Länge. */
    static int start(List<Journey> list, String key, long now) {
        for (int i = 0; i < list.size(); i++) if (list.get(i).key().equals(key)) return i;
        int i = 0;
        while (i < list.size() && list.get(i).real + 30000 <= now) i++;
        return i;
    }

    /** Nur was die App braucht, damit auch viele geblätterte Seiten klein bleiben. */
    static String pack(List<Journey> list) throws JSONException {
        JSONArray all = new JSONArray();
        for (Journey j : list) {
            JSONArray legs = j.raw.getJSONArray("legs"), slim = new JSONArray();
            for (int i = 0; i < legs.length(); i++) {
                JSONObject l = legs.getJSONObject(i);
                if ("WALK".equals(l.optString("mode"))) continue;
                JSONObject s = copy(l, "mode", "displayName", "routeShortName", "tripShortName", "agencyName", "tripId", "realTime", "cancelled", "startTime", "endTime", "scheduledStartTime", "scheduledEndTime");
                for (String end : new String[] {"from", "to"}) s.put(end, copy(l.getJSONObject(end), "name", "stopId", "lat", "lon", "track", "cancelled"));
                slim.put(s);
            }
            all.put(new JSONObject().put("legs", slim));
        }
        return new JSONObject().put("itineraries", all).toString();
    }

    private static JSONObject copy(JSONObject from, String... keys) throws JSONException {
        JSONObject out = new JSONObject();
        for (String k : keys) if (from.has(k)) out.put(k, from.get(k));
        return out;
    }

    /** Uhrzeit, an anderen Tagen mit Wochentag davor. */
    static String when(long ms, long now) {
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.GERMANY), name = new SimpleDateFormat("EE", Locale.GERMANY);
        day.setTimeZone(TimeZone.getTimeZone("Europe/Berlin"));
        name.setTimeZone(TimeZone.getTimeZone("Europe/Berlin"));
        return (day.format(new Date(ms)).equals(day.format(new Date(now))) ? "" : name.format(new Date(ms)).replace(".", "") + " ") + clock(ms);
    }

    private static void sort(List<Journey> list) {
        Collections.sort(list, new Comparator<Journey>() {
            @Override public int compare(Journey a, Journey b) { return Long.compare(a.real, b.real); }
        });
    }

    static List<Journey> journeys(String json) throws JSONException {
        JSONArray list = new JSONObject(json).getJSONArray("itineraries");
        List<Journey> out = new ArrayList<Journey>();
        for (int i = 0; i < list.length(); i++) {
            Journey j = journey(list.getJSONObject(i));
            if (j != null) out.add(j);
        }
        sort(out);
        return out;
    }

    /** null, wenn ein Abschnitt nicht zum Nahverkehr gehört oder gar kein Zug oder Bus fährt. */
    static Journey journey(JSONObject it) throws JSONException {
        JSONArray legs = it.getJSONArray("legs");
        Journey j = new Journey();
        j.raw = it;
        for (int i = 0; i < legs.length(); i++) {
            JSONObject l = legs.getJSONObject(i);
            if ("WALK".equals(l.optString("mode"))) continue;
            if (!allowed(l)) return null;
            JSONObject from = l.getJSONObject("from"), to = l.getJSONObject("to");
            Leg g = new Leg();
            g.dep = time(l.getString("scheduledStartTime"));
            g.depReal = time(l.getString("startTime"));
            g.arr = time(l.getString("scheduledEndTime"));
            g.arrReal = time(l.getString("endTime"));
            g.line = "Zug";
            for (String key : new String[] {"tripShortName", "routeShortName", "displayName"}) if (!l.optString(key).isEmpty()) g.line = l.optString(key);
            g.from = from.optString("name").replace("Hauptbahnhof", "Hbf");
            g.to = to.optString("name").replace("Hauptbahnhof", "Hbf");
            g.track = from.optString("track").split(" ")[0];
            g.arrTrack = to.optString("track").split(" ")[0];
            g.tripId = l.optString("tripId");
            g.mode = l.optString("mode");
            // Bus und Tram heißen in den Daten oft nur "100" oder "19".
            if (g.line.matches("\\d.*") && (g.mode.equals("BUS") || g.mode.equals("TRAM"))) g.line = (g.mode.equals("BUS") ? "Bus " : "Tram ") + g.line;
            g.toLat = to.optDouble("lat", 0); g.toLon = to.optDouble("lon", 0);
            g.live = l.optBoolean("realTime");
            g.cancelled = l.optBoolean("cancelled") || from.optBoolean("cancelled") || to.optBoolean("cancelled");
            if (j.legs.isEmpty()) { j.fromLat = from.optDouble("lat", 0); j.fromLon = from.optDouble("lon", 0); }
            j.toLat = to.optDouble("lat", 0); j.toLon = to.optDouble("lon", 0);
            j.legs.add(g);
            j.cancelled |= g.cancelled;
        }
        if (j.legs.isEmpty()) return null;
        j.plan = j.first().dep; j.real = j.first().depReal; j.live = j.first().live;
        j.arrPlan = j.last().arr; j.arrReal = j.last().arrReal;
        j.changes = j.legs.size() - 1;
        return j;
    }

    /** Überträgt Verspätung, Gleis und Ausfall aus der Zugfahrt in den Abschnitt. false, wenn die Halte nicht zu finden sind. */
    static boolean merge(JSONObject leg, JSONObject trip) throws JSONException {
        JSONArray parts = trip.getJSONArray("legs");
        long dep = time(leg.getString("scheduledStartTime")), arr = time(leg.getString("scheduledEndTime"));
        JSONObject from = leg.getJSONObject("from"), to = leg.getJSONObject("to"), a = null, z = null;
        boolean live = false, off = false;
        for (int p = 0; p < parts.length(); p++) {
            JSONObject part = parts.getJSONObject(p);
            live |= part.optBoolean("realTime");
            off |= part.optBoolean("cancelled");
            List<JSONObject> stops = new ArrayList<JSONObject>();
            stops.add(part.getJSONObject("from"));
            JSONArray mid = part.optJSONArray("intermediateStops");
            for (int i = 0; mid != null && i < mid.length(); i++) stops.add(mid.getJSONObject(i));
            stops.add(part.getJSONObject("to"));
            for (JSONObject s : stops) {
                if (a == null && same(s, from, "scheduledDeparture", dep)) a = s;
                else if (a != null && z == null && same(s, to, "scheduledArrival", arr)) z = s;
            }
        }
        if (a == null || z == null) return false;
        leg.put("startTime", a.optString("departure", leg.getString("scheduledStartTime")));
        leg.put("endTime", z.optString("arrival", leg.getString("scheduledEndTime")));
        if (!a.optString("track").isEmpty()) from.put("track", a.getString("track"));
        if (!z.optString("track").isEmpty()) to.put("track", z.getString("track"));
        leg.put("realTime", live).put("cancelled", off || a.optBoolean("cancelled") || z.optBoolean("cancelled"));
        return true;
    }

    /** Derselbe Halt: gleiche Planzeit und gleiche Nummer oder gleicher Name. Nach einem Gleiswechsel kann die Nummer anders sein. */
    private static boolean same(JSONObject stop, JSONObject wanted, String key, long at) throws JSONException {
        if (stop.optString(key).isEmpty() || time(stop.getString(key)) != at) return false;
        return (!stop.optString("stopId").isEmpty() && stop.optString("stopId").equals(wanted.optString("stopId"))) || stop.optString("name").equals(wanted.optString("name"));
    }

    static boolean allowed(JSONObject leg) {
        String mode = leg.optString("mode");
        if (!LOCAL.contains(mode) || FAR_FIRM.matcher(leg.optString("agencyName")).find()) return false;
        if (TRAINS.contains(mode))
            for (String key : new String[] {"displayName", "routeShortName", "tripShortName"})
                if (FAR.matcher(leg.optString(key).trim()).matches()) return false;
        return true;
    }

    static String iso(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }

    static long time(String iso) throws JSONException {
        for (String p : new String[] {"yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mmX", "yyyy-MM-dd'T'HH:mm:ssXXX"})
            try { return new SimpleDateFormat(p, Locale.ROOT).parse(iso).getTime(); } catch (ParseException ignored) { }
        throw new JSONException("Zeit nicht lesbar: " + iso);
    }

    private static String enc(String s) throws IOException { return URLEncoder.encode(s, "UTF-8"); }

    private static String get(String path, String contact) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(API + path).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(20000);
        // Transitous verlangt Name, Version und Kontakt in jeder Anfrage.
        c.setRequestProperty("User-Agent", "BahnMitDTicket/1.9 (" + contact.replaceAll("[^\\x21-\\x7E]", "") + ")");
        c.setRequestProperty("Accept", "application/json");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("Server meldet Fehler " + code);
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) {
                out.write(b, 0, n);
                if (out.size() > 8 << 20) throw new IOException("Antwort zu groß");
            }
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }
}
