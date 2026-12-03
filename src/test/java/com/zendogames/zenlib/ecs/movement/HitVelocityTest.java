package com.zendogames.zenlib.ecs.movement;

import com.github.tommyettinger.gdcrux.PointI2;
import com.zendogames.zenlib.collision.shapes.CollisionRect;
import com.zendogames.zenlib.ecs.components.Mover;
import com.zendogames.zenlib.ecs.movement.MoveStepTest.Hero;
import com.zendogames.zenlib.ecs.movement.topdown.TopDownMotion;
import com.zendogames.zenlib.ecs.movement.topdown.TopDownTuning;
import org.junit.Test;

import static com.zendogames.zenlib.ecs.movement.MoveStepTest.*;
import static org.junit.Assert.*;

/**
 * {@code Mover.xHitVel} / {@code yHitVel}: the velocity an axis had when it was stopped, which the
 * stop itself zeroes before any responder or {@code onHit} callback can read it. It is there on the
 * tick of the hit only, however the mover came to be stopped: walked into the blocker by the sweep,
 * or arrived exactly flush and reported by the platformer's push or landing.
 */
public class HitVelocityTest {

    static final float RUN = 12 * UNIT; // player(16): 192 px/s

    @Test
    public void aSweptBlockKeepsTheSpeedItHadForTheTickOfTheHit() {
        var world = new ScriptedWorld().solid(130, 0, 10, 100);
        var mover = new Mover(Motion.NONE, 90f, 0f);
        var pos   = new PointI2(100, 10);
        var shape = new CollisionRect(0, 0, 8, 8);

        int hitTick = -1;
        for (int i = 0; i < 40 && hitTick < 0; i++) {
            MoveStep.step(mover, pos, shape, NONE, world, DT);
            if (mover.xHit != 0) hitTick = i;
            else assertEquals("tick " + i, 0f, mover.xHitVel, 0f);
        }
        assertTrue(hitTick > 0);
        assertEquals(+1, mover.xHit);
        assertEquals("stopped", 0f, mover.xVel, 0f);
        assertEquals("but this is how fast it was going", 90f, mover.xHitVel, 0f);
        assertEquals(0f, mover.yHitVel, 0f);

        MoveStep.step(mover, pos, shape, NONE, world, DT);
        assertEquals("the tick after: no hit, no speed", 0, mover.xHit);
        assertEquals(0f, mover.xHitVel, 0f);
    }

    @Test
    public void theSpeedIsSignedLikeTheHit() {
        var world = new ScriptedWorld().solid(60, 0, 10, 100).solid(0, 0, 200, 4);
        var mover = new Mover(Motion.NONE, -90f, -45f);
        var pos   = new PointI2(100, 10);
        var shape = new CollisionRect(0, 0, 8, 8);

        float xHitVel = 0, yHitVel = 0;
        for (int i = 0; i < 60; i++) {
            MoveStep.step(mover, pos, shape, NONE, world, DT);
            if (mover.xHit != 0) xHitVel = mover.xHitVel;
            if (mover.yHit != 0) yHitVel = mover.yHitVel;
        }
        assertEquals(-90f, xHitVel, 0f);
        assertEquals(-45f, yHitVel, 0f);
    }

    /**
     * A runner reaches a wall at full speed from every sub-pixel phase: some arrive by trying the
     * blocked pixel, some land exactly flush and are reported by the push. Both read the run speed
     * on the tick of the hit, and nothing on the ticks of pushing that follow.
     */
    @Test
    public void aPlatformerReadsItsRunSpeedHoweverItArrivesAtTheWall() {
        for (int start = 60; start < 76; start++) {
            var hero = new Hero(floorWorld().solid(130, 0, 10, 100), start, FLOOR_TOP);
            hero.tick(NONE);

            int hitTick = -1;
            for (int i = 0; i < 60 && hitTick < 0; i++) {
                hero.tick(RIGHT);
                if (hero.mover.xHit != 0) hitTick = i;
            }
            assertTrue("from " + start, hitTick > 0);
            assertEquals("from " + start, 122, hero.pos.x);
            assertEquals("from " + start, RUN, hero.mover.xHitVel, 0.01f);
            assertEquals("from " + start, 0f, hero.mover.xVel, 0f);

            for (int i = 0; i < 5; i++) {
                hero.tick(RIGHT);
                assertEquals("from " + start + ": pushing is still a hit", +1, hero.mover.xHit);
                assertEquals("from " + start + ": at no speed", 0f, hero.mover.xHitVel, 0f);
            }
        }
    }

    /** Falling 1 px per tick the hero lands by arriving flush, where the sweep sees no block; the landing still carries the fall speed. */
    @Test
    public void aLandingReadsTheFallSpeedHoweverItArrives() {
        for (int height = 6; height < 60; height++) {
            var hero = new Hero(floorWorld(), 100, FLOOR_TOP + height);
            float before = 0;
            for (int i = 0; i < 200 && !hero.p.landed; i++) {
                before = hero.mover.yVel;
                hero.tick(NONE);
            }
            assertTrue("from " + height, hero.p.landed);
            assertEquals("from " + height, FLOOR_TOP, hero.pos.y);
            assertEquals("from " + height, -1, hero.mover.yHit);
            assertEquals("from " + height, 0f, hero.mover.yVel, 0f);

            // the speed going into the landing tick, plus at most that tick's gravity
            float tickOfGravity = -hero.p.tuning.gravity() * hero.p.tuning.fallGravityMultiplier() * DT;
            assertTrue("from " + height + ": falling when it landed", before < -30f);
            assertTrue("from " + height + ": " + hero.mover.yHitVel + " after " + before,
                    hero.mover.yHitVel <= before && hero.mover.yHitVel >= before - tickOfGravity - 0.01f);
        }
    }

    @Test
    public void standingStillReportsNoImpact() {
        var hero = standingHero(floorWorld());
        for (int i = 0; i < 10; i++) {
            hero.tick(NONE);
            assertEquals("tick " + i, 0f, hero.mover.xHitVel, 0f);
            assertTrue("tick " + i + ": resting on the floor is a tick of gravity at most", Math.abs(hero.mover.yHitVel) < 40f);
        }
    }

    @Test
    public void aTopDownMoverReadsItsSpeedAtAWall() {
        var world  = new ScriptedWorld().solid(130, 0, 10, 100);
        var tuning = new TopDownTuning(UNIT, 6, 0.1f, 0.1f);
        var mover  = new Mover(new TopDownMotion(tuning));
        var pos    = new PointI2(60, 10);
        var shape  = new CollisionRect(0, 0, 8, 8);

        float hitVel = 0;
        for (int i = 0; i < 120 && hitVel == 0; i++) {
            MoveStep.step(mover, pos, shape, RIGHT, world, DT);
            if (mover.xHit != 0) hitVel = mover.xHitVel;
        }
        assertEquals(122, pos.x);
        assertEquals(6 * UNIT, hitVel, 0.01f);
    }
}
