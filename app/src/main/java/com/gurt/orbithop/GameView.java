package com.gurt.orbithop;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The whole game. All distances are in dp; y grows downward, so climbing is negative. */
class GameView extends View {
    private static final int[] COLORS = {0xFFFF8A65, 0xFF4DD0E1, 0xFFBA68C8, 0xFFAED581, 0xFFFFD54F, 0xFFF06292};

    private static class Planet {
        float x, baseX, y, ring, size, sway, phase;
        int color;
        boolean star;
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private final List<Planet> planets = new ArrayList<>();
    private final SharedPreferences store;
    private final float dp;
    private float width, height;

    private Planet home;
    private boolean flying, over, started;
    private float x, y, vx, vy, angle, turn = 1, airTime, camera, time, overAt;
    private int score, best, streak;
    private String note = "";
    private float noteTime;
    private long last;
    private final float[] trail = new float[40];

    GameView(Context context) {
        super(context);
        dp = getResources().getDisplayMetrics().density;
        store = context.getSharedPreferences("game", 0);
        best = store.getInt("best", 0);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        width = w / dp;
        height = h / dp;
        restart();
    }

    private void restart() {
        planets.clear();
        score = 0;
        streak = 0;
        time = 0;
        noteTime = 0;
        over = false;
        flying = false;
        started = false;
        Planet first = new Planet();
        first.x = first.baseX = width / 2;
        first.y = 0;
        first.ring = 56;
        first.size = 26;
        first.color = COLORS[0];
        planets.add(first);
        for (int i = 0; i < 6; i++) addPlanet();
        home = first;
        angle = (float) Math.PI / 2;
        turn = 1;
        camera = first.y - height * .68f;
        place();
        for (int i = 0; i < trail.length; i += 2) {
            trail[i] = x;
            trail[i + 1] = y;
        }
    }

    private void addPlanet() {
        Planet below = planets.get(planets.size() - 1);
        int level = score + planets.size();
        float hard = Math.min(1, level / 40f);
        Planet p = new Planet();
        p.ring = 56 - 18 * hard + random.nextFloat() * 6;
        p.size = p.ring * .45f;
        float edge = p.ring + 16;
        p.baseX = p.x = edge + random.nextFloat() * Math.max(1, width - 2 * edge);
        p.y = below.y - (170 + 50 * hard + random.nextFloat() * 50);
        p.sway = level > 12 && random.nextFloat() < .45f ? Math.min(40 + 40 * hard, (width - 2 * edge) / 2) : 0;
        if (p.sway > 0) p.baseX = Math.max(edge + p.sway, Math.min(width - edge - p.sway, p.baseX));
        p.phase = random.nextFloat() * 6.28f;
        p.color = COLORS[level % COLORS.length];
        p.star = level > 2 && random.nextFloat() < .4f;
        planets.add(p);
    }

    private void place() {
        x = home.x + (float) Math.cos(angle) * home.ring;
        y = home.y + (float) Math.sin(angle) * home.ring;
    }

    private void launch() {
        float speed = 470;
        vx = (float) -Math.sin(angle) * turn * speed;
        vy = (float) Math.cos(angle) * turn * speed;
        flying = true;
        started = true;
        airTime = 0;
    }

    private void say(String text) {
        note = text;
        noteTime = 1.1f;
    }

    private void land(Planet p) {
        // Keep circling in the direction the ship was already moving.
        turn = (x - p.x) * vy - (y - p.y) * vx >= 0 ? 1 : -1;
        angle = (float) Math.atan2(y - p.y, x - p.x);
        home = p;
        flying = false;
        boolean quick = airTime < .45f;
        streak = quick ? streak + 1 : 0;
        int gain = 1 + Math.min(streak, 3);
        score += gain;
        if (quick) say("Fast! +" + gain);
        place();
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        while (planets.indexOf(home) > 1) planets.remove(0);
        while (planets.size() < 8) addPlanet();
    }

