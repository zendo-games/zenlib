package com.zendogames.zenlib.collision;

import com.badlogic.gdx.utils.Array;
import com.zendogames.zenlib.FramePool;
import com.zendogames.zenlib.collision.shapes.CollisionGrid;
import com.zendogames.zenlib.collision.shapes.CollisionShape;
import com.zendogames.zenlib.ecs.Entity;
import com.zendogames.zenlib.ecs.World;
import com.zendogames.zenlib.ecs.components.Collider;
import com.zendogames.zenlib.ecs.components.Contacts;
import com.zendogames.zenlib.ecs.components.Mover;
import com.zendogames.zenlib.ecs.components.Position;
import com.zendogames.zenlib.ecs.movement.Motion;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerMotion;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerTuning;
import com.zendogames.zenlib.ecs.systems.ContactSystem;
import com.zendogames.zenlib.ecs.systems.MovementSystem;
import com.zendogames.zenlib.sim.SimulationStep;
import org.junit.Before;
import org.junit.Test;

import static com.zendogames.zenlib.collision.TestMask.*;
import static org.junit.Assert.*;

/**
 * Two things a game leans on when it uses a {@link CollisionWorld} away from the frame loop:
 * a query leaves no frame pool scratch behind (stepping a mover a few hundred ticks in one frame
 * for a look ahead used to hand out hundreds of pooled objects per tick), and a subclass that
 * changes where things are (a level that wraps) only has five methods to override, because every
 * other query goes through them.
 */
public class CollisionScratchTest {

    @Before
    public void emptyPool() {
        FramePool.resetAll();
    }

    private static int handedOut() {
        return FramePool.mark();
    }

    private static Entity spawn(World world, int x, int y, Collider collider) {
        return world.createEntity().add(new Position(x, y)).add(collider);
    }

    /** One of every shape in reach of a probe at the origin, a grid with ramps among them. */
    private static World crowdedWorld() {
        var world = new World();
        spawn(world, 20, 0, Collider.rect(SOLID, 0, 0, 10, 40));
        spawn(world, -20, 0, Collider.circ(SOLID, 0, 0, 8));
        spawn(world, 0, 30, Collider.capsule(SOLID, 0, 0, 8, 16));
        spawn(world, -40, -10, Collider.platform(PLATFORM, 80));
        spawn(world, 4, 4, Collider.rect(TRIGGER, 0, 0, 6, 6));

        var grid = Collider.grid(SOLID, 8, 12, 4);
        var cells = grid.shape(CollisionGrid.class);
        for (int col = 0; col < 12; col++) cells.set(col, 0, true);
        cells.set(3, 1, CollisionGrid.CellShape.RAMP_NE);
        cells.set(8, 1, CollisionGrid.CellShape.RAMP_NW);
        spawn(world, -48, -32, grid);
        return world;
    }

    private static Collider[] movers() {
        return new Collider[] {
                Collider.rect(PLAYER, 0, 0, 8, 16).blockedBy(SOLID, PLATFORM).detects(TRIGGER),
                Collider.circ(PLAYER, 4, 4, 5).blockedBy(SOLID, PLATFORM).detects(TRIGGER),
                Collider.capsule(PLAYER, 0, 0, 8, 16).blockedBy(SOLID, PLATFORM).detects(TRIGGER),
        };
    }

    // ------------------------------------------------------------------------
    // Scratch
    // ------------------------------------------------------------------------

    @Test
    public void noQueryLeavesPoolScratchBehind() {
        var world = crowdedWorld();
        var collision = new CollisionWorld(world);
        var found = new Array<Entity>();
        var hit = new RayHit();
        int all = CollisionMask.of(SOLID, PLATFORM, TRIGGER);

        for (var collider : movers()) {
            CollisionShape shape = collider.shape();
            var mover = spawn(world, 0, 0, collider);
            for (int dx = -24; dx <= 24; dx += 3) {
                for (int dy = -24; dy <= 24; dy += 3) {
                    collision.probe(shape, 0, 0, dx, dy, collider.blockedBy(), mover);
                    collision.probe(mover, dx, dy);
                    collision.any(shape, 0, 0, dx, dy, all, mover);
                    collision.first(shape, 0, 0, dx, dy, all, mover);
                    collision.all(shape, 0, 0, dx, dy, all, mover, found);
                    collision.raycast(0, 0, dx, dy + 0.5f, 60, all, mover, hit);
                }
            }
            collision.detects(mover, found);
            world.despawn(mover);
        }
        assertEquals("nothing handed out is still out", 0, handedOut());
    }

