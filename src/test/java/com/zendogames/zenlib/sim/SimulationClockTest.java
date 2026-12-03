package com.zendogames.zenlib.sim;

import org.junit.Test;

import static com.zendogames.zenlib.sim.SimulationStep.FIXED_DT;
import static org.junit.Assert.*;

/** {@code SimulationStep.time}: the seconds simulated so far, the clock tile animations run on. */
public class SimulationClockTest {

    @Test
    public void timeIsTheSecondsSimulatedSoFar() {
        var step = new SimulationStep();
        assertEquals(0.0, step.time, 0.0);

        double three = 3 * (double) FIXED_DT;
        step.update(FIXED_DT * 3, dt -> {});
        assertEquals(three, step.time, 1e-9);

        step.update(FIXED_DT / 2, dt -> {});
        assertEquals("no tick, no time: the accumulated half is not simulated yet", three, step.time, 1e-9);

        step.update(0f, dt -> {}); // a hit pause hands the simulation a zero delta
        assertEquals(three, step.time, 1e-9);

        for (int i = 0; i < 600; i++) step.update(FIXED_DT, dt -> {});
        assertEquals(step.tick * (double) FIXED_DT, step.time, 1e-6);
    }
}
