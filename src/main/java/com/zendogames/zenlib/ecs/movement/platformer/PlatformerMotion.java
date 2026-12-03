package com.zendogames.zenlib.ecs.movement.platformer;

import com.github.tommyettinger.gdcrux.PointI2;
import com.zendogames.zenlib.collision.Block;
import com.zendogames.zenlib.collision.shapes.CollisionShape;
import com.zendogames.zenlib.ecs.components.Mover;
import com.zendogames.zenlib.ecs.movement.Motion;
import com.zendogames.zenlib.ecs.movement.MoveIntent;
import com.zendogames.zenlib.ecs.movement.MoveWorld;

/**
 * Side-view movement under gravity: run, jump (coyote time, input buffer, variable height),
 * wall slide and wall jump, ledge grab, dash, one-way platforms. The behavior lives in the
 * {@link PlatformerMode}s; this class holds the per-mover state that the modes read and write
 * (the facts refreshed after every sweep, the jump memory, the timers) and the {@link #tuning},
 * which is a mutable field so a game can swap in another {@link PlatformerTuning} at any time.
 * <p>
 * Game code reads the facts for presentation ({@code grounded, landed, facing}) through
 * {@code Mover.get(entity).motion(PlatformerMotion.class)} and takes the mover over from outside
 * with {@link #launch} (thrown), {@link #hold} (frozen in place) and {@link #release} (lets go of a
 * ledge or a hold). {@link #mode} is a public field and may be written as well, when a game knows
 * what the mode it leaves would have cleaned up.
 */
public final class PlatformerMotion implements Motion {

    public PlatformerTuning tuning;

    // ------------------------------------------------------------------------
    // Mode
    // ------------------------------------------------------------------------

    /** The active mode this tick. */
    public PlatformerMode mode;

    /** Seconds remaining in the current mode, mode-defined meaning. */
    public float modeTime;

    /** The mode's direction, -1/+1, mode-defined meaning. */
    public int modeDir;

    /** What a hold hands back to: {@link PlatformerMode#BALLISTIC} for a body that was ballistic when held, else {@link PlatformerMode#PLAYER}. */
    public PlatformerMode resumeMode = PlatformerMode.PLAYER;

    // ------------------------------------------------------------------------
    // Timers, seconds remaining
    // ------------------------------------------------------------------------

    /** After a dash, during which a dash can't be re-triggered. */
    public float dashCooldown;

    /** After a wall jump, during which {@code moveX} intent is ignored. */
    public float steerLock;

    /** After letting go of a ledge, during which it can't be grabbed again. */
    public float ledgeRegrabLock;

    /** The tick's dt, kept by {@link #control} for the ground to snap in {@link #after}. */
    private float dt;

    /** Direction the mover faces, -1/+1. Follows steering input; a wall jump turns it away from the wall. */
    public int facing = 1;

    // ------------------------------------------------------------------------
    // Facts refreshed at the end of every step
    // ------------------------------------------------------------------------

    /** On the ground this tick. */
    public boolean grounded;

    /** Was on the ground last tick. */
    public boolean wasGrounded;

    /** Standing on a one-way platform (a subset of grounded). */
    public boolean onOneWay;

    /** -1/+1 when a SOLID is one pixel left/right, else 0. */
    public int wallDir;

    // Jump memory
    public boolean jumpActive, jumpCut, dropping;
    public float   jumpBuffer, coyote;

    // Events valid for the tick just stepped; consumers read, the step overwrites
    public boolean jumped, landed;

    public PlatformerMotion(PlatformerTuning tuning) {
        this(tuning, PlatformerMode.PLAYER);
    }

    public PlatformerMotion(PlatformerTuning tuning, PlatformerMode mode) {
        this.tuning = tuning;
        this.mode = mode;
    }

    // ------------------------------------------------------------------------
    // Motion
    // ------------------------------------------------------------------------

    @Override
    public void control(Mover mover, MoveIntent intent, float dt) {
        this.dt = dt;
        jumped = false;
        landed = false;

        mover.terminalY = tuning.maxFallVel();
        mode = mode.control(this, mover, intent, dt);

        // The sweep treats ONE_WAY as open while dropping through a platform
        mover.passThrough = dropping;
    }

