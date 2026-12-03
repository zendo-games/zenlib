package com.zendogames.zenlib.input;

import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.utils.Array;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * A gamepad keeps its slot: gdx-controllers closes its list up when a pad is unplugged, and a slot
 * that was the list index handed player two's pad to player one. A controller takes the lowest
 * empty slot when it shows up and holds it until it disconnects.
 */
public class GamepadSlotsTest {

    private final InputState input = new InputState();
    private final Array<Controller> connected = new Array<>();
    private final FakeController a = pad("a"), b = pad("b"), c = pad("c"), d = pad("d"), e = pad("e");

    private static FakeController pad(String name) {
        var pad = new FakeController();
        pad.name = name;
        return pad;
    }

    @Before
    public void source() {
        input.controllerSource = () -> connected;
    }

    private void frame() {
        input.step(0.01f);
        input.endFrame();
    }

    private String slot(int slot) {
        var gamepad = input.now.gamepads[slot];
        return gamepad.connected ? gamepad.name : null;
    }

    private void assertSlots(String... names) {
        for (int slot = 0; slot < DeviceState.GAMEPADS; slot++) {
            assertEquals("slot " + slot, names[slot], slot(slot));
        }
    }

    @Test
    public void padsFillTheSlotsInTheOrderTheyShowUp() {
        connected.add(a, b);
        frame();
        assertSlots("a", "b", null, null);
        assertSame(a, input.controller(0));
        assertSame(b, input.controller(1));
        assertNull(input.controller(2));
        assertNull("out of range is nobody, not an error", input.controller(-1));
        assertNull(input.controller(DeviceState.GAMEPADS));
    }

    @Test
    public void unpluggingTheFirstPadLeavesTheSecondInItsSlot() {
        connected.add(a, b);
        frame();
        b.press(Pad.A);
        frame();

        connected.removeValue(a, true); // the list closes up: b is now first in it
        frame();
        assertSlots(null, "b", null, null);
        assertTrue("player two is still player two", input.now.gamepads[1].buttons.down(Pad.A.ordinal()));
        assertFalse(input.now.gamepads[0].buttons.down(Pad.A.ordinal()));
    }

    @Test
    public void aBindingKeepsReadingTheSamePad() {
        var jump = new ButtonBinding().pad(1, Pad.A);
        connected.add(a, b);
        frame();

        connected.removeValue(a, true);
        b.press(Pad.A);
        input.step(0.01f);
        jump.update(input);
        assertTrue(jump.pressed());
        input.endFrame();
    }

    @Test
    public void aPadPluggedBackInTakesTheLowestGap() {
        connected.add(a, b, c);
        frame();
        connected.removeValue(a, true);
        connected.removeValue(b, true);
        frame();
        assertSlots(null, null, "c", null);

        connected.add(b); // after c in the list
        frame();
        assertSlots("b", null, "c", null);
        connected.add(a);
        frame();
        assertSlots("b", "a", "c", null);
    }

    @Test
    public void aPadThatReportsItselfDisconnectedGivesUpItsSlot() {
        connected.add(a, b);
        frame();
        a.press(Pad.A);
        frame();

        a.connected = false; // still in the list: some backends drop it a frame later
        input.step(0.01f);
        assertSlots(null, "b", null, null);
        assertTrue("what it held is released", input.now.gamepads[0].buttons.released(Pad.A.ordinal()));
        assertNull(input.controller(0));
        input.endFrame();

        a.connected = true;
        frame();
        assertSlots("a", "b", null, null);
    }

    @Test
    public void aFifthPadWaitsForASlot() {
        connected.add(a, b, c, d);
        connected.add(e);
        frame();
        assertSlots("a", "b", "c", "d");

        connected.removeValue(b, true);
        frame();
        assertSlots("a", "e", "c", "d");
    }

    @Test
    public void nullEntriesAndRepeatsInTheListAreSkipped() {
        connected.add(null, a, a, null);
        connected.add(b);
        frame();
        assertSlots("a", "b", null, null);
    }

    @Test
    public void withNoSourceEverySlotEmpties() {
        connected.add(a, b);
        frame();

        var source = input.controllerSource;
        input.controllerSource = null;
        frame();
        assertSlots(null, null, null, null);
        assertNull(input.controller(0));

        input.controllerSource = source;
        frame();
        assertSlots("a", "b", null, null);
    }

    @Test
    public void anotherListWithTheSameControllersChangesNothing() {
        connected.add(a, b, c);
        frame();
        connected.removeValue(a, true);
        frame();

        var reordered = new Array<Controller>();
        reordered.add(c, b);
        input.controllerSource = () -> reordered;
        frame();
        assertSlots(null, "b", "c", null);
    }
}
