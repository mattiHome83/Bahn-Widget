package de.dticket.bahn;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Die Strecke als Balken: je Fahrt ein Stück, so lang wie ihre Dauer, mit einer Lücke je Umstieg. Davor wartet das Fahrzeug, nach der Abfahrt fährt es mit. */
final class Lane {
    private static final int[] TONES = {R.color.soft, R.color.good, R.color.slow, R.color.bad};

    static Bitmap draw(Context c, Timetable.Journey j, int widthDp, long now) {
        float d = Math.min(3, c.getResources().getDisplayMetrics().density), slot = 21 * d, mid = 7 * d, stroke = 5 * d;
        int w = Math.max(1, Math.round(widthDp * d)), n = j.legs.size();
        Bitmap b = Bitmap.createBitmap(w, Math.round(14 * d), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeWidth(stroke);
        p.setStrokeCap(Paint.Cap.ROUND);
        float room = Math.max(n * 10 * d, w - n * slot), sum = 0;
        // Auch eine kurze Fahrt bleibt als Stück erkennbar.
        float[] share = new float[n];
        long total = 0;
        for (Timetable.Leg l : j.legs) total += Math.max(60000, l.arr - l.dep);
        for (int i = 0; i < n; i++) sum += share[i] = Math.max(0.08f, (float) Math.max(60000, j.legs.get(i).arr - j.legs.get(i).dep) / total);
        int tone = c.getColor(TONES[j.tone(now)]), passed = c.getColor(R.color.passed), ink = c.getColor(R.color.ink), bad = c.getColor(R.color.bad);
        float x = 0;
        for (int i = 0; i < n; i++) {
            Timetable.Leg l = j.legs.get(i);
            boolean gone = now > l.depReal;
            float a = x + slot + stroke / 2, z = x + slot + room * share[i] / sum - stroke / 2;
            float done = !gone ? 0 : l.arrReal <= l.depReal ? 1 : Math.min(1, (float) (now - l.depReal) / (l.arrReal - l.depReal));
            p.setStyle(Paint.Style.STROKE);
            p.setColor(tone);
            canvas.drawLine(a, mid, z, mid, p);
            if (done > 0) {
                p.setColor(passed);
                canvas.drawLine(a, mid, a + (z - a) * done, mid, p);
            }
            p.setStyle(Paint.Style.FILL);
            if (gone) {
                p.setColor(passed);
                canvas.drawCircle(x + slot / 2, mid, 2.5f * d, p);
            }
            // Das wartende Fahrzeug zeigt, welcher Umstieg knapp ist: rot unter 5, gelb bis 10 Minuten.
            boolean waits = !gone && i > 0;
            int color = l.cancelled || (waits && j.tight(i - 1)) ? bad : waits && j.snug(i - 1) ? c.getColor(R.color.slow) : ink;
            if (!gone) vehicle(canvas, p, l.mode, x + slot / 2 - d, d, color, c);
            else if (done < 1) vehicle(canvas, p, l.mode, Math.max(9 * d, Math.min(w - 9 * d, a + (z - a) * done)), d, color, c);
            x += slot + room * share[i] / sum;
        }
        return b;
    }

    /** Fahrzeug von der Seite, rund 17 x 13 dp, mit dunklem Rand zum Balken. */
    private static void vehicle(Canvas canvas, Paint p, String mode, float x, float d, int color, Context c) {
        int ground = c.getColor(R.color.ground);
        p.setColor(ground);
        box(canvas, p, x - 10 * d, 0, x + 10 * d, 14 * d, 3 * d);
        if (mode.equals("SUBWAY")) {
            // Blaues Schild mit U, wie man es an den Eingängen sucht. Auf Rot und Gelb ist das U dunkel.
            boolean plain = color == c.getColor(R.color.ink);
            int sign = plain ? c.getColor(R.color.metro) : color, letter = plain ? color : ground;
            p.setColor(sign);
            box(canvas, p, x - 6.5f * d, 0.5f * d, x + 6.5f * d, 13.5f * d, 2.5f * d);
            p.setColor(letter);
            box(canvas, p, x - 3.6f * d, 3 * d, x + 3.6f * d, 11.2f * d, 3.4f * d);
            p.setColor(sign);
            box(canvas, p, x - 1.5f * d, 2 * d, x + 1.5f * d, 9.2f * d, 1.5f * d);
            canvas.drawRect(x - 4 * d, 2 * d, x + 4 * d, 3.6f * d, p);
            p.setColor(letter);
            canvas.drawRect(x - 3.6f * d, 3.4f * d, x - 1.5f * d, 7.5f * d, p);
            canvas.drawRect(x + 1.5f * d, 3.4f * d, x + 3.6f * d, 7.5f * d, p);
            return;
        }
        p.setColor(color);
        if (mode.equals("BUS")) {
            // Hoher Kasten, große Fenster, zwei Räder.
            box(canvas, p, x - 8 * d, 1.5f * d, x + 8 * d, 11 * d, 2 * d);
            canvas.drawCircle(x - 4.5f * d, 11.3f * d, 2.2f * d, p);
            canvas.drawCircle(x + 4.5f * d, 11.3f * d, 2.2f * d, p);
            p.setColor(ground);
            for (int i = 0; i < 3; i++) box(canvas, p, x + (-6.5f + i * 4.6f) * d, 3.2f * d, x + (-2.7f + i * 4.6f) * d, 6.8f * d, 0.6f * d);
            canvas.drawCircle(x - 4.5f * d, 11.3f * d, 0.9f * d, p);
            canvas.drawCircle(x + 4.5f * d, 11.3f * d, 0.9f * d, p);
        } else if (mode.equals("TRAM")) {
            // Zwei Wagenteile mit Gelenk und Stromabnehmer.
            canvas.drawRect(x - 4 * d, 0.4f * d, x + 4 * d, 1.5f * d, p);
            canvas.drawRect(x - 0.6f * d, 1 * d, x + 0.6f * d, 4 * d, p);
            box(canvas, p, x - 8.5f * d, 3.6f * d, x - 0.4f * d, 11.6f * d, 1.8f * d);
            box(canvas, p, x + 0.4f * d, 3.6f * d, x + 8.5f * d, 11.6f * d, 1.8f * d);
            canvas.drawRect(x - 1 * d, 5 * d, x + 1 * d, 10.5f * d, p);
            canvas.drawRect(x - 8.5f * d, 12.5f * d, x + 8.5f * d, 13.4f * d, p);
            p.setColor(ground);
            for (float i : new float[] {-7, -3.9f, 1.5f, 4.6f}) box(canvas, p, x + i * d, 5.2f * d, x + (i + 2.4f) * d, 8.2f * d, 0.4f * d);
        } else {
            // Zug mit schräger Nase auf der Schiene.
            Path body = new Path();
            body.moveTo(x - 9 * d, 2 * d);
            body.lineTo(x + 2.5f * d, 2 * d);
            body.quadTo(x + 7 * d, 2.4f * d, x + 9 * d, 8.5f * d);
            body.quadTo(x + 9.4f * d, 11 * d, x + 7 * d, 11 * d);
            body.lineTo(x - 9 * d, 11 * d);
            body.close();
            canvas.drawPath(body, p);
            canvas.drawRect(x - 9 * d, 12.2f * d, x + 9 * d, 13.2f * d, p);
            p.setColor(ground);
            for (int i = 0; i < 3; i++) box(canvas, p, x + (-7.5f + i * 3.6f) * d, 4 * d, x + (-5 + i * 3.6f) * d, 7 * d, 0.4f * d);
            box(canvas, p, x + 3.4f * d, 4 * d, x + 6 * d, 7 * d, 0.8f * d);
        }
    }

    private static void box(Canvas canvas, Paint p, float l, float t, float r, float b, float round) { canvas.drawRoundRect(new RectF(l, t, r, b), round, round, p); }

    static String words(Timetable.Journey j, long now) {
        StringBuilder s = new StringBuilder(new String[] {"Ohne Echtzeitdaten", "Pünktlich", "Verspätet oder Umstieg höchstens 10 Minuten", j.cancelled ? "Fahrt fällt aus" : "Umstieg unter 5 Minuten"}[j.tone(now)]);
        s.append(j.changes == 0 ? ", ohne Umstieg" : ", Umstieg in ");
        for (int i = 0; i + 1 < j.legs.size(); i++) s.append(i > 0 ? ", " : "").append(j.legs.get(i).to);
        return s.toString();
    }
}
