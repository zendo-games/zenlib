package com.zendogames.zenlib;

import com.badlogic.gdx.Gdx;

import static com.zendogames.zenlib.ZenFlag.*;

/**
 * The library's log lines, stamped and gated by the {@code LOG_*} flags. They go through the libGDX
 * application; without one (a headless test, a tool) they go to the standard streams instead, so
 * nothing that logs needs an application to run.
 */
public class Log {

    public static void info(String tag, String msg, Object... args) {
        if (LOG_INFO.off()) return;
        out(tag + ": " + format(msg, args));
    }

    /** Logs only while {@code channel} is enabled, eg. a game's LOG_SENSOR flag. */
    public static void info(Flag channel, String tag, String msg, Object... args) {
        if (channel.off()) return;
        info(tag, msg, args);
    }

    public static void debug(String tag, String msg, Object... args) {
        if (LOG_DEBUG.off()) return;
        out(tag + ": " + format(msg, args));
    }

    public static void warn(String tag, String msg, Object... args) {
        if (LOG_WARN.off()) return;
        err(tag + ": WARN: " + format(msg, args));
    }

    /** Errors are never gated by a flag. */
    public static void error(String tag, String msg, Object... args) {
        err(tag + ": ERROR: " + format(msg, args));
    }

    private static void out(String line) {
        if (Gdx.app != null) Gdx.app.log(stamp(), line);
        else                 System.out.println("[" + stamp() + "] " + line);
    }

    private static void err(String line) {
        if (Gdx.app != null) Gdx.app.error(stamp(), line);
        else                 System.err.println("[" + stamp() + "] " + line);
    }

    /**
     * Produce a consistent timestamp string. libGDX prints its 'tag' argument first,
     * so the stamp goes there to keep lines aligned: "[   12.345 #742] Flag: SHOW_IMGUI=true"
     */
    private static String stamp() {
        var frame = (Gdx.graphics != null) ? Gdx.graphics.getFrameId() : 0;
        return "%8.3f #%d".formatted(Time.secondsSinceStart(), frame);
    }

    private static String format(String msg, Object... args) {
        return (args.length == 0) ? msg : msg.formatted(args);
    }
}
