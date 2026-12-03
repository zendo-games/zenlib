package com.zendogames.zenlib.ui;

import com.badlogic.gdx.utils.Null;
import com.zendogames.zenlib.Log;
import com.zendogames.zenlib.ZenFlag;
import com.zendogames.zenlib.sim.SimulationStep;

import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * Frame pacing, for hunting stutter: how long each frame really took, measured with the system clock
 * (the library's frame delta is capped at 1/30 s, so it cannot show a long frame). {@code ZenGame}
 * calls {@link #sample} once per frame, through a hit pause and whether or not anything is showing it;
 * {@link FrameTimeWindow} draws what is counted here:
 * <ul>
 *   <li>the points of a scrolling plot, each the longest of {@link #framesPerPoint()} frames</li>
 *   <li>a histogram of every frame since the last {@link #reset}, one bar per millisecond</li>
 *   <li>hitches: frames longer than {@link #HITCH} display intervals, counted, and logged while
 *       {@code ZenFlag.LOG_FRAMES} is on</li>
 *   <li>frames over {@link #CAP_MS}, where the capped delta loses game time</li>
 *   <li>ticks per frame, when the current screen names its {@code simulationStep}</li>
 *   <li>garbage collection time, when a {@link #gcClock} is installed</li>
 * </ul>
 * Nothing here touches ImGui or the libGDX application, so it runs headless.
 */
public class FrameTimes {

    private static final String TAG = "Frames";

    /**
     * Points in the plot. Each is the longest of {@link #framesPerPoint()} frames, so the plot covers
     * about 8 s on any display and is a pixel per point: ImGui skips points in a plot narrower than its
     * data, and the skipped one would be the hitch.
     */
    public static final int POINTS = 240;
    /** One histogram bar per millisecond; the last takes everything longer. */
    public static final int BARS = 50;
    /** A frame this many display intervals long is a hitch. */
    public static final float HITCH = 1.5f;
    /** Longer than this and the library's capped delta slows the game down instead of catching up. */
    public static final float CAP_MS = 1000f / 30f;
    /** The display assumed until {@link #refreshRate(int)} is told, and for a backend that reports none. */
    public static final int DEFAULT_REFRESH = 60;

    /**
     * Total milliseconds of garbage collection so far, or null (the default) to leave GC out. The JVM's
     * management classes do not exist on the web, so the library cannot reach for them itself: a desktop
     * launcher calls {@code JvmGcClock.install()}.
     */
    public static LongSupplier gcClock;

    /** The plot, a ring: {@link #cursor} is where the next point goes, which is also the oldest one. */
    public final float[] points = new float[POINTS];
    public int cursor;
    /** Points changed so far; it only grows (a reset counts as every point), so whoever keeps a copy knows how many are new. */
    public long written;
    /** Frames per millisecond of length since the reset. */
    public final int[] counts = new int[BARS];

    public float lastMs, worstMs, hitchMs;
    public int frames, hitches, capped;
    /** The tick of the last hitch, or -1 when it had no step to read. */
    public int hitchTick;
    /** Frames that ran no tick, one, or more than one; counted only while a step is known. */
    public int noTick, oneTick, moreTicks;
    /** Milliseconds of garbage collection since the reset, or -1 with no {@link #gcClock}. */
    public long gcMillis;

    private int refresh;
    private float interval;
    private int perPoint;

    private float pointMs;
    private int pointFrames;

    private boolean started;
    private long lastNanos;
    private SimulationStep lastStep;
    private int lastTick;
    private long lastGc;

    public FrameTimes() {
        refreshRate(DEFAULT_REFRESH);
        reset();
    }

    /** The display's refresh rate, which sets the hitch threshold, the plot's scale and the frames in a point. */
    public void refreshRate(int hz) {
        if (hz <= 0) hz = DEFAULT_REFRESH;
        if (hz == refresh) return;
        refresh  = hz;
        interval = 1000f / hz;
        perPoint = Math.max(1, Math.round(hz / 30f));
    }

    public int refreshRate()      { return refresh; }
    /** Milliseconds one refresh of the display takes. */
    public float interval()       { return interval; }
    public int framesPerPoint()   { return perPoint; }
    /** Milliseconds over which a frame is a hitch. */
    public float hitchThreshold() { return HITCH * interval; }

    /** True once a frame has been counted with a step to read ticks from. */
    public boolean hasTicks() { return (noTick + oneTick + moreTicks) > 0; }

    public void reset() {
        Arrays.fill(points, 0f);
        Arrays.fill(counts, 0);
        cursor = 0;
        written += POINTS;
        pointMs = 0;
        pointFrames = 0;
        started = false;
        lastMs = worstMs = hitchMs = 0;
        frames = hitches = capped = 0;
        hitchTick = -1;
        noTick = oneTick = moreTicks = 0;
        gcMillis = -1;
    }

    /** Once per frame. {@code step} is the current screen's simulation, null when it has none. */
    public void sample(@Null SimulationStep step) {
        sample(System.nanoTime(), step, (gcClock != null) ? gcClock.getAsLong() : -1);
    }

    /** {@link #sample(SimulationStep)} with the clocks given: {@code nanos} now, {@code gc} total milliseconds of collection or -1. */
    public void sample(long nanos, @Null SimulationStep step, long gc) {
        if (started) {
            lastMs = (nanos - lastNanos) / 1_000_000f;

            // What the frame before this one ran; unknown without a step, or across a change of step (another screen)
            int ticks   = (step != null && step == lastStep) ? step.tick - lastTick : -1;
            long gcTook = (gc >= 0 && lastGc >= 0) ? gc - lastGc : -1;

            pointMs = Math.max(pointMs, lastMs);
            if (++pointFrames >= perPoint) {
                points[cursor] = pointMs;
                cursor = (cursor + 1) % POINTS;
                written++;
                pointMs = 0;
                pointFrames = 0;
            }
            counts[Math.min(BARS - 1, (int) lastMs)]++;
            frames++;
            worstMs = Math.max(worstMs, lastMs);
            if (gcTook >= 0) gcMillis = Math.max(0, gcMillis) + gcTook;

            if      (ticks == 0) noTick++;
            else if (ticks == 1) oneTick++;
            else if (ticks >  1) moreTicks++;
            if (lastMs > CAP_MS) capped++;

            if (lastMs > hitchThreshold()) {
                hitches++;
                hitchMs   = lastMs;
                hitchTick = (ticks >= 0) ? step.tick : -1;
                if (ZenFlag.LOG_FRAMES.on()) {
                    Log.info(TAG, "hitch: %.1f ms%s%s", lastMs,
                            (ticks  >= 0) ? " at tick %d (%d ticks in it)".formatted(step.tick, ticks) : "",
                            (gcTook >= 0) ? ", %d ms of GC".formatted(gcTook) : "");
                }
            }
        }
        started   = true;
        lastNanos = nanos;
        lastStep  = step;
        lastTick  = (step != null) ? step.tick : 0;
        lastGc    = gc;
    }
}