    @Override
    public int stepUp(CollisionShape shape) {
        return shape.slideUpHeight();
    }

    @Override
    public void after(Mover mover, MoveIntent intent, PointI2 pos, CollisionShape shape, MoveWorld world) {
        if (mode == PlatformerMode.HELD) {
            // Frozen: the facts stand as they were and nothing is reported until the hold ends
            mode = mode.after(this, mover, intent, pos, shape, world);
            return;
        }
        settle(mover, pos, shape, world);
        reportPush(mover, intent, pos, shape, world);
        mode = mode.after(this, mover, intent, pos, shape, world);
    }

    /** Refreshes the ground and wall facts from the settled position and fires a landing. */
    private void settle(Mover mover, PointI2 pos, CollisionShape shape, MoveWorld world) {
        wasGrounded = grounded;
        var underneath = world.probe(shape, pos.x, pos.y, 0, -1);
        onOneWay = (underneath == Block.ONE_WAY) && !dropping;
        grounded = (underneath == Block.SOLID)   ||  onOneWay;

        // Ground snap: the surface fell away under a walking mover (down a slope, off a lip) by no more
        // than the step-up reach. Pull it down onto the surface so it stays grounded instead of taking
        // off, which is what lets it walk down a ramp rather than fly over it.
        if (!grounded && wasGrounded && !jumpActive && mover.yVel <= 0 && shape != null) {
            // Reach: a 45-degree slope drops one pixel per pixel of travel, plus the step-up reach for the
            // shape's own resting offset on a slope (a capsule rests higher on a slope than on a floor)
            int reach = stepUp(shape) + (int) Math.ceil(Math.abs(mover.xVel) * dt);
            for (int drop = 1; drop <= reach; drop++) {
                if (world.probe(shape, pos.x, pos.y, 0, -drop) == Block.NONE) continue;
                pos.add(0, -(drop - 1));
                mover.yVel = 0;
                mover.yRem = 0;
                underneath = world.probe(shape, pos.x, pos.y, 0, -1);
                onOneWay   = (underneath == Block.ONE_WAY) && !dropping;
                grounded   = (underneath == Block.SOLID)   ||  onOneWay;
                break;
            }
        }

        if (grounded && !wasGrounded) {
            landed     = true;
            jumpActive = false;
            if (mover.yHit != -1) {
                mover.yHitVel = Math.min(mover.yVel, 0f); // a flush landing: the sweep never stopped it, so the speed is still here
            }
            if (mover.yVel < 0) {
                mover.yVel = 0;
            }

            // A landing is a block of further descent even when the walk ended flush and never probed
            // into the floor. Report it so ContactSystem sees BLOCKED (0, -1) from the support entity;
            // the probe above left that entity as the world's last contact.
            mover.yHit = -1;
            world.onBlocked(0, -1); // must directly follow the 'underneath' probe: reads the world's last contact
        }

        if (dropping && underneath != Block.ONE_WAY) {
            dropping = false; // fully through, or walked off
        }

        // Wall facts last: every probe overwrites the world's last contact
        wallDir = isWall(pos, shape, world, -1) ? -1
                : isWall(pos, shape, world, +1) ? +1 : 0;
    }

    /** A SOLID one pixel to the side that the step-up cannot clear; a ramp's slope or a low lip is not a wall. */
    private boolean isWall(PointI2 pos, CollisionShape shape, MoveWorld world, int dir) {
        if (world.probe(shape, pos.x, pos.y, dir, 0) != Block.SOLID) {
            return false;
        }

        int reach = (shape == null) ? 0 : stepUp(shape);
        for (int lift = 1; lift <= reach; lift++) {
            if (world.probe(shape, pos.x, pos.y, dir, lift) == Block.NONE) {
                return false;
            }
        }
        return true;
    }

