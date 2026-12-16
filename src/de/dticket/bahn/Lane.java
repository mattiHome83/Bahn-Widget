package de.dticket.bahn;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

/** Die Strecke als Linie: je Zug ein Stück, so lang wie seine Fahrzeit, unterbrochen an jedem Umstieg. */
final class Lane {
    static Bitmap draw(Context c, Timetable.Journey j, int widthDp, long now) {
        float d = Math.min(3, c.getResources().getDisplayMetrics().density), gap = 18 * d, mid = 6 * d, stroke = 5 * d;
        int w = Math.max(1, Math.round(widthDp * d)), n = j.legs.size();
        Bitmap b = Bitmap.createBitmap(w, Math.round(12 * d), Bitmap.Config.ARGB_8888);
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
        float x = 0;
        for (int i = 0; i < n; i++) {
            Timetable.Leg l = j.legs.get(i);
            float a = x + stroke / 2, z = x + room * share[i] / sum - stroke / 2;
            float done = l.arrReal <= l.depReal ? (now >= l.arrReal ? 1 : 0) : Math.max(0, Math.min(1, (float) (now - l.depReal) / (l.arrReal - l.depReal)));
            p.setStyle(Paint.Style.STROKE);
            p.setColor(c.getColor(l.cancelled ? R.color.late : R.color.accent));
            canvas.drawLine(a, mid, z, mid, p);
            if (done > 0) {
                p.setColor(c.getColor(R.color.passed));
                canvas.drawLine(a, mid, a + (z - a) * done, mid, p);
            }
            x += room * share[i] / sum;
            if (i + 1 < n) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(c.getColor(j.missed(i) ? R.color.late : R.color.ink));
                canvas.drawCircle(x + gap / 2, mid, 4 * d, p);
                x += gap;
            }
        }
        return b;
    }

    static String words(Timetable.Journey j) {
        if (j.changes == 0) return "Ohne Umstieg";
        StringBuilder s = new StringBuilder("Umstieg in ");
        for (int i = 0; i + 1 < j.legs.size(); i++) s.append(i > 0 ? ", " : "").append(j.legs.get(i).to);
        return s.toString();
    }
}
