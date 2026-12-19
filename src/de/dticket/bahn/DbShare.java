package de.dticket.bahn;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Teilen-Link der DB für genau eine Verbindung: dieselbe Fahrt bei der DB suchen und dafür eine "vbid" ausstellen lassen.
 * Den Link https://www.bahn.de/buchung/start?vbid=... öffnet der DB Navigator mit dieser Verbindung.
 * Die Adressen sind die, die bahn.de und der DB Navigator selbst nutzen. Die DB dokumentiert sie nicht, sie können sich ändern.
 * Jeder Fehler ergibt null, dann nimmt die App den nächsten Weg.
 */
final class DbShare {
    private static final String WEB = "https://www.bahn.de/web/api", MOB = "https://app.services-bahn.de/mob";
    private static final String TEILEN = "application/x.db.vendo.mob.verbindungteilen.v1+json";
    private static final TimeZone BERLIN = TimeZone.getTimeZone("Europe/Berlin");

    static String link(Timetable.Journey j) {
        try {
            JSONObject a = stop(j.first().from, j.fromLat, j.fromLon, j.first().mode), z = stop(j.last().to, j.toLat, j.toLon, j.last().mode);
            if (a == null || z == null) return null;
            JSONObject ask = new JSONObject().put("abfahrtsHalt", a.getString("id")).put("ankunftsHalt", z.getString("id")).put("anfrageZeitpunkt", local(j.plan))
                    .put("ankunftSuche", "ABFAHRT").put("klasse", "KLASSE_2")
                    .put("produktgattungen", new JSONArray("[\"ICE\",\"EC_IC\",\"IR\",\"REGIONAL\",\"SBAHN\",\"BUS\",\"SCHIFF\",\"UBAHN\",\"TRAM\",\"ANRUFPFLICHTIG\"]"))
                    .put("reisende", new JSONArray("[{\"typ\":\"ERWACHSENER\",\"ermaessigungen\":[{\"art\":\"KEINE_ERMAESSIGUNG\",\"klasse\":\"KLASSENLOS\"}],\"alter\":[],\"anzahl\":1}]"))
                    .put("schnelleVerbindungen", true).put("sitzplatzOnly", false).put("bikeCarriage", false).put("reservierungsKontingenteVorhanden", false);
            JSONArray found = new JSONObject(call(WEB + "/angebote/fahrplan", "POST", "application/json", ask.toString())).optJSONArray("verbindungen");
            String ctx = match(found, j);
            if (ctx == null) return null;
            JSONObject share = new JSONObject().put("GH", ctx).put("HD", local(j.plan) + offset(j.plan)).put("SO", a.optString("name", j.first().from)).put("ZO", z.optString("name", j.last().to));
            String vbid = new JSONObject(call(MOB + "/angebote/verbindung/teilen", "POST", TEILEN, share.toString())).optString("vbid");
            return vbid.isEmpty() ? null : "https://www.bahn.de/buchung/start?vbid=" + URLEncoder.encode(vbid, "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    /** Der DB-Halt an diesen Koordinaten, möglichst mit dem passenden Verkehrsmittel. Sonst der erste Treffer zum Namen. */
    private static JSONObject stop(String name, double lat, double lon, String mode) throws IOException, JSONException {
        String want = mode.startsWith("REGIONAL") ? "REGIONAL" : mode.equals("SUBURBAN") ? "SBAHN" : mode.equals("SUBWAY") ? "UBAHN" : mode.equals("TRAM") ? "TRAM" : mode.equals("BUS") ? "BUS" : "";
        if (lat != 0 || lon != 0) {
            try {
                JSONArray near = new JSONArray(call(WEB + "/reiseloesung/orte/nearby?lat=" + lat + "&long=" + lon + "&radius=600&maxNo=10", "GET", null, null));
                JSONObject best = null, fit = null;
                double bestM = 601, fitM = 601;
                for (int i = 0; i < near.length(); i++) {
                    JSONObject s = near.getJSONObject(i);
                    if (!"ST".equals(s.optString("type")) || s.optString("id").isEmpty()) continue;
                    double m = Timetable.meters(lat, lon, s.optDouble("lat", 0), s.optDouble("lon", 0));
                    if (m < bestM) { bestM = m; best = s; }
                    JSONArray products = s.optJSONArray("products");
                    boolean has = false;
                    for (int p = 0; products != null && p < products.length(); p++) has |= want.equals(products.optString(p));
                    if (has && m < fitM) { fitM = m; fit = s; }
                }
                if (fit != null || best != null) return fit != null ? fit : best;
            } catch (IOException | JSONException ignored) { }
        }
        JSONArray named = new JSONArray(call(WEB + "/reiseloesung/orte?suchbegriff=" + URLEncoder.encode(name, "UTF-8") + "&typ=ALL&limit=1", "GET", null, null));
        return named.length() > 0 && !named.getJSONObject(0).optString("id").isEmpty() ? named.getJSONObject(0) : null;
    }

    /** Die Verbindung mit gleicher Soll-Abfahrt und Soll-Ankunft. Bis 5 Minuten Versatz an einem Ende, wenn das andere genau passt. */
    static String match(JSONArray found, Timetable.Journey j) throws JSONException {
        String best = null;
        long score = Long.MAX_VALUE;
        for (int i = 0; found != null && i < found.length(); i++) {
            JSONObject v = found.getJSONObject(i);
            JSONArray parts = v.optJSONArray("verbindungsAbschnitte");
            JSONObject first = null, last = null;
            int rides = 0;
            for (int k = 0; parts != null && k < parts.length(); k++) {
                JSONObject p = parts.getJSONObject(k);
                JSONObject means = p.optJSONObject("verkehrsmittel");
                if (means != null && !"PUBLICTRANSPORT".equals(means.optString("typ"))) continue;
                if (first == null) first = p;
                last = p;
                rides++;
            }
            if (first == null || v.optString("ctxRecon").isEmpty()) continue;
            long dep = time(first, true), arr = time(last, false);
            if (dep == 0) continue;
            long dDep = Math.abs(dep - j.plan) / 60000, dArr = arr == 0 ? 0 : Math.abs(arr - j.arrPlan) / 60000;
            if (dDep == 0 && dArr == 0) return v.getString("ctxRecon");
            if (rides != j.legs.size() || dDep > 5 || dArr > 5 || (dDep > 0 && dArr > 0)) continue;
            if (dDep + dArr < score) { score = dDep + dArr; best = v.getString("ctxRecon"); }
        }
        return best;
    }

    /** Soll-Zeit eines Abschnitts. Die DB nennt sie an mehreren Stellen, genommen wird die erste vorhandene. */
    private static long time(JSONObject part, boolean dep) {
        String key = dep ? "abfahrtsZeitpunkt" : "ankunftsZeitpunkt";
        JSONArray stops = part.optJSONArray("halte");
        JSONObject stop = stops == null || stops.length() == 0 ? null : stops.optJSONObject(dep ? 0 : stops.length() - 1);
        JSONObject inner = stop == null ? null : stop.optJSONObject(dep ? "abfahrt" : "ankunft");
        for (String s : new String[] {part.optString(key), stop == null ? "" : stop.optString(key), inner == null ? "" : inner.optString("sollzeit")})
            if (s.length() >= 16) {
                try {
                    SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ROOT);
                    f.setTimeZone(BERLIN);
                    return f.parse(s.substring(0, 16)).getTime();
                } catch (ParseException ignored) { }
            }
        return 0;
    }

    static String local(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
        f.setTimeZone(BERLIN);
        return f.format(new Date(ms));
    }

    static String offset(long ms) {
        int min = BERLIN.getOffset(ms) / 60000;
        return String.format(Locale.ROOT, "%s%02d:%02d", min < 0 ? "-" : "+", Math.abs(min) / 60, Math.abs(min) % 60);
    }

    private static String call(String url, String method, String type, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        c.setRequestMethod(method);
        c.setRequestProperty("Accept", type == null ? "application/json" : type);
        c.setRequestProperty("Accept-Language", "de");
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", type);
            c.setRequestProperty("X-Correlation-ID", UUID.randomUUID() + "_" + UUID.randomUUID());
            try (OutputStream out = c.getOutputStream()) { out.write(body.getBytes("UTF-8")); }
        }
        try {
            if (c.getResponseCode() / 100 != 2) throw new IOException("DB meldet " + c.getResponseCode());
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) {
                out.write(b, 0, n);
                if (out.size() > 4 << 20) throw new IOException("Antwort zu groß");
            }
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }
}
