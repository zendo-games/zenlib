package com.zendogames.zenlib.ecs.movement;

import com.github.tommyettinger.gdcrux.PointI2;
import com.zendogames.zenlib.collision.shapes.CollisionRect;
import com.zendogames.zenlib.ecs.components.Mover;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerMode;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerMotion;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerTuning;
import com.zendogames.zenlib.ecs.movement.topdown.TopDownMotion;
import com.zendogames.zenlib.ecs.movement.topdown.TopDownTuning;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Set;

import static com.zendogames.zenlib.ecs.movement.MoveStepTest.*;
import static org.junit.Assert.*;

/**
 * {@code set(other)} on {@code Mover}, {@code PlatformerMotion} and {@code TopDownMotion}: a copy
 * that steps exactly as the original would, for a preview, an AI's look ahead or a rewind. The
 * reflection tests are the guard for later: a field added to one of the three and left out of its
 * {@code set} fails here, by name.
 */
public class MoverCopyTest {

    /** Fields {@code Mover.set} leaves alone on purpose: the motion is the mover's own, the callbacks are its owner's. */
    static final Set<String> MOVER_KEEPS = Set.of("motion", "onHitX", "onHitY");

    // ------------------------------------------------------------------------
    // Every field is copied
    // ------------------------------------------------------------------------

    @Test
    public void moverSetCopiesEveryFieldButTheMotionAndTheCallbacks() throws Exception {
        var from = new Mover(Motion.NONE);
        var to   = new Mover(new TopDownMotion(new TopDownTuning(UNIT, 6, 0.1f, 0.1f)));
        Mover.HitCallback keep = (entity, mover, dir) -> {};
        to.onHitX = keep;
        from.onHitX = (entity, mover, dir) -> {};
        from.onHitY = (entity, mover, dir) -> {};
        var toMotion = to.motion;
        fill(from, MOVER_KEEPS);

        assertSame("chains", to, to.set(from));

        assertCopied(from, to, MOVER_KEEPS);
        assertSame(toMotion, to.motion);
        assertSame(keep, to.onHitX);
        assertNull(to.onHitY);
    }

    @Test
    public void platformerMotionSetCopiesEveryField() throws Exception {
        var from = new PlatformerMotion(PlatformerTuning.ballistic(UNIT));
        var to   = new PlatformerMotion(PlatformerTuning.player(UNIT));
        fill(from, Set.of());
        from.mode       = PlatformerMode.LEDGE;
        from.resumeMode = PlatformerMode.BALLISTIC;

        assertSame("chains", to, to.set(from));

        assertCopied(from, to, Set.of());
        assertSame(from.tuning, to.tuning);
        assertSame(PlatformerMode.LEDGE, to.mode);
        assertSame(PlatformerMode.BALLISTIC, to.resumeMode);
    }

    @Test
    public void topDownMotionSetCopiesEveryField() throws Exception {
        var from = new TopDownMotion(new TopDownTuning(UNIT, 3, 0.2f, 0.2f));
        var to   = new TopDownMotion(new TopDownTuning(UNIT, 6, 0.1f, 0.1f));
        fill(from, Set.of());

        assertSame("chains", to, to.set(from));

        assertCopied(from, to, Set.of());
        assertSame(from.tuning, to.tuning);
    }

    /** Gives every primitive instance field a value of its own that is not the default, so a field left out of a copy shows. */
    private static void fill(Object target, Set<String> skip) throws Exception {
        int n = 1;
        for (var field : instanceFields(target, skip)) {
            var type = field.getType();
            if      (type == float.class)   field.setFloat(target, n + 0.5f);
            else if (type == int.class)     field.setInt(target, n);
            else if (type == boolean.class) field.setBoolean(target, true);
            n++;
        }
    }

    private static void assertCopied(Object from, Object to, Set<String> skip) throws Exception {
        for (var field : instanceFields(from, skip)) {
            var expected = field.get(from);
            var actual   = field.get(to);
            if (field.getType().isPrimitive()) assertEquals(field.getName(), expected, actual);
            else                               assertSame(field.getName(), expected, actual);
        }
    }

