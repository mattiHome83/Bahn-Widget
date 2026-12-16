package de.dticket.bahn;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/** Die Strecke als Balken: je Zug ein Stück, so lang wie seine Fahrzeit, unterbrochen an jedem Umstieg. Unterwegs steht ein kleiner Zug darauf. */
final class Lane {
    private static final int[] TONES = {R.color.soft, R.color.good, R.color.slow, R.color.bad};

    static Bitmap draw(Context c, Timetable.Journey j, int widthDp, long now) {
        float d = Math.min(3, c.getResources().getDisplayMetrics().density), gap = 16 * d, mid = 7 * d, stroke = 5 * d;
        int w = Math.max(1, Math.round(widthDp * d)), n = j.legs.size();
        Bitmap b = Bitmap.createBitmap(w, Math.round(14 * d), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeWidth(stroke);
        p.setStrokeCap(Paint.Cap.ROUND);
        float room = w - (n - 1) * gap, sum = 0;
        // Auch eine kurze Fahrt bleibt als Stück erkennbar.
        float[] share = new float[n];
        long total = 0;
        for (Timetable.Leg l : j.legs) total += Math.max(60000, l.arr - l.dep);
        for (int i = 0; i < n; i++) sum += share[i] = Math.max(0.08f, (float) Math.max(60000, j.legs.get(i).arr - j.legs.get(i).dep) / total);
        int tone = c.getColor(TONES[j.tone(now)]), passed = c.getColor(R.color.passed);
        boolean riding = now > j.real && now < j.arrReal && !j.cancelled;
        float x = 0, train = -1;
        for (int i = 0; i < n; i++) {
            Timetable.Leg l = j.legs.get(i);
            float a = x + stroke / 2, z = x + room * share[i] / sum - stroke / 2;
            float done = l.arrReal <= l.depReal ? (now >= l.arrReal ? 1 : 0) : Math.max(0, Math.min(1, (float) (now - l.depReal) / (l.arrReal - l.depReal)));
            p.setStyle(Paint.Style.STROKE);
            p.setColor(tone);
            canvas.drawLine(a, mid, z, mid, p);
            if (done > 0) {
                p.setColor(passed);
                canvas.drawLine(a, mid, a + (z - a) * done, mid, p);
            }
            if (done > 0 && done < 1) train = a + (z - a) * done;
            x += room * share[i] / sum;
            if (i + 1 < n) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(c.getColor(j.tight(i) ? R.color.bad : R.color.ink));
                canvas.drawCircle(x + gap / 2, mid, 3.5f * d, p);
                // Beim Warten auf den Anschluss steht der Zug auf dem Umstieg.
                if (done >= 1 && now <= j.legs.get(i + 1).depReal) train = x + gap / 2;
                x += gap;
            }
        }
        if (riding && train >= 0) train(canvas, p, Math.max(8 * d, Math.min(w - 8 * d, train)), d, c.getColor(R.color.ink), c.getColor(R.color.ground));
        return b;
    }

    /** Ein Zug von der Seite, 16 x 12 dp, mit dunklem Rand, damit er sich vom Balken abhebt. */
    private static void train(Canvas canvas, Paint p, float x, float d, int ink, int ground) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(ground);
        canvas.drawRoundRect(new RectF(x - 9 * d, 0, x + 9 * d, 14 * d), 4 * d, 4 * d, p);
        p.setColor(ink);
        canvas.drawRoundRect(new RectF(x - 7.5f * d, 1.5f * d, x + 7.5f * d, 10 * d), 3 * d, 3 * d, p);
        canvas.drawCircle(x - 4 * d, 11 * d, 1.6f * d, p);
        canvas.drawCircle(x + 4 * d, 11 * d, 1.6f * d, p);
        p.setColor(ground);
        for (int i = -1; i <= 1; i++) canvas.drawRoundRect(new RectF(x + (i * 4.4f - 1.5f) * d, 3.5f * d, x + (i * 4.4f + 1.5f) * d, 6.5f * d), 0.6f * d, 0.6f * d, p);
    }

    static String words(Timetable.Journey j, long now) {
        StringBuilder s = new StringBuilder(new String[] {"Ohne Echtzeitdaten", "Pünktlich", "Über 5 Minuten verspätet", j.cancelled ? "Zug fällt aus" : "Umstieg knapp"}[j.tone(now)]);
        s.append(j.changes == 0 ? ", ohne Umstieg" : ", Umstieg in ");
        for (int i = 0; i + 1 < j.legs.size(); i++) s.append(i > 0 ? ", " : "").append(j.legs.get(i).to);
        return s.toString();
    }
}
