package com.zendogames.zenlib;

import static com.zendogames.zenlib.Flag.Kind.DEBUG;
import static com.zendogames.zenlib.Flag.Kind.FEATURE;

// @formatter:off
public enum ZenFlag implements Flag {
    GLOBAL           (true,  FEATURE) // master switch
    , FIXED_TIMESTEP   (true,  FEATURE)
    , LOG_INFO         (true,  FEATURE)
    , LOG_DEBUG        (false, FEATURE)
    , LOG_WARN         (true,  FEATURE)
    , LOG_INPUT        (false, FEATURE) // one line per input event reaching a screen handler
    , LOG_TIMERS       (false, FEATURE) // one line per Timers add, fire, restart and cancel
    , LOG_STATE        (false, FEATURE) // one line per StateMachine start, transition or refused request
    , LOG_AUDIO        (false, FEATURE) // one line per sound start, refusal, pause and music change
    , LOG_COMBAT       (false, FEATURE) // one line per HitSystem strike
    , LOG_EVENTS       (false, FEATURE) // one line per Signal dispatch
    , LOG_FRAMES       (false, FEATURE) // one line per hitch: a frame longer than 1.5 display intervals
    , RENDER_INTERP    (true,  FEATURE)
    , RENDER_FBO       (true,  FEATURE)
    , GAMEPADS         (true,  FEATURE) // off: no gamepad is read; off from the start (-Dflag.gamepads=false), gdx-controllers and SDL never load
    , FRAME_STEP       (false, DEBUG)
    , DEBUG_ASSET_LOAD (false, DEBUG) // set a minimum asset load duration to test the progress view
    , DEBUG_ECS        (false, DEBUG) // reject a component instance attached twice (scans one type's storage per add)
    , DEBUG_FRAME_POOL (false, DEBUG) // poison freed scratch objects with NaN
    , DEBUG_RENDER     (false, DEBUG)
    , SHOW_IMGUI       (false, DEBUG)
    ;

    private final Kind kind;
    private final State state;

    ZenFlag(boolean enabledByDefault, Kind kind) {
        this.kind = kind;
        this.state = new State(this, enabledByDefault);
    }

    @Override public Kind  kind()  { return kind; }
    @Override public State state() { return state; }
}
// @formatter:on