    @Test
    public void scratchTheCallerHoldsIsUntouchedByAQuery() {
        var world = crowdedWorld();
        var collision = new CollisionWorld(world);
        var collider = movers()[2];

        var mine = FramePool.vec2(3, 4);
        var point = FramePool.pi2(5, 6);
        for (int dx = -24; dx <= 24; dx++) collision.probe(collider.shape(), 0, 0, dx, 0, collider.blockedBy(), null);

        assertEquals(2, handedOut());
        assertEquals(3f, mine.x, 0f);
        assertEquals(4f, mine.y, 0f);
        assertEquals(5, point.x);
        assertEquals(6, point.y);
        assertNotSame("and is not handed out again", mine, FramePool.vec2());
    }

    @Test
    public void theLastContactOutlivesTheProbesScratch() {
        var world = new World();
        var collision = new CollisionWorld(world);
        var wall = spawn(world, 20, 0, Collider.rect(SOLID, 0, 0, 10, 40));
        var collider = movers()[0];

        assertSame(Block.SOLID, collision.probe(collider.shape(), 0, 0, 13, 0, collider.blockedBy(), null));
        assertSame(wall, collision.lastContact());
    }

    /** A tick of a moving, contact-reporting world hands out nothing that the next tick has not got back. */
    @Test
    public void steppingAWorldWithoutAGameKeepsThePoolFlat() {
        var world = crowdedWorld();
        var collision = new CollisionWorld(world);
        world.addSystem(new MovementSystem(collision));
        world.addSystem(new ContactSystem(collision, contact -> {}));
        spawn(world, 0, 0, movers()[2])
                .add(new Contacts())
                .add(new Mover(new PlatformerMotion(PlatformerTuning.player(8))));
        spawn(world, 10, 40, Collider.circ(PLAYER, 0, 0, 3).blockedBy(SOLID))
                .add(new Contacts())
                .add(new Mover(Motion.NONE, -30f, -60f));

        world.update(SimulationStep.FIXED_DT);
        int perTick = handedOut();
        for (int i = 0; i < 300; i++) world.update(SimulationStep.FIXED_DT);

        assertTrue("a tick's leftovers (" + perTick + ") are a handful, not hundreds", perTick < 16);
        assertTrue("and 300 ticks with no reset stay in proportion: " + handedOut(), handedOut() <= 301 * Math.max(1, perTick));
    }

    // ------------------------------------------------------------------------
    // The subclass seam
    // ------------------------------------------------------------------------

    /** Counts the calls that reach the overridable methods. */
    static final class Counting extends CollisionWorld {
        int probes, lastContacts, firsts, alls, raycasts;

        Counting(World world) { super(world); }

        @Override public Block probe(CollisionShape shape, int x, int y, int dx, int dy, int blockedBy, Entity excluded) {
            probes++;
            return super.probe(shape, x, y, dx, dy, blockedBy, excluded);
        }

        @Override public Entity lastContact() {
            lastContacts++;
            return super.lastContact();
        }

        @Override public Entity first(CollisionShape shape, int x, int y, int dx, int dy, int masks, Entity excluded) {
            firsts++;
            return super.first(shape, x, y, dx, dy, masks, excluded);
        }

        @Override public void all(CollisionShape shape, int x, int y, int dx, int dy, int masks, Entity excluded, Array<Entity> out) {
            alls++;
            super.all(shape, x, y, dx, dy, masks, excluded, out);
        }

        @Override public boolean raycast(float ox, float oy, float dirX, float dirY, float range, int masks, Entity excluded, boolean throughOneWays, RayHit out) {
            raycasts++;
            return super.raycast(ox, oy, dirX, dirY, range, masks, excluded, throughOneWays, out);
        }
    }

    @Test
    public void everyConvenienceQueryGoesThroughAnOverridableOne() {
        var world = crowdedWorld();
        var collision = new Counting(world);
        var mover = spawn(world, 0, 0, movers()[0]);
        var shape = Collider.get(mover).shape();
        var found = new Array<Entity>();

        collision.probe(mover, 1, 0);
        assertEquals("probe(entity) -> probe(shape)", 1, collision.probes);

        collision.any(shape, 0, 0, 0, 0, TRIGGER.bit(), mover);
        assertEquals("any -> first", 1, collision.firsts);

        collision.detects(mover, found);
        assertEquals("detects -> all", 1, collision.alls);
        assertEquals(1, found.size);

        collision.raycast(0, 0, 1, 0, 60, SOLID.bit(), mover, new RayHit());
        assertEquals("the short raycast -> the full one", 1, collision.raycasts);
    }

