package com.zendogames.zenlib.ui;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.zendogames.zenlib.ZenFlag;
import com.zendogames.zenlib.sim.SimulationStep;
import org.junit.After;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;

import static org.junit.Assert.*;

/** The counting behind the frame time window, fed its clocks by hand: {@code sample(nanos, step, gcMillis)}. */
public class FrameTimesTest {

    private static final long MS = 1_000_000L;

    private final FrameTimes times = new FrameTimes();
    private long now = 5_000 * MS;

    /** One frame {@code ms} long, with no step and no GC clock. */
    private void frame(float ms) {
        frame(ms, null, -1);
    }

    private void frame(float ms, SimulationStep step, long gc) {
        now += (long) (ms * MS);
        times.sample(now, step, gc);
    }

    /** The first sample: starts the clock, counts nothing. */
    private void start() {
        times.sample(now, null, -1);
    }

    @After
    public void defaults() {
        ZenFlag.LOG_FRAMES.reset();
        FrameTimes.gcClock = null;
    }

    // ------------------------------------------------------------------------
    // Frames
    // ------------------------------------------------------------------------

    @Test
    public void theFirstSampleOnlyStartsTheClock() {
        start();
        assertEquals(0, times.frames);
        assertEquals(0f, times.lastMs, 0f);
    }

    @Test
    public void aFrameIsTheTimeBetweenTwoSamples() {
        start();
        frame(16.5f);
        assertEquals(1, times.frames);
        assertEquals(16.5f, times.lastMs, 0.001f);
        frame(8f);
        frame(21f);
        frame(4f);
        assertEquals(4, times.frames);
        assertEquals(4f, times.lastMs, 0.001f);
        assertEquals(21f, times.worstMs, 0.001f);
    }

    @Test
    public void theHistogramHasABarPerMillisecondAndTheLastTakesTheRest() {
        start();
        frame(16.6f);
        frame(16.9f);
        frame(0.4f);
        frame(49.2f);
        frame(250f);
        assertEquals(2, times.counts[16]);
        assertEquals(1, times.counts[0]);
        assertEquals(2, times.counts[FrameTimes.BARS - 1]);
        int total = 0;
        for (int count : times.counts) total += count;
        assertEquals(times.frames, total);
    }

    // ------------------------------------------------------------------------
    // The display
    // ------------------------------------------------------------------------

    @Test
    public void theDisplaySetsTheIntervalTheHitchThresholdAndThePlotsPace() {
        assertEquals(60, times.refreshRate());
        assertEquals(1000f / 60, times.interval(), 0.001f);
        assertEquals(25f, times.hitchThreshold(), 0.001f);
        assertEquals("60 Hz: two frames a point, 8 s across 240 points", 2, times.framesPerPoint());

        times.refreshRate(144);
        assertEquals(1000f / 144, times.interval(), 0.001f);
        assertEquals(1.5f * 1000f / 144, times.hitchThreshold(), 0.001f);
        assertEquals(5, times.framesPerPoint());

        times.refreshRate(30);
        assertEquals(1, times.framesPerPoint());
    }

    @Test
    public void aDisplayThatReportsNoRateIsTakenForSixtyHertz() {
        times.refreshRate(144);
        times.refreshRate(0);
        assertEquals(60, times.refreshRate());
        times.refreshRate(-1);
        assertEquals(60, times.refreshRate());
    }

    // ------------------------------------------------------------------------
    // Hitches
    // ------------------------------------------------------------------------

    @Test
    public void aFrameOverOneAndAHalfIntervalsIsAHitch() {
        start();
        frame(16.6f);
        frame(24.9f);
        assertEquals(0, times.hitches);

        frame(25.1f);
        assertEquals(1, times.hitches);
        assertEquals(25.1f, times.hitchMs, 0.001f);
        assertEquals("no step to read a tick from", -1, times.hitchTick);

        frame(16.6f);
        frame(40f);
        assertEquals(2, times.hitches);
        assertEquals("the last one", 40f, times.hitchMs, 0.001f);
    }

