package com.zendogames.zenlib;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;

import static org.junit.Assert.*;

/**
 * With no libGDX application (a game's headless tests, a tool) the log goes to the standard streams
 * instead of failing on a null {@code Gdx.app}, so anything that logs can run: setting a flag
 * most of all, which is how a test switches on {@code DEBUG_FRAME_POOL} or a {@code LOG_*} channel.
 */
public class HeadlessLogTest {

    private Application app;
    private Graphics graphics;
    private PrintStream out, err;
    private final ByteArrayOutputStream printed = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errors  = new ByteArrayOutputStream();

    @Before
    public void noApplication() {
        app = Gdx.app;
        graphics = Gdx.graphics;
        out = System.out;
        err = System.err;
        Gdx.app = null;
        Gdx.graphics = null;
        System.setOut(new PrintStream(printed, true));
        System.setErr(new PrintStream(errors, true));
    }

    @After
    public void putBack() {
        System.setOut(out);
        System.setErr(err);
        Gdx.app = app;
        Gdx.graphics = graphics;
        ZenFlag.DEBUG_FRAME_POOL.reset();
        ZenFlag.LOG_DEBUG.reset();
        ZenFlag.LOG_INFO.reset();
    }

    @Test
    public void infoAndDebugGoToStandardOut() {
        Log.info("Test", "hello %d", 7);
        assertTrue(printed.toString(), printed.toString().contains("Test: hello 7"));
        var line = printed.toString().strip();
        assertTrue("stamped with the time and frame 0: " + line, line.startsWith("[") && line.endsWith("#0] Test: hello 7"));
        assertEquals("", errors.toString());

        printed.reset();
        Log.debug("Test", "quiet");
        assertEquals("LOG_DEBUG is off by default", "", printed.toString());
    }

    @Test
    public void warnAndErrorGoToStandardError() {
        Log.warn("Test", "careful");
        Log.error("Test", "broken %s", "thing");
        assertTrue(errors.toString(), errors.toString().contains("Test: WARN: careful"));
        assertTrue(errors.toString(), errors.toString().contains("Test: ERROR: broken thing"));
        assertEquals("", printed.toString());
    }

    @Test
    public void aFlagCanBeSetWithNoApplication() {
        assertTrue(ZenFlag.DEBUG_FRAME_POOL.off());
        assertTrue(ZenFlag.DEBUG_FRAME_POOL.set(true));
        assertTrue(ZenFlag.DEBUG_FRAME_POOL.on());
        assertTrue("and says so: " + printed, printed.toString().contains("Flag: DEBUG_FRAME_POOL=true"));

        assertFalse(ZenFlag.DEBUG_FRAME_POOL.toggle());
        assertTrue(ZenFlag.DEBUG_FRAME_POOL.off());
    }

    @Test
    public void resetPutsAFlagBackWithoutALogLine() {
        ZenFlag.LOG_DEBUG.set(true);
        printed.reset();

        ZenFlag.LOG_DEBUG.reset();
        assertTrue(ZenFlag.LOG_DEBUG.off());
        assertEquals("", printed.toString());
    }

    @Test
    public void aSilencedChannelPrintsNothing() {
        ZenFlag.LOG_INFO.set(false);
        printed.reset();
        Log.info("Test", "unheard");
        assertEquals("", printed.toString());
    }

    @Test
    public void aLineThatIsNotAFormatStillPrints() {
        Log.info("Test", "100% of it");
        assertTrue(printed.toString(), printed.toString().contains("Test: 100% of it"));
    }
}
