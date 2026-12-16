package de.dticket.bahn;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/**
 * Die Strecke als ruhige Linie: je Fahrt ein Stück, so lang wie ihre Dauer. Dazwischen steht die Umstiegszeit,
 * rot unter 5 Minuten, gelb bis 10, sonst grau. Unterwegs fährt ein Fahrzeug mit.
 */
final class Lane {
    static Bitmap draw(Context c, Timetable.Journey j, int widthDp, long now) {
        float d = Math.min(3, c.getResources().getDisplayMetrics().density), mid = 8 * d, stroke = 4 * d, space = 4 * d;
        int w = Math.max(1, Math.round(widthDp * d)), n = j.legs.size();
        Bitmap b = Bitmap.createBitmap(w, Math.round(16 * d), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(11 * d);

        // Erst die Schilder messen, den Rest teilen sich die Fahrten. Wird es eng, steht nur die Zahl da.
        String[] label = new String[n];
        float[] gap = new float[n];
        float room = 0;
        for (int pass = 0; pass < 2; pass++) {
            room = w;
            for (int i = 0; i + 1 < n; i++) {
                boolean over = now >= j.legs.get(i + 1).depReal;
                label[i] = over ? "" : j.missed(i) ? (pass == 0 ? "verpasst" : "!") : j.transfer(i) + (pass == 0 ? " min" : "");
                gap[i] = over ? 14 * d : p.measureText(label[i]) + 12 * d + 2 * space;
                room -= gap[i];
            }
            if (room >= n * 24 * d) break;
        }
        room = Math.max(room, n * 8 * d);
        float least = Math.min(22 * d, room / n), x = 0;
        long total = 0;
        for (Timetable.Leg l : j.legs) total += Math.max(60000, l.arr - l.dep);
        for (int i = 0; i < n; i++) {
            Timetable.Leg l = j.legs.get(i);
            float wide = least + (room - n * least) * Math.max(60000, l.arr - l.dep) / total, a = x + stroke / 2, z = x + wide - stroke / 2;
            float done = now <= l.depReal ? 0 : l.arrReal <= l.depReal ? 1 : Math.min(1, (float) (now - l.depReal) / (l.arrReal - l.depReal));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            p.setColor(c.getColor(l.cancelled ? R.color.bad : R.color.line));
            canvas.drawLine(a, mid, z, mid, p);
            if (done > 0) {
                p.setColor(c.getColor(R.color.passed));
                canvas.drawLine(a, mid, a + (z - a) * done, mid, p);
            }
            p.setStyle(Paint.Style.FILL);
            boolean waiting = i > 0 && done == 0 && now >= j.legs.get(i - 1).arrReal;
            if ((done > 0 && done < 1) || waiting) {
                float half = Math.min(10 * d, wide / 2);
                vehicle(canvas, p, l.mode, Math.max(x + half, Math.min(x + wide - half, a + (z - a) * done)), d, c);
            }
            x += wide;
            if (i + 1 < n) {
                if (label[i].isEmpty()) {
                    p.setColor(c.getColor(R.color.passed));
                    canvas.drawCircle(x + gap[i] / 2, mid, 2.5f * d, p);
                } else {
                    boolean red = j.tight(i), yellow = j.snug(i);
                    p.setColor(c.getColor(red ? R.color.bad : yellow ? R.color.slow : R.color.pill));
                    box(canvas, p, x + space, 0.5f * d, x + gap[i] - space, 15.5f * d, 7.5f * d);
                    p.setColor(c.getColor(red || yellow ? R.color.ground : R.color.soft));
                    canvas.drawText(label[i], x + space + 6 * d, mid + 3.9f * d, p);
                }
                x += gap[i];
            }
        }
        return b;
    }

    /** Fahrzeug von der Seite, rund 17 x 13 dp, mit dunklem Rand zum Balken. */
    private static void vehicle(Canvas canvas, Paint p, String mode, float x, float d, Context c) {
        int ground = c.getColor(R.color.ground), color = c.getColor(R.color.ink);
        // Alle Fahrzeuge sind 14 dp hoch und sitzen mittig auf der Linie.
        canvas.save();
        canvas.translate(0, d);
        p.setColor(ground);
        box(canvas, p, x - 10 * d, 0, x + 10 * d, 14 * d, 3 * d);
        shape(canvas, p, mode, x, d, color, ground, c.getColor(R.color.metro));
        canvas.restore();
    }

    private static void shape(Canvas canvas, Paint p, String mode, float x, float d, int color, int ground, int sign) {
        if (mode.equals("SUBWAY")) {
            // Blaues Schild mit U, wie man es an den Eingängen sucht.
            p.setColor(sign);
            box(canvas, p, x - 6.5f * d, 0.5f * d, x + 6.5f * d, 13.5f * d, 2.5f * d);
            p.setColor(color);
            box(canvas, p, x - 3.6f * d, 3 * d, x + 3.6f * d, 11.2f * d, 3.4f * d);
            p.setColor(sign);
            box(canvas, p, x - 1.5f * d, 2 * d, x + 1.5f * d, 9.2f * d, 1.5f * d);
            canvas.drawRect(x - 4 * d, 2 * d, x + 4 * d, 3.6f * d, p);
            p.setColor(color);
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
        if (j.changes == 0) return "Ohne Umstieg";
        StringBuilder s = new StringBuilder();
        for (int i = 0; i + 1 < j.legs.size(); i++)
            s.append(i > 0 ? ", " : "").append("Umstieg in ").append(j.legs.get(i).to).append(now >= j.legs.get(i + 1).depReal ? " geschafft" : j.missed(i) ? " verpasst" : ": " + j.transfer(i) + " Minuten");
        return s.toString();
    }
}