    @Test
    public void theThresholdFollowsTheDisplay() {
        times.refreshRate(144); // 10.4 ms
        start();
        frame(10f);
        assertEquals(0, times.hitches);
        frame(11f);
        assertEquals(1, times.hitches);
    }

    @Test
    public void framesOverTheDeltaCapAreCountedApart() {
        start();
        frame(30f); // a hitch at 60 Hz, but under 33.3 ms the game still catches up
        assertEquals(1, times.hitches);
        assertEquals(0, times.capped);
        frame(34f);
        frame(120f);
        assertEquals(2, times.capped);
    }

    @Test
    public void aHitchIsLoggedBehindItsFlag() {
        var app = Gdx.app;
        var graphics = Gdx.graphics;
        var out = System.out;
        var printed = new ByteArrayOutputStream();
        Gdx.app = null;
        Gdx.graphics = null;
        System.setOut(new PrintStream(printed, true));
        try {
            var step = new SimulationStep();
            times.sample(now, step, 100);
            frame(40f, step, 100);
            assertEquals("off by default", "", printed.toString());

            ZenFlag.LOG_FRAMES.set(true);
            printed.reset();
            step.update(SimulationStep.FIXED_DT * 2, dt -> {});
            frame(41.5f, step, 112);
            var line = printed.toString();
            assertTrue(line, line.contains("Frames: hitch: 41"));
            assertTrue(line, line.contains("at tick 2 (2 ticks in it)"));
            assertTrue(line, line.contains("12 ms of GC"));

            printed.reset();
            frame(16f, step, 112);
            assertEquals("not for an ordinary frame", "", printed.toString());
        } finally {
            System.setOut(out);
            Gdx.app = (Application) app;
            Gdx.graphics = graphics;
        }
    }

    // ------------------------------------------------------------------------
    // The plot
    // ------------------------------------------------------------------------

    @Test
    public void aPointIsTheLongestOfItsFrames() {
        start();
        long written = times.written;
        frame(10f);
        assertEquals("half a point", written, times.written);
        frame(30f);
        assertEquals(written + 1, times.written);
        assertEquals(30f, times.points[0], 0.001f);
        assertEquals(1, times.cursor);

        frame(12f);
        frame(7f);
        assertEquals(12f, times.points[1], 0.001f);
        assertEquals(2, times.cursor);
    }

    @Test
    public void thePlotIsARingAndTheCursorIsItsOldestPoint() {
        times.refreshRate(30); // a frame a point
        start();
        for (int i = 1; i <= FrameTimes.POINTS + 3; i++) frame(i % 20 + 1);
        assertEquals(3, times.cursor);
        assertEquals("the newest is the one before the cursor", (FrameTimes.POINTS + 3) % 20 + 1, times.points[2], 0.001f);
        assertEquals("the oldest is under it", 4 % 20 + 1, times.points[3], 0.001f);
    }

    @Test
    public void aHitchIsNeverLostBetweenPoints() {
        times.refreshRate(144); // five frames a point
        start();
        for (int i = 0; i < 50; i++) frame(i == 23 ? 90f : 6.9f);
        float peak = 0;
        for (float point : times.points) peak = Math.max(peak, point);
        assertEquals(90f, peak, 0.001f);
    }

    // ------------------------------------------------------------------------
    // Ticks per frame
    // ------------------------------------------------------------------------

    @Test
    public void ticksPerFrameAreReadFromTheScreensStep() {
        var step = new SimulationStep();
        times.sample(now, step, -1);
        assertFalse(times.hasTicks());

        frame(16f, step, -1);                                   // nothing ran
        step.update(SimulationStep.FIXED_DT, dt -> {});
        frame(16f, step, -1);                                   // one tick
        step.update(SimulationStep.FIXED_DT, dt -> {});
        frame(16f, step, -1);
        step.update(SimulationStep.FIXED_DT * 3, dt -> {});
        frame(50f, step, -1);                                   // three, and a hitch

        assertTrue(times.hasTicks());
        assertEquals(1, times.noTick);
        assertEquals(2, times.oneTick);
        assertEquals(1, times.moreTicks);
        assertEquals("the tick the hitch frame got to", 5, times.hitchTick);
    }

