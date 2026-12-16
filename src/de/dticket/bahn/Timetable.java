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
import java.util.List;
import java.util.Locale;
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
        final String id, name, area;
        final boolean rail;
        Station(String id, String name, String area, boolean rail) { this.id = id; this.name = name; this.area = area; this.rail = rail; }
    }

    static final class Journey {
        long plan, real, arrPlan, arrReal;
        int changes;
        boolean live, cancelled;
        String line, track;
        int delay() { return (int) Math.max(0, Math.round((real - plan) / 60000.0)); }
        int arrDelay() { return (int) Math.max(0, Math.round((arrReal - arrPlan) / 60000.0)); }
        String meta() { return line + (track.isEmpty() ? "" : " · Gl. " + track) + (changes > 0 ? " · " + changes + "× um" : ""); }
        String arrival() { return "an " + clock(arrPlan) + (arrDelay() > 0 ? " +" + arrDelay() : ""); }
    }

    static String clock(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.GERMANY);
        f.setTimeZone(TimeZone.getTimeZone("Europe/Berlin"));
        return f.format(new Date(ms));
    }

    /** Suche auf bahn.de zur planmäßigen Abfahrt, nur D-Ticket-Verbindungen (dltv). Der DB Navigator nimmt solche Links an. */
    static String dbLink(String from, String to, long plan) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("Europe/Berlin"));
        try {
            return "https://www.bahn.de/buchung/fahrplan/suche#sts=true&so=" + enc(from).replace("+", "%20") + "&zo=" + enc(to).replace("+", "%20")
                    + "&kl=2&r=13:16:KLASSENLOS:1&hd=" + f.format(new Date(plan)) + "&hza=D&hz=%5B%5D&ar=false&s=false&d=false&vm=00,01,02,03,04,05,06,07,08,09&fm=false&bp=false&dlt=true&dltv=true";
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<Station> search(String text, String contact) throws IOException, JSONException {
        return stations(get("v1/geocode?type=STOP&language=de&text=" + enc(text), contact));
    }

    static String plan(String from, String to, String contact) throws IOException {
        return get("v6/plan?fromPlace=" + enc(from) + "&toPlace=" + enc(to) + "&transitModes=" + MODES
                + "&numItineraries=12&maxItineraries=14&detailedLegs=false&language=de", contact);
    }

    static List<Station> stations(String json) throws JSONException {
        JSONArray list = new JSONArray(json);
        List<Station> rail = new ArrayList<Station>(), other = new ArrayList<Station>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject s = list.getJSONObject(i);
            if (!"STOP".equals(s.optString("type")) || !"DE".equals(s.optString("country", "DE"))) continue;
            JSONArray modes = s.optJSONArray("modes"), areas = s.optJSONArray("areas");
            boolean train = false;
            for (int m = 0; modes != null && m < modes.length(); m++) train |= TRAINS.contains(modes.optString(m));
            String area = "";
            for (int a = 0; areas != null && a < areas.length(); a++)
                if (areas.getJSONObject(a).optBoolean("default")) area = areas.getJSONObject(a).optString("name");
            (train ? rail : other).add(new Station(s.getString("id"), s.getString("name").replace("Hauptbahnhof", "Hbf"), area, train));
        }
        rail.addAll(other);
        return rail;
    }

    static List<Journey> journeys(String json) throws JSONException {
        JSONArray list = new JSONObject(json).getJSONArray("itineraries");
        List<Journey> out = new ArrayList<Journey>();
        for (int i = 0; i < list.length(); i++) {
            Journey j = journey(list.getJSONObject(i));
            if (j != null) out.add(j);
        }
        Collections.sort(out, new Comparator<Journey>() {
            @Override public int compare(Journey a, Journey b) { return Long.compare(a.real, b.real); }
        });
        return out;
    }

    /** null, wenn ein Abschnitt nicht zum Nahverkehr gehört oder gar kein Zug oder Bus fährt. */
    private static Journey journey(JSONObject it) throws JSONException {
        JSONArray legs = it.getJSONArray("legs");
        JSONObject first = null, last = null;
        Journey j = new Journey();
        j.changes = -1;
        for (int i = 0; i < legs.length(); i++) {
            JSONObject l = legs.getJSONObject(i);
            if ("WALK".equals(l.optString("mode"))) continue;
            if (!allowed(l)) return null;
            if (first == null) first = l;
            last = l;
            j.changes++;
            j.cancelled |= l.optBoolean("cancelled");
        }
        if (first == null) return null;
        j.plan = time(first.getString("scheduledStartTime"));
        j.real = time(first.getString("startTime"));
        j.arrPlan = time(last.getString("scheduledEndTime"));
        j.arrReal = time(last.getString("endTime"));
        j.live = first.optBoolean("realTime");
        j.line = "Zug";
        for (String key : new String[] {"tripShortName", "routeShortName", "displayName"})
            if (!first.optString(key).isEmpty()) j.line = first.optString(key);
        JSONObject from = first.optJSONObject("from");
        j.track = from == null ? "" : from.optString("track").split(" ")[0];
        return j;
    }

    static boolean allowed(JSONObject leg) {
        String mode = leg.optString("mode");
        if (!LOCAL.contains(mode) || FAR_FIRM.matcher(leg.optString("agencyName")).find()) return false;
        if (TRAINS.contains(mode))
            for (String key : new String[] {"displayName", "routeShortName", "tripShortName"})
                if (FAR.matcher(leg.optString(key).trim()).matches()) return false;
        return true;
    }

    private static long time(String iso) throws JSONException {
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
        c.setRequestProperty("User-Agent", "BahnMitDTicket/1.2 (" + contact.replaceAll("[^\\x21-\\x7E]", "") + ")");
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