    @Test
    public void theSystemsReachTheWorldThroughTheSameMethods() {
        var world = new World();
        var collision = new Counting(world);
        world.addSystem(new MovementSystem(collision));
        world.addSystem(new ContactSystem(collision, contact -> {}));
        spawn(world, -100, -10, Collider.rect(SOLID, 0, 0, 300, 10));
        spawn(world, 4, 4, Collider.rect(TRIGGER, 0, 0, 6, 6));
        spawn(world, 0, 0, movers()[0])
                .add(new Contacts())
                .add(new Mover(new PlatformerMotion(PlatformerTuning.player(8))));

        for (int i = 0; i < 5; i++) world.update(SimulationStep.FIXED_DT);

        assertTrue("the mover's sweep and facts probe", collision.probes > 0);
        assertTrue("a block is attributed through lastContact()", collision.lastContacts > 0);
        assertTrue("overlaps are detected through all()", collision.alls > 0);
    }

    /**
     * The seam used the way a game does: a level 100 px wide whose right edge leads to its left.
     * Each override asks the world at the query's own place and one level width to either side.
     */
    static final class Wrapping extends CollisionWorld {
        static final int WIDTH = 100;
        private Entity last;

        Wrapping(World world) { super(world); }

        @Override public Block probe(CollisionShape shape, int x, int y, int dx, int dy, int blockedBy, Entity excluded) {
            var best = Block.NONE;
            last = null;
            for (int shift = -WIDTH; shift <= WIDTH; shift += WIDTH) {
                var block = super.probe(shape, x + shift, y, dx, dy, blockedBy, excluded);
                if (block == Block.SOLID || (block == Block.ONE_WAY && best == Block.NONE)) {
                    best = block;
                    last = super.lastContact();
                }
                if (best == Block.SOLID) break;
            }
            return best;
        }

        @Override public Entity lastContact() {
            return last;
        }

        @Override public Entity first(CollisionShape shape, int x, int y, int dx, int dy, int masks, Entity excluded) {
            for (int shift = -WIDTH; shift <= WIDTH; shift += WIDTH) {
                var found = super.first(shape, x + shift, y, dx, dy, masks, excluded);
                if (found != null) return found;
            }
            return null;
        }

        @Override public void all(CollisionShape shape, int x, int y, int dx, int dy, int masks, Entity excluded, Array<Entity> out) {
            var here = new Array<Entity>();
            out.clear();
            for (int shift = -WIDTH; shift <= WIDTH; shift += WIDTH) {
                super.all(shape, x + shift, y, dx, dy, masks, excluded, here);
                for (var entity : here) if (!out.contains(entity, true)) out.add(entity);
            }
        }
    }

    @Test
    public void aWrappingSubclassBlocksAndDetectsAcrossTheSeam() {
        var world = new World();
        var collision = new Wrapping(world);
        var hits = new Array<Contact>();
        world.addSystem(new MovementSystem(collision));
        world.addSystem(new ContactSystem(collision, hits::add));
        spawn(world, -200, -10, Collider.rect(SOLID, 0, 0, 500, 10));           // floor
        var wall    = spawn(world, 2, 0, Collider.rect(SOLID, 0, 0, 4, 40));    // just inside the left edge
        var trigger = spawn(world, 8, 0, Collider.rect(TRIGGER, 0, 0, 4, 4));
        var mover = spawn(world, 80, 0, Collider.rect(PLAYER, 0, 0, 8, 16).blockedBy(SOLID).detects(TRIGGER))
                .add(new Contacts())
                .add(new Mover(Motion.NONE, 120f, 0f)); // two pixels a tick toward the right edge

        for (int i = 0; i < 30; i++) world.update(SimulationStep.FIXED_DT);

        assertEquals("stopped by the wall one level width away: its left face at 102", 94, Position.get(mover).x);
        assertEquals(0f, Mover.get(mover).xVel, 0f);
        boolean blockedByWall = false, overlappedTrigger = false;
        for (var contact : hits) {
            if (contact.kind() == Contact.Kind.BLOCKED && contact.other() == wall) blockedByWall = true;
            if (contact.kind() == Contact.Kind.OVERLAP && contact.other() == trigger) overlappedTrigger = true;
        }
        assertTrue("the block names the wall", blockedByWall);
        assertFalse("the trigger at 8..12 is 108..112 from here, past the wall", overlappedTrigger);

        // and a body straddling the seam overlaps what is on the other side of it
        var straddler = spawn(world, 105, 0, Collider.rect(PLAYER, 0, 0, 8, 16).detects(TRIGGER));
        var found = new Array<Entity>();
        collision.detects(straddler, found);
        assertTrue(found.contains(trigger, true));
        assertTrue(collision.any(Collider.get(straddler).shape(), 105, 0, 0, 0, TRIGGER.bit(), straddler));
    }
}
