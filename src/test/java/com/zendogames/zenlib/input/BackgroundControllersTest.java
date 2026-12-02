package com.zendogames.zenlib.input;

import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.scenes.scene2d.utils.UIUtils;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.zendogames.zenlib.ZenFlag;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.Assert.*;

/**
 * Gamepad startup: a source that blocks in its first call (gdx-controllers loading SDL) must not block
 * the thread that polls it, and {@code ZenFlag.GAMEPADS} off must never reach the source at all.
 * The slow source here blocks until the test opens {@link #gate}.
 */
public class BackgroundControllersTest {

    static final float DT = 1f / 60f;
    static final long TIMEOUT_MS = 5000;

    final FakeController pad = new FakeController();
    final Array<Controller> pads = Array.with((Controller) pad);

    final CountDownLatch entered = new CountDownLatch(1);
    final CountDownLatch gate = new CountDownLatch(1);
    final AtomicInteger calls = new AtomicInteger();
    volatile Thread firstCaller;
    volatile Thread lastCaller;

    /** Like gdx-controllers on a machine with a slow device scan: the first call blocks, the rest are instant. */
    final Supplier<Array<Controller>> slow = () -> {
        lastCaller = Thread.currentThread();
        if (calls.getAndIncrement() == 0) {
            firstCaller = Thread.currentThread();
            entered.countDown();
            await(gate);
        }
        return pads;
    };

    final InputState input = new InputState();

    @Before
    public void setUp() {
        HeadlessApp.install(); // the library logs when the gamepads are ready, and when they fail
    }

    @After
    public void tearDown() {
        gate.countDown(); // never leave a worker blocked
        if (ZenFlag.GAMEPADS.off()) ZenFlag.GAMEPADS.enable();
        HeadlessApp.uninstall();
    }

    // ---- the wrapper ------------------------------------------------------------------------------------

    @Test
    public void answersNoControllersUntilTheFirstCallReturns() {
        var source = new BackgroundControllers(slow);
        assertFalse(source.isReady());
        assertEquals("the first call starts the worker and does not wait", 0, source.get().size);
        await(entered);

        for (int i = 0; i < 100; i++) {
            assertEquals(0, source.get().size);
        }
        assertFalse(source.isReady());
        assertEquals("the blocked source was asked once", 1, calls.get());

        gate.countDown();
        awaitReady(source);
        assertSame(pads, source.get());
    }

    @Test
    public void theFirstCallRunsOnAWorkerAndEveryLaterOneOnTheCaller() throws InterruptedException {
        var source = new BackgroundControllers(slow);
        source.get();
        await(entered);
        assertNotSame(Thread.currentThread(), firstCaller);
        assertEquals("zenlib-gamepads", firstCaller.getName());
        assertTrue("the worker must not keep the JVM alive when the game exits", firstCaller.isDaemon());

        gate.countDown();
        awaitReady(source);
        source.get();
        assertSame(Thread.currentThread(), lastCaller);

        firstCaller.join(TIMEOUT_MS);
        assertFalse("the worker ends once the source is ready", firstCaller.isAlive());
    }

    @Test
    public void aSourceThatIsReadyAtOnceTakesAFrameOrTwo() {
        var source = new BackgroundControllers(FakeController.source(pad));
        assertEquals(0, source.get().size);
        awaitReady(source);
        assertSame(pad, source.get().first());
    }

    @Test
    public void aSourceThatFailsToStartThrowsOnTheCallerEveryTime() {
        var boom = new GdxRuntimeException("Error creating controller manager");
        var source = new BackgroundControllers(() -> { throw boom; });
        assertEquals("the failure is on the worker, not in the first call", 0, source.get().size);

        assertSame("the source's own exception, not a wrapper", boom, awaitFailure(source));
        assertSame(boom, awaitFailure(source));
        assertFalse(source.isReady());
    }

    // ---- through InputState -----------------------------------------------------------------------------

