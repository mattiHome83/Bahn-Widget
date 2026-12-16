package de.dticket.bahn;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Bahnhofsnummern der Deutschen Bahn (DB InfraGO, CC BY 4.0). Nur für den Link zum DB Navigator. */
final class DbStations {
    static final class Entry {
        final String id, name;
        final long lat, lon;
        Entry(String id, String name, long lat, long lon) { this.id = id; this.name = name; this.lat = lat; this.lon = lon; }
        String lid() { return "A=1@O=" + name + "@X=" + lon + "@Y=" + lat + "@U=80@" + (id.isEmpty() ? "" : "L=" + id + "@B=1@"); }
    }

    private final List<Entry> all = new ArrayList<Entry>();

    DbStations(InputStream in) throws IOException {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            for (String l; (l = r.readLine()) != null; ) {
                String[] p = l.split("\\|");
                if (p.length == 4) all.add(new Entry(p[0], p[1], Long.parseLong(p[2]), Long.parseLong(p[3])));
            }
        }
    }

    /** Gleicher Name im Umkreis von 2 km, sonst der nächste Bahnhof bis 500 m. Ohne Treffer bleiben Name und Koordinaten. */
    Entry find(String name, double lat, double lon) { return find(name, lat, lon, true); }

    /** nearest false: nur bei gleichem Namen, denn neben einer U-Bahn-Station liegt oft ein anderer Bahnhof. */
    Entry find(String name, double lat, double lon, boolean nearest) {
        Entry near = null;
        double best = 500;
        for (Entry e : all) {
            double y = (e.lat / 1e6 - lat) * 111320, x = (e.lon / 1e6 - lon) * 111320 * Math.cos(Math.toRadians(lat)), m = Math.sqrt(x * x + y * y);
            if (m < 2000 && plain(e.name).equals(plain(name))) return e;
            if (nearest && m < best) { best = m; near = e; }
        }
        return near != null ? near : new Entry("", name, Math.round(lat * 1e6), Math.round(lon * 1e6));
    }

    private static String plain(String s) { return s.toLowerCase(Locale.GERMAN).replace("hauptbahnhof", "hbf").replaceAll("[^a-zäöüß0-9]", ""); }
}
