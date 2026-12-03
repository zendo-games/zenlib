package com.zendogames.zenlib;

public interface Flag {

    String name();
    Kind kind();
    State state();

    default boolean on()  { return state().enabled && Flags.globalOn(this); }
    default boolean off() { return !on(); }

    default boolean enable()  { return set(true); }
    default boolean disable() { return set(false); }
    default boolean toggle()  { return set(!state().enabled); }

    default boolean set(boolean enabled) {
        state().enabled = enabled;
        Log.info("Flag", "%s=%b", name(), enabled);
        return enabled;
    }

    /** Back to the default (or its JVM override), with no log line. A test that changed a flag ends with this: flags are process-wide. */
    default void reset() { state().reset(); }

    enum Kind { FEATURE, DEBUG }

    /** Mutable value of a single flag, owned by the enum constant that declares it. */
    class State {
        private final boolean initial;
        boolean enabled;

        public State(Flag flag, boolean enabledByDefault) {
            // A JVM option overrides the default without touching code:
            //   -Dflag.{name_lowercase}=[true|false]
            var override = System.getProperty("flag." + flag.name().toLowerCase());
            this.initial = (override != null) ? Boolean.parseBoolean(override) : enabledByDefault;
            this.enabled = initial;
        }

        /** Back to the default (or its JVM override), dropping any changes made at runtime. */
        void reset() { enabled = initial; }
    }
}
