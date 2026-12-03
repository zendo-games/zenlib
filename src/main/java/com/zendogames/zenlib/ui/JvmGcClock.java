package com.zendogames.zenlib.ui;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;

/**
 * Garbage collection time for {@link FrameTimes}, from the JVM's management beans. <b>Desktop only</b>:
 * {@code java.lang.management} is not in TeaVM's class library, so a web build must never reach this
 * class. Nothing in the library refers to it; the desktop launcher does, once:
 * <pre>{@code
 * JvmGcClock.install();   // in the lwjgl3 launcher's main, or in init() of a desktop-only game
 * }</pre>
 */
public final class JvmGcClock {

    /** Asked for once: the JVM builds a new list on every call, and the collectors do not change. */
    private static final List<GarbageCollectorMXBean> COLLECTORS = ManagementFactory.getGarbageCollectorMXBeans();

    private JvmGcClock() {}

    /** Makes this the {@link FrameTimes#gcClock}. */
    public static void install() {
        FrameTimes.gcClock = JvmGcClock::millis;
    }

    /** Milliseconds every collector has spent collecting so far. */
    public static long millis() {
        long millis = 0;
        for (int i = 0; i < COLLECTORS.size(); i++) {
            millis += Math.max(0, COLLECTORS.get(i).getCollectionTime());
        }
        return millis;
    }
}