    private void lose() {
        over = true;
        overAt = time;
        if (score > best) {
            best = score;
            store.edit().putInt("best", best).apply();
        }
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    private void update(float dt) {
        time += dt;
        noteTime -= dt;
        for (Planet p : planets) p.x = p.baseX + p.sway * (float) Math.sin(time * 1.2f + p.phase);
        if (over) return;
        if (!flying) {
            angle += turn * (2.6f + Math.min(1.6f, score / 40f)) * dt;
            place();
        } else {
            airTime += dt;
            // Small steps so a fast ship cannot skip past a planet.
            for (int step = 0; step < 4 && flying; step++) {
                x += vx * dt / 4;
                y += vy * dt / 4;
                if (x < 6 && vx < 0 || x > width - 6 && vx > 0) vx = -vx;
                for (Planet p : planets) {
                    if (p.y >= home.y) continue; // only planets further up count
                    float dx = x - p.x, dy = y - p.y;
                    if (p.star && dx * dx + dy * dy < (p.ring + 14) * (p.ring + 14)) {
                        p.star = false;
                        score += 3;
                        say("Star +3");
                    }
                    if (dx * dx + dy * dy < p.ring * p.ring * 1.1f) {
                        land(p);
                        break;
                    }
                }
            }
            if (flying && (y - camera > height + 30 || y - camera < -height * .4f || airTime > 2.2f)) lose();
        }
        float target = home.y - height * .68f;
        camera += (target - camera) * Math.min(1, dt * 5);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (over) {
                if (time - overAt > .5f) restart();
            } else if (!flying) {
                launch();
            }
        }
        return true;
    }

    private void circle(Canvas c, float cx, float cy, float r, int color) {
        paint.setColor(color);
        c.drawCircle(cx * dp, cy * dp, r * dp, paint);
    }

    private void words(Canvas c, String s, float cx, float cy, float size, int color) {
        paint.setColor(color);
        paint.setTextSize(size * dp);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        c.drawText(s, cx * dp, cy * dp, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0 : Math.min(.033f, (now - last) / 1000f);
        last = now;
        update(dt);

        c.drawColor(0xFF0E0C24);
        // Background stars drift more slowly than the planets.
        for (int i = 0; i < 60; i++) {
            float sx = (i * 137.5f) % width;
            float sy = ((i * 89.3f - camera * .25f) % height + height) % height;
            circle(c, sx, sy, i % 7 == 0 ? 1.6f : .9f, 0x66FFFFFF);
        }
        for (Planet p : planets) {
            float py = p.y - camera;
            if (py < -100 || py > height + 100) continue;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f * dp);
            circle(c, p.x, py, p.ring, p == home && !flying ? 0x99FFFFFF : 0x33FFFFFF);
            paint.setStyle(Paint.Style.FILL);
            circle(c, p.x, py, p.size, p.color);
            circle(c, p.x - p.size * .3f, py - p.size * .3f, p.size * .25f, 0x55FFFFFF);
            if (p.star) {
                float pulse = 5 + (float) Math.sin(time * 6) * 1.2f;
                circle(c, p.x, py - p.ring, pulse + 4, 0x44FFF3B0);
                circle(c, p.x, py - p.ring, pulse, 0xFFFFF3B0);
            }
        }
        // Aiming dots for the first few hops.
        if (!flying && !over && planets.indexOf(home) >= 0 && score < 4) {
            float ax = (float) -Math.sin(angle) * turn, ay = (float) Math.cos(angle) * turn;
            for (int i = 1; i <= 7; i++) circle(c, x + ax * i * 16, y + ay * i * 16 - camera, 2, 0x88FFFFFF);
        }
        if (!over) {
            System.arraycopy(trail, 0, trail, 2, trail.length - 2);
            trail[0] = x;
            trail[1] = y;
        }
        for (int i = trail.length - 2; i >= 2; i -= 2) {
            float f = 1 - i / (float) trail.length;
            circle(c, trail[i], trail[i + 1] - camera, 5 * f, ((int) (150 * f) << 24) | 0x9AD7FF);
        }
        circle(c, x, y - camera, 11, 0x559AD7FF);
        circle(c, x, y - camera, 7, 0xFFFFFFFF);

        words(c, String.valueOf(score), width / 2, 78, 48, 0xFFFFFFFF);
        words(c, "BEST " + Math.max(best, score), width / 2, 102, 13, 0x99FFFFFF);
        if (noteTime > 0) words(c, note, width / 2, 132, 18, 0xFFFFF3B0);
        if (!started) {
            words(c, "ORBIT HOP", width / 2, height * .3f, 34, 0xFFFFFFFF);
            words(c, "Tap to let go. Reach the next planet.", width / 2, height * .3f + 30, 15, 0xBBFFFFFF);
        }
        if (over) {
            c.drawColor(0xAA000000);
            words(c, "Lost in space", width / 2, height * .42f, 30, 0xFFFFFFFF);
            words(c, "Score " + score + "   Best " + best, width / 2, height * .42f + 36, 18, 0xFFFFF3B0);
            words(c, "Tap to play again", width / 2, height * .42f + 76, 15, 0xBBFFFFFF);
        }
        postInvalidateOnAnimation();
    }
}