    /**
     * Pushing into an adjacent wall counts as being blocked by it. The sweep only reports a block
     * when it tries a pixel, and the control half holds a pusher at rest, so a mover that arrived
     * flush would otherwise report nothing while pressing against the wall: no {@code xHit}, no
     * {@code onHitX}, no BLOCKED contact. The landing report in {@link #settle} is the same rule
     * for the floor. The re-probe leaves the blocker as the world's last contact for {@code onBlocked}.
     */
    private void reportPush(Mover mover, MoveIntent intent, PointI2 pos, CollisionShape shape, MoveWorld world) {
        if (wallDir == 0 || intent.moveX() != wallDir || mover.xHit != 0) return;
        if (world.probe(shape, pos.x, pos.y, wallDir, 0) != Block.SOLID) return;
        mover.xHit = wallDir;
        mover.xHitVel = (mover.xVel * wallDir > 0) ? mover.xVel : 0f; // the speed of a flush arrival; 0 on every later tick of pushing
        mover.xVel = 0; // a block stops the axis, as the sweep's does
        mover.xRem = 0;
        world.onBlocked(wallDir, 0); // must directly follow the probe: reads the world's last contact
    }

    // ------------------------------------------------------------------------
    // Derived facts, from the mover's velocity
    // ------------------------------------------------------------------------

    public boolean isRising(Mover mover)  { return !grounded && (mover.yVel > 0); }
    public boolean isFalling(Mover mover) { return !grounded && (mover.yVel < 0); }
    public boolean isJumping(Mover mover) { return jumpActive && isRising(mover); }

    // ------------------------------------------------------------------------
    // Pushes from outside
    // ------------------------------------------------------------------------

    /**
     * Throws the mover {@code dist} units sideways over an arc {@code height} units high; both hold
     * exactly on flat ground when {@code lock} is 1. {@code lock} (0..1) is the fraction of the arc
     * flown without control. The mode is {@link PlatformerMode#LAUNCHED} until it lands or the lock runs out.
     * Does nothing while the mover {@link #isHeld()}: {@link #release} it first.
     */
    public void launch(Mover mover, int dir, float dist, float height, float lock) {
        if (isHeld()) return;
        PlatformerMode.Launched.start(this, mover, dir, dist, height, lock);
    }

    /**
     * Freezes the mover where it is, whatever mode it was in (falling, launched, on a ledge), until
     * {@link #release}: {@link PlatformerMode#HELD}, from the next tick on. For a catch, a grab the
     * mover may break out of, a cutscene.
     */
    public void hold() {
        hold(Float.POSITIVE_INFINITY);
    }

    /** {@link #hold()} that lets go by itself after {@code seconds}. Holding a held mover restarts the time. */
    public void hold(float seconds) {
        PlatformerMode.Held.start(this, seconds);
    }

    public boolean isHeld() {
        return mode == PlatformerMode.HELD;
    }

    /**
     * Lets go from outside: ends a ledge hang, with the regrab lock the hanger's own release sets so it
     * does not catch the same ledge on the way down, or ends a hold. The mover falls from where it is,
     * back under its usual control. Returns false when it was neither hanging nor held.
     */
    public boolean release() {
        if (mode == PlatformerMode.LEDGE) {
            ledgeRegrabLock = tuning.abilities().ledgeRegrabTime();
            mode = PlatformerMode.PLAYER;
            return true;
        }
        if (mode == PlatformerMode.HELD) {
            mode = resumeMode;
            return true;
        }
        return false;
    }

    /**
     * Copies the tuning, the mode and every fact, timer and event from {@code other}, so that this
     * motion steps exactly as that one would: for a copy of a mover stepped off-world with
     * {@code MoveStep}, beside {@code Mover.set}.
     */
    public PlatformerMotion set(PlatformerMotion other) {
        tuning = other.tuning;
        mode = other.mode;
        modeTime = other.modeTime;
        modeDir = other.modeDir;
        resumeMode = other.resumeMode;
        dashCooldown = other.dashCooldown;
        steerLock = other.steerLock;
        ledgeRegrabLock = other.ledgeRegrabLock;
        dt = other.dt;
        facing = other.facing;
        grounded = other.grounded;
        wasGrounded = other.wasGrounded;
        onOneWay = other.onOneWay;
        wallDir = other.wallDir;
        jumpActive = other.jumpActive;
        jumpCut = other.jumpCut;
        dropping = other.dropping;
        jumpBuffer = other.jumpBuffer;
        coyote = other.coyote;
        jumped = other.jumped;
        landed = other.landed;
        return this;
    }

    /** Clears every jump helper and timer, for a respawn or a mode that takes full control. */
    void clearJump() {
        jumpActive = false;
        jumpCut    = false;
        jumpBuffer = 0;
        coyote     = 0;
    }
}
