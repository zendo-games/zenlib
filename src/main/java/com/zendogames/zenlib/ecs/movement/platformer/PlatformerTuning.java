package com.zendogames.zenlib.ecs.movement.platformer;

import com.badlogic.gdx.utils.GdxRuntimeException;

/**
 * Tuning for a 2d platformer mover, in designer units ({@link #unit} pixels, typically one tile)
 * and seconds. Physics values are derived on demand, so a game swaps a whole tuning on its
 * {@link PlatformerMotion#tuning} (a power-up, a level with low gravity) or copies one with a
 * field changed, e.g. {@link #withJumpHeight}. Nothing in the library is fixed: the presets
 * {@link #player} and {@link #ballistic} take the game's unit and are only examples.
 * <p>
 * A tuning is written with its {@link #builder}, one named value at a time. What is left out keeps
 * the {@link #player} preset's movement, with no abilities:
 * <pre>{@code
 * static final PlatformerTuning HERO = PlatformerTuning.builder(UNIT)
 *         .groundSpeed(7).groundAccelTime(0.1f).groundStopTime(0.1f)
 *         .airSpeed(8).airAccelTime(0.2f).airStopTime(0.2f)
 *         .jumpHeight(5).jumpTimeToPeak(0.38f)
 *         .abilities(Abilities.builder()
 *                 .wallSlideSpeed(6).wallJumpSpeedX(10).wallJumpLockTime(0.2f)
 *                 .dashSpeed(20).dashTime(0.2f).dashCooldown(0.4f))
 *         .build();
 *
 * var floaty = HERO.toBuilder().jumpTimeToPeak(0.6f).fallGravityMultiplier(1f).build();
 * }</pre>
 * <p>
 * Jump physics follow Kyle Pittman's
 * <a href="https://media.gdcvault.com/gdc2016/Presentations/Pittman_Kyle_BuildingBetterJump.pdf">
 * Building a Better Jump</a> (GDC 2016): given apex height {@code h} and time to apex {@code t},
 * {@code a = -2h / t^2} and {@code v0 = 2h / t}. The {@code h} used here is the design height
 * plus {@link #jumpApexClearance}; see that field for why.
 *
 * @param unit                     pixels per tuning unit, typically the tile size
 * @param groundSpeed              max ground speed, units per second
 * @param groundAccelTime          seconds from rest to {@code groundSpeed}
 * @param groundStopTime           seconds from {@code groundSpeed} to rest with no input
 * @param airSpeed                 max horizontal air speed, units per second
 * @param airAccelTime             seconds from rest to {@code airSpeed}
 * @param airStopTime              seconds from {@code airSpeed} to rest with no input
 * @param maxFallSpeed             terminal velocity, units per second; clamps the downward
 *                                 velocity after gravity is applied, in every mode
 * @param jumpHeight               design apex height in units: a ledge this many units above the
 *                                 launch height is reachable, a wall this tall is not. The physics
 *                                 apex is {@code jumpApexClearance} higher.
 * @param jumpTimeToPeak           seconds from launch to apex; with {@code jumpHeight} this fixes
 *                                 {@link #gravity()} and {@link #jumpImpulse()}
 * @param jumpCutGravityMultiplier gravity multiplier while rising after the jump input is released
 *                                 (variable-height jump)
 * @param fallGravityMultiplier    gravity multiplier while falling (fast fall)
 * @param jumpBufferTime           seconds a jump press is remembered before landing
 * @param coyoteTime               seconds after walking off a ledge during which a jump still works
 * @param abilities                the optional moves; {@link Abilities#NONE} for a plain mover
 * @param jumpApexClearance        pixels added to the design jump height before deriving gravity
 *                                 and impulse. {@code MoveStep} keeps a mover's integer position
 *                                 as the floor of its exact trajectory (the sub-pixel remainder is
 *                                 carried exactly, so nothing is lost; the position simply never
 *                                 rounds up). A continuous apex equal to the design height
 *                                 therefore always quantizes one pixel short: the true peak falls
 *                                 between ticks, and even a tick-aligned peak lands at 79.99 rather
 *                                 than 80 in float. One pixel of clearance (the default) is exactly
 *                                 that gap: the integer path reaches the design height for a few
 *                                 ticks around the apex, enough to step onto a ledge at that height,
 *                                 while a wall one pixel taller still blocks. Anything larger than
 *                                 one pixel breaks the second half of that contract.
 */
