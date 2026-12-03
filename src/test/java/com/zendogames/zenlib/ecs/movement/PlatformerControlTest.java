package com.zendogames.zenlib.ecs.movement;

import com.zendogames.zenlib.ecs.movement.MoveStepTest.Hero;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerMode;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerMotion;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerTuning;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerTuning.Abilities;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerTuning.Abilities.LedgeGrab;
import org.junit.Test;

import static com.zendogames.zenlib.ecs.movement.MoveStepTest.*;
import static org.junit.Assert.*;

/**
 * What a game controls about a platformer mover from outside its modes: switching the wall jump
 * off, the ledge (jump height, the room a grab needs, letting go), and holding the mover still.
 * Same rig as {@link MoveStepTest}: an 8x16 hero, 16 px units, a {@link ScriptedWorld}.
 */
public class PlatformerControlTest {

    static final PlatformerTuning PLAYER = PlatformerTuning.player(UNIT);

    static PlatformerTuning withAbilities(Abilities abilities) {
        return PLAYER.withAbilities(abilities);
    }

    static Hero hero(ScriptedWorld world, int x, int y, PlatformerTuning tuning) {
        return new Hero(world, x, y, new PlatformerMotion(tuning));
    }

    // ------------------------------------------------------------------------
    // Wall jump
    // ------------------------------------------------------------------------

    /** Every ability of {@code Abilities.all()} but the wall jump. */
    static final Abilities NO_WALL_JUMP = new Abilities(6, 0, 0.2f, LedgeGrab.PUSH, 0.25f, 0.1f, 40, 0.2f, 0.4f);

    @Test
    public void aWallJumpSpeedOfZeroSwitchesTheWallJumpOff() {
        var hero = hero(wallWorld(), 100, 300, withAbilities(NO_WALL_JUMP));
        hero.ticks(40, RIGHT); // sliding down the wall, long past the coyote time
        assertEquals(+1, hero.p.wallDir);

        hero.tick(new MoveIntent(1, 0, true, true, false));
        assertFalse("no jump off the wall", hero.p.jumped);
        assertTrue("still going down", hero.mover.yVel < 0);
        assertEquals("no kick away from it", 0f, hero.mover.xVel, 0f);
        assertEquals("still against it", 100, hero.pos.x);
    }

    @Test
    public void theWallSlideStaysWithoutTheWallJump() {
        var hero = hero(wallWorld(), 100, 300, withAbilities(NO_WALL_JUMP));
        hero.ticks(40, RIGHT);
        assertEquals(-NO_WALL_JUMP.wallSlideSpeed() * UNIT, hero.mover.yVel, 0.01f);
    }

    @Test
    public void theWallJumpIsThereWithASpeed() {
        var hero = hero(wallWorld(), 100, 300, PLAYER);
        hero.ticks(40, RIGHT);
        hero.tick(new MoveIntent(1, 0, true, true, false));
        assertTrue(hero.p.jumped);
        assertTrue("kicked away from the wall", hero.mover.xVel < 0);
    }

    // ------------------------------------------------------------------------
    // Ledge: the jump
    // ------------------------------------------------------------------------

    @Test
    public void aJumpFromALedgeRisesAsFarAsOneFromTheGround() {
        int fromTheGround = standingHero(floorWorld()).jumpAndMeasureRise();

        var hero = new Hero(ledgeWorld(), 100, LEDGE_Y - 16 + 2);
        hero.tick(RIGHT);
        assertSame(PlatformerMode.LEDGE, hero.p.mode);
        int startY = hero.pos.y;
        int maxY = startY;
        hero.tick(JUMP_PRESS);
        for (int i = 0; i < 60; i++) { // straight up and back down past the ledge: nothing is held but the jump
            hero.tick(JUMP_HOLD);
            maxY = Math.max(maxY, hero.pos.y);
        }

        assertEquals(5 * UNIT, fromTheGround);
        assertEquals("the ledge jump is the same jump", fromTheGround, maxY - startY);
    }

    // ------------------------------------------------------------------------
    // Ledge: room above it
    // ------------------------------------------------------------------------

    /** The hero in reach of the ledge of {@link MoveStepTest#ledgeWorld()}, pushing into it for one tick. */
    static Hero reachFor(ScriptedWorld world, PlatformerTuning tuning) {
        var hero = hero(world, 100, LEDGE_Y - 16 + 2, tuning);
        hero.tick(RIGHT);
        return hero;
    }

    static PlatformerTuning headroom(float bodies) {
        return withAbilities(Abilities.all().withLedgeHeadroom(bodies));
    }