    @Test
    public void withoutAStepTheTickLinesStayEmpty() {
        start();
        for (int i = 0; i < 10; i++) frame(16f);
        assertFalse(times.hasTicks());
        assertEquals(0, times.noTick + times.oneTick + times.moreTicks);
    }

    @Test
    public void aChangeOfStepIsNotAFrameOfTicks() {
        var first = new SimulationStep();
        var second = new SimulationStep();
        for (int i = 0; i < 100; i++) second.update(SimulationStep.FIXED_DT, dt -> {}); // another screen's world, 100 ticks old
        times.sample(now, first, -1);
        first.update(SimulationStep.FIXED_DT, dt -> {});
        frame(16f, first, -1);
        assertEquals(1, times.oneTick);

        frame(16f, second, -1); // the screen changed: 100 - 1 is not what this frame ran
        assertEquals(1, times.oneTick);
        assertEquals(0, times.moreTicks);
        assertEquals(2, times.frames);

        second.update(SimulationStep.FIXED_DT, dt -> {});
        frame(16f, second, -1);
        assertEquals("counted again from the next frame", 2, times.oneTick);

        frame(16f, null, -1); // a screen with no simulation
        frame(16f, null, -1);
        assertEquals(2, times.oneTick);
        assertEquals(0, times.noTick);
    }

    // ------------------------------------------------------------------------
    // Garbage collection
    // ------------------------------------------------------------------------

    @Test
    public void gcTimeIsWhatTheClockAdvancedSinceTheReset() {
        times.sample(now, null, 1000); // a JVM that has already collected for a second
        assertEquals("nothing known yet", -1, times.gcMillis);
        frame(16f, null, 1000);
        assertEquals(0, times.gcMillis);
        frame(16f, null, 1012);
        frame(16f, null, 1012);
        frame(16f, null, 1040);
        assertEquals(40, times.gcMillis);
    }

    @Test
    public void withoutAGcClockThereIsNoGcTime() {
        start();
        for (int i = 0; i < 5; i++) frame(16f);
        assertEquals(-1, times.gcMillis);
    }

    @Test
    public void theInstalledClockIsReadBySample() {
        long[] collected = { 500 };
        FrameTimes.gcClock = () -> collected[0];
        times.sample(null);
        collected[0] = 530;
        times.sample(null);
        assertEquals(30, times.gcMillis);
        assertEquals(1, times.frames);
        assertTrue("a real frame, timed by the system clock", times.lastMs >= 0f && times.lastMs < 1000f);
    }

    @Test
    public void theJvmsCollectorsAreAClock() {
        long before = JvmGcClock.millis();
        assertTrue(before >= 0);
        JvmGcClock.install();
        assertNotNull(FrameTimes.gcClock);
        assertTrue(FrameTimes.gcClock.getAsLong() >= before);
    }

    // ------------------------------------------------------------------------
    // Reset
    // ------------------------------------------------------------------------

    @Test
    public void resetStartsOver() {
        var step = new SimulationStep();
        times.sample(now, step, 10);
        for (int i = 0; i < 9; i++) {
            step.update(SimulationStep.FIXED_DT, dt -> {});
            frame(i == 4 ? 60f : 16f, step, 10 + i);
        }
        assertTrue(times.hitches > 0 && times.capped > 0 && times.cursor > 0 && times.gcMillis > 0);
        long written = times.written;

        times.reset();
        assertEquals(0, times.frames);
        assertEquals(0, times.hitches);
        assertEquals(0, times.capped);
        assertEquals(0f, times.worstMs, 0f);
        assertEquals(-1, times.hitchTick);
        assertEquals(-1, times.gcMillis);
        assertEquals(0, times.cursor);
        assertFalse(times.hasTicks());
        for (float point : times.points) assertEquals(0f, point, 0f);
        for (int count : times.counts) assertEquals(0, count);
        assertEquals("every point changed: a copy of the plot has all of it to redo", written + FrameTimes.POINTS, times.written);

        now += 5_000 * MS; // the reset button was pressed some time into a long frame
        times.sample(now, step, 99);
        assertEquals("the first sample after a reset only starts the clock", 0, times.frames);
        assertEquals(60, times.refreshRate());
    }
}
