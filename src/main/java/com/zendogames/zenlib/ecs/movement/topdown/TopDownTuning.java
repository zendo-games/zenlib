package com.zendogames.zenlib.ecs.movement.topdown;

import com.badlogic.gdx.utils.GdxRuntimeException;

/**
 * Tuning for an overhead mover, in designer units ({@link #unit} pixels, typically one tile) and
 * seconds. Like {@code PlatformerTuning}, derived values are computed on demand so a game swaps
 * the whole record on its {@link TopDownMotion#tuning} to change how a character moves.
 * <p>
 * Written with its {@link #builder}; what is left out keeps the {@link #walker} preset's value:
 * <pre>{@code
 * static final TopDownTuning PATROL = TopDownTuning.builder(UNIT).speed(3).accelTime(0.3f).stopTime(0.05f).build();
 * }</pre>
 *
 * @param unit      pixels per tuning unit, typically the tile size
 * @param speed     max speed, units per second, the same on every heading
 * @param accelTime seconds from rest to {@code speed}
 * @param stopTime  seconds from {@code speed} to rest with no input
 */
public record TopDownTuning(
        float unit,
        float speed,
        float accelTime,
        float stopTime
) {

    /** A brisk walker, {@code unit} pixels per tile: six tiles a second, snappy starts and stops. */
    public static TopDownTuning walker(float unit) {
        return builder(unit).speed(6).accelTime(0.08f).stopTime(0.08f).build();
    }

    /** Starts a tuning in {@code unit} pixels per tuning unit; every value not set keeps the {@link #walker} preset's. */
    public static Builder builder(float unit) {
        return new Builder(unit);
    }

    /** A builder holding these values, for a copy with a few of them changed. */
    public Builder toBuilder() {
        return new Builder(unit).speed(speed).accelTime(accelTime).stopTime(stopTime);
    }

    /** One setter per component, named as the component is. */
    public static final class Builder {
        private float unit;
        private float speed = 6, accelTime = 0.08f, stopTime = 0.08f;

        private Builder(float unit) {
            this.unit = unit;
        }

        public Builder unit(float pixels)           { this.unit = pixels;          return this; }
        public Builder speed(float unitsPerSecond)  { this.speed = unitsPerSecond; return this; }
        public Builder accelTime(float seconds)     { this.accelTime = seconds;    return this; }
        public Builder stopTime(float seconds)      { this.stopTime = seconds;     return this; }

        public TopDownTuning build() {
            if (unit <= 0) throw new GdxRuntimeException("TopDownTuning: unit must be above 0 pixels, got " + unit);
            return new TopDownTuning(unit, speed, accelTime, stopTime);
        }
    }

    public float maxSpeed() { return unit * speed; }
    public float accel()    { return maxSpeed() / accelTime; }
    public float friction() { return maxSpeed() / stopTime; }
}