    @Test
    public void theDefaultHeadroomIsTheMoversOwnHeight() {
        assertEquals(1f, Abilities.all().ledgeHeadroom(), 0f);
        assertEquals(1f, new Abilities(6, 20, 0.2f, LedgeGrab.PUSH, 0.25f, 0.1f, 40, 0.2f, 0.4f).ledgeHeadroom(), 0f);
        assertSame(PlatformerMode.LEDGE, reachFor(ledgeWorld(), PLAYER).p.mode);
    }

    @Test
    public void theLipBetweenTwoStackedBlocksIsNotALedge() {
        // a second block 6 px above the first: a clear pixel above the lip, no room to stand
        var world = ledgeWorld().solid(108, LEDGE_Y + 6, 40, 40);
        assertSame(PlatformerMode.PLAYER, reachFor(world, PLAYER).p.mode);
    }

    @Test
    public void aLedgeUnderAnOverhangIsNotALedge() {
        // a slab over the hanging body itself: nowhere to pull up through
        var world = ledgeWorld().solid(92, LEDGE_Y + 8, 16, 8);
        assertSame(PlatformerMode.PLAYER, reachFor(world, PLAYER).p.mode);
    }

    @Test
    public void somethingStandingOnTheLedgeTakesItsRoom() {
        var world = ledgeWorld().solid(110, LEDGE_Y, 8, 16);
        assertSame(PlatformerMode.PLAYER, reachFor(world, PLAYER).p.mode);
    }

    @Test
    public void roomOneBodyWidthIntoTheLedgeIsEnough() {
        // the hero is 8 wide and the wall face is at 108: 116 on is past the room it needs
        var world = ledgeWorld().solid(116, LEDGE_Y, 8, 16);
        assertSame(PlatformerMode.LEDGE, reachFor(world, PLAYER).p.mode);
    }

    @Test
    public void headroomIsMeasuredInBodyHeights() {
        var world = ledgeWorld().solid(108, LEDGE_Y + 6, 40, 40); // 6 px of room
        assertSame("a quarter of 16 px fits", PlatformerMode.LEDGE,  reachFor(world, headroom(0.25f)).p.mode);
        assertSame("half of it does not",     PlatformerMode.PLAYER, reachFor(world, headroom(0.5f)).p.mode);
    }

    @Test
    public void noHeadroomTakesAnyLipWithAClearPixel() {
        var stacked = ledgeWorld().solid(108, LEDGE_Y + 6, 40, 40);
        assertSame(PlatformerMode.LEDGE, reachFor(stacked, headroom(0f)).p.mode);

        var occupied = ledgeWorld().solid(110, LEDGE_Y + 1, 8, 16);
        assertSame(PlatformerMode.LEDGE, reachFor(occupied, headroom(0f)).p.mode);
    }

    @Test
    public void theHeadroomIsCheckedOnTheLeftToo() {
        // mirrored: a block to the left whose right face is at 100, the hero flush against it
        var open    = new ScriptedWorld().solid(60, 0, 40, LEDGE_Y);
        var blocked = new ScriptedWorld().solid(60, 0, 40, LEDGE_Y).solid(92, LEDGE_Y, 8, 16);

        var hero = hero(open, 100, LEDGE_Y - 16 + 2, PLAYER);
        hero.tick(LEFT);
        assertSame(PlatformerMode.LEDGE, hero.p.mode);

        hero = hero(blocked, 100, LEDGE_Y - 16 + 2, PLAYER);
        hero.tick(LEFT);
        assertSame(PlatformerMode.PLAYER, hero.p.mode);
    }

    // ------------------------------------------------------------------------
    // Ledge: letting go from outside
    // ------------------------------------------------------------------------

    @Test
    public void releaseEndsALedgeHangAndLocksTheRegrab() {
        var hero = reachFor(ledgeWorld(), PLAYER);
        assertSame(PlatformerMode.LEDGE, hero.p.mode);

        assertTrue(hero.p.release());
        assertSame(PlatformerMode.PLAYER, hero.p.mode);
        assertEquals(PLAYER.abilities().ledgeRegrabTime(), hero.p.ledgeRegrabLock, 0f);

        hero.ticks(3, RIGHT); // still pushing into the wall
        assertSame("no regrab on the way past", PlatformerMode.PLAYER, hero.p.mode);
        assertTrue("falling", hero.pos.y < LEDGE_Y - 16);
    }