    @Test
    public void inputReadsNoGamepadWhileTheSourceStartsThenPollsIt() {
        input.controllerSource = new BackgroundControllers(slow);
        pad.press(Pad.A);

        for (int i = 0; i < 10; i++) {
            input.step(DT);
            assertFalse(input.now.gamepads[0].connected);
            assertFalse(input.now.gamepads[0].buttons.down(Pad.A.ordinal()));
            input.endFrame();
        }

        gate.countDown();
        long deadline = System.currentTimeMillis() + TIMEOUT_MS;
        while (true) {
            input.step(DT);
            if (input.now.gamepads[0].connected) break;
            input.endFrame();
            assertTrue("the gamepad never appeared", System.currentTimeMillis() < deadline);
            Thread.yield();
        }
        assertTrue("held through startup: a press on the frame the pad appears", input.now.gamepads[0].buttons.pressed(Pad.A.ordinal()));
        assertEquals("fake pad", input.now.gamepads[0].name);
    }

    @Test
    public void inputDropsABackgroundSourceThatFailedToStart() {
        input.controllerSource = new BackgroundControllers(() -> { throw new GdxRuntimeException("Error creating controller manager"); });

        long deadline = System.currentTimeMillis() + TIMEOUT_MS;
        while (input.controllerSource != null) {
            input.step(DT);
            input.endFrame();
            assertTrue("the failure never arrived", System.currentTimeMillis() < deadline);
            Thread.yield();
        }
        input.step(DT); // and the frame goes on without it
        assertFalse(input.now.gamepads[0].connected);
    }

    // ---- ZenFlag.GAMEPADS ------------------------------------------------------------------------------

    @Test
    public void gamepadsFlagOffNeverAsksTheSource() {
        Supplier<Array<Controller>> counting = () -> { calls.incrementAndGet(); return pads; };
        input.controllerSource = counting;
        ZenFlag.GAMEPADS.disable();

        for (int i = 0; i < 3; i++) {
            input.step(DT);
            input.endFrame();
        }
        assertEquals("with the flag off from the start, gdx-controllers is never loaded", 0, calls.get());
        assertSame("the source is kept for when the flag comes back", counting, input.controllerSource);
        assertFalse(input.now.gamepads[0].connected);

        ZenFlag.GAMEPADS.enable();
        input.step(DT);
        assertEquals(1, calls.get());
        assertTrue(input.now.gamepads[0].connected);
    }

    @Test
    public void gamepadsFlagGoingOffReleasesWhatAPadHeld() {
        input.controllerSource = FakeController.source(pad);
        pad.press(Pad.A).axis(PadAxis.LEFT_X, 1f);
        input.step(DT);
        assertTrue(input.now.gamepads[0].buttons.down(Pad.A.ordinal()));
        input.endFrame();

        ZenFlag.GAMEPADS.disable();
        input.step(DT);
        var gamepad = input.now.gamepads[0];
        assertFalse(gamepad.connected);
        assertTrue(gamepad.buttons.released(Pad.A.ordinal()));
        assertFalse(gamepad.buttons.down(Pad.A.ordinal()));
        assertEquals(0f, gamepad.axes[PadAxis.LEFT_X.ordinal()], 0f);
    }

    // ---- the platform choice ---------------------------------------------------------------------------

    @Test
    public void onlyWindowsDesktopStartsItsControllersInTheBackground() {
        HeadlessApp.install(ApplicationType.Desktop);
        assertEquals(UIUtils.isWindows, InputState.platformControllers() instanceof BackgroundControllers);

        HeadlessApp.install(ApplicationType.WebGL);
        var web = InputState.platformControllers();
        assertNotNull(web);
        assertFalse("the web backend has no blocking start and no threads", web instanceof BackgroundControllers);

        HeadlessApp.install(ApplicationType.HeadlessDesktop);
        assertNull(InputState.platformControllers());
    }

    // ---- helpers ---------------------------------------------------------------------------------------

    /** Polls like the render thread does, until the source is ready. */
    static void awaitReady(BackgroundControllers source) {
        long deadline = System.currentTimeMillis() + TIMEOUT_MS;
        while (!source.isReady()) {
            assertTrue("the source never became ready", System.currentTimeMillis() < deadline);
            source.get();
            Thread.yield();
        }
    }

    /** Polls until the source throws, and returns what it threw. */
    static RuntimeException awaitFailure(BackgroundControllers source) {
        long deadline = System.currentTimeMillis() + TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            try {
                source.get();
            } catch (RuntimeException e) {
                return e;
            }
            Thread.yield();
        }
        throw new AssertionError("the source never failed");
    }

    static void await(CountDownLatch latch) {
        try {
            assertTrue("timed out", latch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }
}
