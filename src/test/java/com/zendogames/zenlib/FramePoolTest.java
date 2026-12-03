package com.zendogames.zenlib;

import com.badlogic.gdx.utils.GdxRuntimeException;
import org.junit.Before;
import org.junit.Test;

import static com.zendogames.zenlib.FramePool.*;
import static org.junit.Assert.*;

/**
 * The frame pool outside a {@code ZenGame}: {@code resetAll} is public for whatever steps a world
 * itself, and {@code mark} / {@code release} free a block's scratch before the frame ends, for code
 * that runs many times in one frame (a look ahead that steps a mover a few hundred ticks).
 */
public class FramePoolTest {

    @Before
    public void emptyPool() {
        FramePool.resetAll();
    }

    private static int activeOfEveryType() {
        int active = 0;
        for (var type : FramePool.types()) active += FramePool.active(type);
        return active;
    }

    @Test
    public void resetAllFreesEverythingAndIsCallableFromOutside() {
        vec2();
        pi2();
        rect();
        assertEquals(3, activeOfEveryType());

        FramePool.resetAll();
        assertEquals(0, activeOfEveryType());
        assertEquals(0, FramePool.mark());
    }

    @Test
    public void releaseFreesWhatWasObtainedSinceTheMarkOfEveryType() {
        var kept = vec2(1, 2);
        int mark = FramePool.mark();
        vec2();
        pi2();
        pi2();
        rect();
        assertEquals(2, FramePool.active(VEC2));
        assertEquals(2, FramePool.active(PI2));
        assertEquals(1, FramePool.active(RECT));

        FramePool.release(mark);
        assertEquals("the one from before the mark stays", 1, FramePool.active(VEC2));
        assertEquals(0, FramePool.active(PI2));
        assertEquals(0, FramePool.active(RECT));
        assertEquals(mark, FramePool.mark());
        assertEquals(1f, kept.x, 0f);
        assertEquals(2f, kept.y, 0f);
    }

    @Test
    public void releasedObjectsAreHandedOutAgain() {
        int mark = FramePool.mark();
        var first = pi2(1, 1);
        FramePool.release(mark);
        assertSame("the same object, no allocation", first, pi2());

        // which is what keeps a loop of blocks flat: the pool is as big after a thousand as after one
        int afterOne = 0;
        for (int i = 0; i < 1000; i++) {
            int inner = FramePool.mark();
            pi2();
            pi2();
            vec2();
            FramePool.release(inner);
            if (i == 0) afterOne = FramePool.free(PI2) + FramePool.active(PI2);
        }
        assertEquals(1, FramePool.active(PI2));
        assertEquals(afterOne, FramePool.free(PI2) + FramePool.active(PI2));
    }

    @Test
    public void marksNest() {
        int outer = FramePool.mark();
        vec2();
        int inner = FramePool.mark();
        vec2();
        vec2();
        FramePool.release(inner);
        assertEquals(1, FramePool.active(VEC2));
        vec2();
        FramePool.release(outer);
        assertEquals(0, FramePool.active(VEC2));
    }

    @Test
    public void releasingWithNothingObtainedDoesNothing() {
        vec2();
        int mark = FramePool.mark();
        FramePool.release(mark);
        FramePool.release(mark);
        assertEquals(1, FramePool.active(VEC2));
    }

    @Test
    public void aMarkFromBeforeAResetIsRefused() {
        vec2();
        vec2();
        int stale = FramePool.mark();
        FramePool.resetAll();

        var e = assertThrows(GdxRuntimeException.class, () -> FramePool.release(stale));
        assertTrue(e.getMessage(), e.getMessage().contains("before a reset"));
        assertThrows(GdxRuntimeException.class, () -> FramePool.release(-1));
    }

    @Test
    public void aResetAfterAReleaseStillFreesTheRest() {
        vec2();
        int mark = FramePool.mark();
        vec2();
        FramePool.release(mark);
        FramePool.resetAll();
        assertEquals(0, FramePool.active(VEC2));
        assertEquals(0, FramePool.mark());
    }
}