    @Test
    public void releaseWithNothingToEndSaysSo() {
        var hero = standingHero(floorWorld());
        assertFalse(hero.p.release());
        assertSame(PlatformerMode.PLAYER, hero.p.mode);
        assertEquals(0f, hero.p.ledgeRegrabLock, 0f);
    }

    // ------------------------------------------------------------------------
    // Hold
    // ------------------------------------------------------------------------

    @Test
    public void aHeldMoverStaysWhereItIsWhateverItIsTold() {
        var hero = standingHero(floorWorld());
        hero.ticks(10, RIGHT); // running
        int x = hero.pos.x;

        hero.p.hold();
        assertTrue(hero.p.isHeld());
        assertSame(PlatformerMode.HELD, hero.p.mode);
        hero.ticks(30, new MoveIntent(1, 0, true, true, true)); // run, jump and dash
        assertEquals(x, hero.pos.x);
        assertEquals(FLOOR_TOP, hero.pos.y);
        assertEquals(0f, hero.mover.xVel, 0f);
        assertEquals(0f, hero.mover.yVel, 0f);
        assertFalse(hero.p.jumped);
        assertSame(PlatformerMode.HELD, hero.p.mode);
    }

    @Test
    public void aHeldMoverHangsInTheAir() {
        var hero = new Hero(floorWorld(), 100, 200);
        hero.ticks(10, NONE);
        assertTrue("falling", hero.mover.yVel < 0);
        int y = hero.pos.y;

        hero.p.hold();
        hero.ticks(30, NONE);
        assertEquals("no gravity while held", y, hero.pos.y);
        assertEquals(0f, hero.mover.yVel, 0f);
        assertEquals(0f, hero.mover.yAccel, 0f);
        assertEquals("and nothing is reported hit", 0, hero.mover.yHit);
        assertEquals(0, hero.world.blocks);

        assertTrue(hero.p.release());
        assertFalse(hero.p.isHeld());
        assertSame(PlatformerMode.PLAYER, hero.p.mode);
        hero.ticks(5, NONE);
        assertTrue("falls again, from rest", hero.pos.y < y);
    }

    @Test
    public void aTimedHoldEndsOnItsOwn() {
        var hero = standingHero(floorWorld());
        hero.p.hold(0.1f); // 6 ticks
        hero.ticks(5, RIGHT);
        assertTrue(hero.p.isHeld());
        assertEquals(100, hero.pos.x);

        hero.ticks(2, RIGHT);
        assertFalse(hero.p.isHeld());
        assertSame(PlatformerMode.PLAYER, hero.p.mode);
        hero.ticks(10, RIGHT);
        assertTrue("under control again", hero.pos.x > 100);
    }

    @Test
    public void holdingAgainSetsTheTimeAndKeepsWhatToGoBackTo() {
        var hero = new Hero(floorWorld(), 100, FLOOR_TOP, new PlatformerMotion(PlatformerTuning.ballistic(UNIT), PlatformerMode.BALLISTIC));
        hero.p.hold(0.1f);
        hero.p.hold(); // no end
        hero.ticks(60, NONE);
        assertTrue(hero.p.isHeld());

        assertTrue(hero.p.release());
        assertSame("a thrown body goes back to being one", PlatformerMode.BALLISTIC, hero.p.mode);
    }

    @Test
    public void aLaunchIsIgnoredWhileHeld() {
        var hero = standingHero(floorWorld());
        hero.p.hold();
        hero.p.launch(hero.mover, +1, 4, 3, 1f);
        assertSame(PlatformerMode.HELD, hero.p.mode);
        hero.ticks(10, NONE);
        assertEquals(100, hero.pos.x);
        assertEquals(FLOOR_TOP, hero.pos.y);
    }

    @Test
    public void holdTakesAMoverOffItsLedgeAndReleaseDropsIt() {
        var hero = reachFor(ledgeWorld(), PLAYER);
        assertSame(PlatformerMode.LEDGE, hero.p.mode);
        int y = hero.pos.y;

        hero.p.hold();
        hero.ticks(10, DOWN); // the ledge's own release is not read
        assertEquals(y, hero.pos.y);

        assertTrue(hero.p.release());
        assertSame(PlatformerMode.PLAYER, hero.p.mode);
    }

    @Test
    public void theFactsOfAHeldMoverAreFrozen() {
        var hero = standingHero(floorWorld());
        assertTrue(hero.p.grounded);
        hero.p.hold();
        hero.ticks(10, NONE);
        assertTrue("as it was when held", hero.p.grounded);
        assertFalse(hero.p.landed);
    }
}