public record PlatformerTuning(
        float unit,
        float groundSpeed,
        float groundAccelTime,
        float groundStopTime,
        float airSpeed,
        float airAccelTime,
        float airStopTime,
        float maxFallSpeed,
        float jumpHeight,
        float jumpTimeToPeak,
        float jumpCutGravityMultiplier,
        float fallGravityMultiplier,
        float jumpBufferTime,
        float coyoteTime,
        Abilities abilities,
        float jumpApexClearance
) {
    /** The default {@link #jumpApexClearance}; see the record doc for why it is one pixel. */
    public static final float DEFAULT_APEX_CLEARANCE_PX = 1f;

    /** With the default apex clearance. */
    public PlatformerTuning(float unit,
                            float groundSpeed, float groundAccelTime, float groundStopTime,
                            float airSpeed, float airAccelTime, float airStopTime, float maxFallSpeed,
                            float jumpHeight, float jumpTimeToPeak,
                            float jumpCutGravityMultiplier, float fallGravityMultiplier,
                            float jumpBufferTime, float coyoteTime,
                            Abilities abilities) {
        this(unit, groundSpeed, groundAccelTime, groundStopTime,
                airSpeed, airAccelTime, airStopTime, maxFallSpeed,
                jumpHeight, jumpTimeToPeak, jumpCutGravityMultiplier, fallGravityMultiplier,
                jumpBufferTime, coyoteTime, abilities, DEFAULT_APEX_CLEARANCE_PX);
    }

    /**
     * The optional moves, all in units and seconds. A zero duration or reach disables that ability.
     *
     * @param wallSlideSpeed   downward speed while pushing into a wall in the air; 0 disables
     * @param wallJumpSpeedX   horizontal kick away from the wall on a wall jump; 0 disables the wall
     *                         jump, and a jump pressed in the air beside a wall is then only buffered
     * @param wallJumpLockTime seconds after a wall jump during which steering is ignored
     * @param ledgeGrab        what the mover must be doing, besides a ledge being in reach, to grab it
     * @param ledgeGrabReach   units above or below the head a ledge may be; 0 disables
     * @param ledgeRegrabTime  seconds after letting go before the same ledge can be grabbed again
     * @param dashSpeed        horizontal speed during a dash
     * @param dashTime         seconds a dash lasts; 0 disables
     * @param dashCooldown     seconds after a dash before another can start
     * @param ledgeHeadroom    open space a ledge needs above its line, in body heights, over the
     *                         hanging body and over the ledge beside it for one body width. At 1 (the
     *                         default) a ledge is one the mover can rise to and stand on, so the gap
     *                         between two stacked blocks or a wall top under an overhang is not one.
     *                         Whatever blocks the mover counts, another body standing there included.
     *                         0 takes any lip with a clear pixel above it.
     */
    public record Abilities(
            float wallSlideSpeed,
            float wallJumpSpeedX,
            float wallJumpLockTime,
            LedgeGrab ledgeGrab,
            float ledgeGrabReach,
            float ledgeRegrabTime,
            float dashSpeed,
            float dashTime,
            float dashCooldown,
            float ledgeHeadroom
    ) {
        /** The default {@link #ledgeHeadroom}: the mover's own height. */
        public static final float DEFAULT_LEDGE_HEADROOM = 1f;

        /** With the default ledge headroom. */
        public Abilities(float wallSlideSpeed, float wallJumpSpeedX, float wallJumpLockTime,
                         LedgeGrab ledgeGrab, float ledgeGrabReach, float ledgeRegrabTime,
                         float dashSpeed, float dashTime, float dashCooldown) {
            this(wallSlideSpeed, wallJumpSpeedX, wallJumpLockTime,
                    ledgeGrab, ledgeGrabReach, ledgeRegrabTime,
                    dashSpeed, dashTime, dashCooldown, DEFAULT_LEDGE_HEADROOM);
        }

        public enum LedgeGrab {
            /** Facing the wall, no keypress required. */
            AUTO,
            /** Steering into the wall on the tick of the grab. */
            PUSH
        }

        /** No abilities: what {@link #builder()} builds when nothing is set. */
        public static final Abilities NONE = builder().build();

        /**
         * Every ability on, with the values the demo hero uses.
         */
        public static Abilities all() {
            return builder()
                    .wallSlideSpeed(6).wallJumpSpeedX(20).wallJumpLockTime(0.2f)
                    .ledgeGrab(LedgeGrab.PUSH).ledgeGrabReach(0.25f).ledgeRegrabTime(0.1f)
                    .dashSpeed(40).dashTime(0.2f).dashCooldown(0.4f)
                    .build();
        }

        public Abilities withLedgeHeadroom(float ledgeHeadroom) {
            return toBuilder().ledgeHeadroom(ledgeHeadroom).build();
        }

        /** Starts with every ability off; name the ones the mover has. */
        public static Builder builder() {
            return new Builder();
        }

        /** A builder holding these values, for a copy with a few of them changed. */
        public Builder toBuilder() {
            return new Builder()
                    .wallSlideSpeed(wallSlideSpeed).wallJumpSpeedX(wallJumpSpeedX).wallJumpLockTime(wallJumpLockTime)
                    .ledgeGrab(ledgeGrab).ledgeGrabReach(ledgeGrabReach).ledgeRegrabTime(ledgeRegrabTime).ledgeHeadroom(ledgeHeadroom)
                    .dashSpeed(dashSpeed).dashTime(dashTime).dashCooldown(dashCooldown);
        }

        /** One setter per component, named as the component is; see the record's parameters for what each means. */
        public static final class Builder {
            private float wallSlideSpeed, wallJumpSpeedX, wallJumpLockTime;
            private LedgeGrab ledgeGrab = LedgeGrab.AUTO;
            private float ledgeGrabReach, ledgeRegrabTime;
            private float ledgeHeadroom = DEFAULT_LEDGE_HEADROOM;
            private float dashSpeed, dashTime, dashCooldown;

            private Builder() {}

            // wall
            public Builder wallSlideSpeed(float unitsPerSecond)   { this.wallSlideSpeed = unitsPerSecond;   return this; }
            public Builder wallJumpSpeedX(float unitsPerSecond)   { this.wallJumpSpeedX = unitsPerSecond;   return this; }
            public Builder wallJumpLockTime(float seconds)        { this.wallJumpLockTime = seconds;        return this; }

            // ledge
            public Builder ledgeGrab(LedgeGrab rule)              { this.ledgeGrab = rule;                  return this; }
            public Builder ledgeGrabReach(float units)            { this.ledgeGrabReach = units;            return this; }
            public Builder ledgeRegrabTime(float seconds)         { this.ledgeRegrabTime = seconds;         return this; }
            public Builder ledgeHeadroom(float bodyHeights)       { this.ledgeHeadroom = bodyHeights;       return this; }

            // dash
            public Builder dashSpeed(float unitsPerSecond)        { this.dashSpeed = unitsPerSecond;        return this; }
            public Builder dashTime(float seconds)                { this.dashTime = seconds;                return this; }
            public Builder dashCooldown(float seconds)            { this.dashCooldown = seconds;            return this; }

            public Abilities build() {
                return new Abilities(wallSlideSpeed, wallJumpSpeedX, wallJumpLockTime,
                        ledgeGrab, ledgeGrabReach, ledgeRegrabTime,
                        dashSpeed, dashTime, dashCooldown, ledgeHeadroom);
            }
        }
    }

    // ------------------------------------------------------------------------
    // Presets: examples a game may use as a starting point
    // ------------------------------------------------------------------------

    /** A responsive hero with every ability, {@code unit} pixels per tile. Written out in full: it is the one to copy from. */
    public static PlatformerTuning player(float unit) {
        return builder(unit)
                .groundSpeed(12).groundAccelTime(0.12f).groundStopTime(0.1f)
                .airSpeed(11).airAccelTime(0.25f).airStopTime(0.3f)
                .maxFallSpeed(22)
                .jumpHeight(5).jumpTimeToPeak(0.38f)
                .jumpCutGravityMultiplier(2.5f).fallGravityMultiplier(2f)
                .jumpBufferTime(0.1f).coyoteTime(0.12f)
                .abilities(Abilities.all())
                .build();
    }

    /** A thrown or dropped body under the same gravity as {@link #player}; the steering fields are unread by {@link PlatformerMode#BALLISTIC}. */
    public static PlatformerTuning ballistic(float unit) {
        return builder(unit) // the jump and the max fall speed stay the player's, so the body falls under the player's gravity
                .groundSpeed(0).groundAccelTime(1).groundStopTime(1)    // unread
                .airSpeed(0).airAccelTime(1).airStopTime(1)             // unread
                .jumpCutGravityMultiplier(1).fallGravityMultiplier(1)   // unread
                .jumpBufferTime(0).coyoteTime(0)                        // unread
                .build();
    }

    // ------------------------------------------------------------------------
    // Copies with one field changed
    // ------------------------------------------------------------------------

    public PlatformerTuning withJumpHeight(float jumpHeight) {
        return toBuilder().jumpHeight(jumpHeight).build();
    }

    public PlatformerTuning withAbilities(Abilities abilities) {
        return toBuilder().abilities(abilities).build();
    }

    // ------------------------------------------------------------------------
    // Builder
    // ------------------------------------------------------------------------

    /**
     * Starts a tuning in {@code unit} pixels per tuning unit. Every value not set keeps the
     * {@link #player} preset's (its ground, air and jump numbers), except the abilities: there are
     * none until {@link Builder#abilities} names them.
     */
    public static Builder builder(float unit) {
        return new Builder(unit);
    }

    /** A builder holding these values, for a copy with a few of them changed. */
    public Builder toBuilder() {
        return new Builder(unit)
                .groundSpeed(groundSpeed).groundAccelTime(groundAccelTime).groundStopTime(groundStopTime)
                .airSpeed(airSpeed).airAccelTime(airAccelTime).airStopTime(airStopTime)
                .maxFallSpeed(maxFallSpeed)
                .jumpHeight(jumpHeight).jumpTimeToPeak(jumpTimeToPeak)
                .jumpCutGravityMultiplier(jumpCutGravityMultiplier).fallGravityMultiplier(fallGravityMultiplier)
                .jumpBufferTime(jumpBufferTime).coyoteTime(coyoteTime)
                .abilities(abilities)
                .jumpApexClearance(jumpApexClearance);
    }

    /** One setter per component, named as the component is; see the record's parameters for what each means. */
    public static final class Builder {
        private float unit;
        private float groundSpeed = 12, groundAccelTime = 0.12f, groundStopTime = 0.1f;
        private float airSpeed = 11, airAccelTime = 0.25f, airStopTime = 0.3f;
        private float maxFallSpeed = 22;
        private float jumpHeight = 5, jumpTimeToPeak = 0.38f;
        private float jumpCutGravityMultiplier = 2.5f, fallGravityMultiplier = 2f;
        private float jumpBufferTime = 0.1f, coyoteTime = 0.12f;
        private Abilities abilities = Abilities.NONE;
        private float jumpApexClearance = DEFAULT_APEX_CLEARANCE_PX;

        private Builder(float unit) {
            this.unit = unit;
        }

        public Builder unit(float pixels)                         { this.unit = pixels;                       return this; }

        // ground
        public Builder groundSpeed(float unitsPerSecond)          { this.groundSpeed = unitsPerSecond;        return this; }
        public Builder groundAccelTime(float seconds)             { this.groundAccelTime = seconds;           return this; }
        public Builder groundStopTime(float seconds)              { this.groundStopTime = seconds;            return this; }

        // air
        public Builder airSpeed(float unitsPerSecond)             { this.airSpeed = unitsPerSecond;           return this; }
        public Builder airAccelTime(float seconds)                { this.airAccelTime = seconds;              return this; }
        public Builder airStopTime(float seconds)                 { this.airStopTime = seconds;               return this; }
        public Builder maxFallSpeed(float unitsPerSecond)         { this.maxFallSpeed = unitsPerSecond;       return this; }

        // jump
        public Builder jumpHeight(float units)                    { this.jumpHeight = units;                  return this; }
        public Builder jumpTimeToPeak(float seconds)              { this.jumpTimeToPeak = seconds;            return this; }
        public Builder jumpCutGravityMultiplier(float multiplier) { this.jumpCutGravityMultiplier = multiplier; return this; }
        public Builder fallGravityMultiplier(float multiplier)    { this.fallGravityMultiplier = multiplier;  return this; }
        public Builder jumpBufferTime(float seconds)              { this.jumpBufferTime = seconds;            return this; }
        public Builder coyoteTime(float seconds)                  { this.coyoteTime = seconds;                return this; }
        public Builder jumpApexClearance(float pixels)            { this.jumpApexClearance = pixels;          return this; }

        // abilities
        public Builder abilities(Abilities abilities)             { this.abilities = abilities;               return this; }
        /** The abilities as they are being built, so the chain needs no inner {@code build()}. */
        public Builder abilities(Abilities.Builder abilities)     { return abilities(abilities.build()); }

        /** Throws for a value no mover can run on: gravity and every speed are derived from the unit and the time to peak. */
        public PlatformerTuning build() {
            if (unit <= 0)           throw new GdxRuntimeException("PlatformerTuning: unit must be above 0 pixels, got " + unit);
            if (jumpTimeToPeak <= 0) throw new GdxRuntimeException("PlatformerTuning: jumpTimeToPeak must be above 0 seconds, got " + jumpTimeToPeak);
            if (abilities == null)   throw new GdxRuntimeException("PlatformerTuning: abilities is null, use Abilities.NONE");
            return new PlatformerTuning(unit, groundSpeed, groundAccelTime, groundStopTime,
                    airSpeed, airAccelTime, airStopTime, maxFallSpeed,
                    jumpHeight, jumpTimeToPeak, jumpCutGravityMultiplier, fallGravityMultiplier,
                    jumpBufferTime, coyoteTime, abilities, jumpApexClearance);
        }
    }

    // ------------------------------------------------------------------------
    // Derived values in pixel space, computed on demand
    // ------------------------------------------------------------------------

    /** Continuous apex height in pixels: the design height plus {@link #jumpApexClearance}. */
    private float jumpApexPx() {
        return jumpHeight * unit + jumpApexClearance;
    }

    /** Launch speed in px/s to reach a peak of {@code heightUnits} above the launch point under plain {@link #gravity()}. */
    public float impulseForHeight(float heightUnits) {
        return (float) Math.sqrt(2f * -gravity() * (heightUnits * unit + jumpApexClearance));
    }

    /** Seconds to rise to an apex of {@code heightUnits} and fall back to the launch height under plain {@link #gravity()} (no fall multiplier). */
    public float hangTime(float heightUnits) {
        return 2f * impulseForHeight(heightUnits) / -gravity();
    }

    /** Gravity in px/s^2, negative. Derived so a jump peaks at the apex after {@link #jumpTimeToPeak} seconds. */
    public float gravity() {
        return -2f * jumpApexPx() / (jumpTimeToPeak * jumpTimeToPeak);
    }

    /** Initial jump velocity in px/s. Derived with {@link #gravity()}; the two are a pair, change one via the design fields, never alone. */
    public float jumpImpulse() {
        return  2f * jumpApexPx() / jumpTimeToPeak;
    }

    /** Terminal velocity in px/s, positive; the sweep clamps the downward velocity to its negation. */
    public float maxFallVel() {
        return unit * maxFallSpeed;
    }

    public float maxSpeed(boolean grounded) { return unit * (grounded ? groundSpeed : airSpeed); }
    public float accel(boolean grounded)    { return maxSpeed(grounded) / (grounded ? groundAccelTime : airAccelTime); }
    public float friction(boolean grounded) { return maxSpeed(grounded) / (grounded ? groundStopTime : airStopTime); }
}