    private static Field[] instanceFields(Object target, Set<String> skip) {
        return java.util.Arrays.stream(target.getClass().getDeclaredFields())
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .filter(field -> !skip.contains(field.getName()))
                .peek(field -> field.setAccessible(true))
                .toArray(Field[]::new);
    }

    // ------------------------------------------------------------------------
    // A copy steps as the original does
    // ------------------------------------------------------------------------

    /** The intents of a short run with everything in it: a jump, a cut, steering both ways, a dash, a wall. */
    private static MoveIntent script(int tick) {
        if (tick <  10) return RIGHT;
        if (tick == 10) return new MoveIntent(1, 0, true, true, false);
        if (tick <  20) return new MoveIntent(1, 0, false, true, false);
        if (tick <  40) return RIGHT;
        if (tick == 40) return DASH_RIGHT;
        if (tick <  70) return RIGHT;
        if (tick == 70) return new MoveIntent(1, 0, true, true, false);
        if (tick < 100) return LEFT;
        return NONE;
    }

    @Test
    public void aCopiedPlatformerStepsExactlyAsTheOriginalFromAnyTick() {
        var world = floorWorld().solid(200, 0, 20, 120).platform(120, 60, 40);
        var shape = new CollisionRect(0, 0, 8, 16);

        for (int copyAt = 0; copyAt < 120; copyAt += 7) {
            var mover = new Mover(new PlatformerMotion(PlatformerTuning.player(UNIT)));
            var pos   = new PointI2(100, FLOOR_TOP);
            for (int tick = 0; tick < copyAt; tick++) MoveStep.step(mover, pos, shape, script(tick), world, DT);

            var ghost    = new Mover(new PlatformerMotion(PlatformerTuning.ballistic(UNIT)));
            var ghostPos = new PointI2(pos);
            ghost.set(mover);
            ghost.motion(PlatformerMotion.class).set(mover.motion(PlatformerMotion.class));

            for (int tick = copyAt; tick < 140; tick++) {
                MoveStep.step(mover, pos,      shape, script(tick), world, DT);
                MoveStep.step(ghost, ghostPos, shape, script(tick), world, DT);
                var at = "copied at " + copyAt + ", tick " + tick;
                assertEquals(at, pos, ghostPos);
                assertEquals(at, mover.xVel, ghost.xVel, 0f);
                assertEquals(at, mover.yVel, ghost.yVel, 0f);
                assertSame(at, mover.motion(PlatformerMotion.class).mode, ghost.motion(PlatformerMotion.class).mode);
            }
        }
    }

    @Test
    public void steppingTheCopyLeavesTheOriginalAlone() {
        var world = floorWorld();
        var shape = new CollisionRect(0, 0, 8, 16);
        var mover = new Mover(new PlatformerMotion(PlatformerTuning.player(UNIT)));
        var pos   = new PointI2(100, FLOOR_TOP);
        for (int tick = 0; tick < 12; tick++) MoveStep.step(mover, pos, shape, script(tick), world, DT);
        float xVel = mover.xVel, yVel = mover.yVel;
        var mode = mover.motion(PlatformerMotion.class).mode;

        var ghost    = new Mover(new PlatformerMotion(PlatformerTuning.player(UNIT)));
        var ghostPos = new PointI2(pos);
        ghost.set(mover);
        ghost.motion(PlatformerMotion.class).set(mover.motion(PlatformerMotion.class));
        for (int tick = 12; tick < 100; tick++) MoveStep.step(ghost, ghostPos, shape, script(tick), world, DT);

        assertEquals(xVel, mover.xVel, 0f);
        assertEquals(yVel, mover.yVel, 0f);
        assertSame(mode, mover.motion(PlatformerMotion.class).mode);
        assertNotEquals(pos, ghostPos);
    }
}
