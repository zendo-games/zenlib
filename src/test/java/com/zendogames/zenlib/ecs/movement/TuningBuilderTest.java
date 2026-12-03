package com.zendogames.zenlib.ecs.movement;

import com.badlogic.gdx.utils.GdxRuntimeException;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerTuning;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerTuning.Abilities;
import com.zendogames.zenlib.ecs.movement.platformer.PlatformerTuning.Abilities.LedgeGrab;
import com.zendogames.zenlib.ecs.movement.topdown.TopDownTuning;
import org.junit.Test;

import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;

import static org.junit.Assert.*;

/**
 * The builders of {@code PlatformerTuning}, its {@code Abilities} and {@code TopDownTuning}: a tuning
 * written one named value at a time instead of a constructor call of fifteen bare numbers. The
 * reflection tests are the guard for later: a component added to a record and left out of its
 * builder fails here, by name.
 */
public class TuningBuilderTest {

    static final float UNIT = 16;

    // ------------------------------------------------------------------------
    // The presets are what they were
    // ------------------------------------------------------------------------

    @Test
    public void thePresetsKeepTheirNumbers() {
        var abilities = new Abilities(6, 20, 0.2f, LedgeGrab.PUSH, 0.25f, 0.1f, 40, 0.2f, 0.4f);
        assertEquals(abilities, Abilities.all());
        assertEquals(new Abilities(0, 0, 0, LedgeGrab.AUTO, 0, 0, 0, 0, 0), Abilities.NONE);

        assertEquals(new PlatformerTuning(UNIT, 12, 0.12f, 0.1f, 11, 0.25f, 0.3f, 22, 5, 0.38f, 2.5f, 2f, 0.1f, 0.12f, abilities),
                PlatformerTuning.player(UNIT));
        assertEquals(new PlatformerTuning(UNIT, 0, 1, 1, 0, 1, 1, 22, 5, 0.38f, 1f, 1f, 0, 0, Abilities.NONE),
                PlatformerTuning.ballistic(UNIT));
        assertEquals(new TopDownTuning(UNIT, 6, 0.08f, 0.08f), TopDownTuning.walker(UNIT));
    }

    @Test
    public void whatIsLeftOutIsThePlayerPresetWithNoAbilities() {
        assertEquals(PlatformerTuning.player(UNIT).withAbilities(Abilities.NONE), PlatformerTuning.builder(UNIT).build());
        assertEquals(PlatformerTuning.player(UNIT), PlatformerTuning.builder(UNIT).abilities(Abilities.all()).build());
        assertEquals(Abilities.NONE, Abilities.builder().build());
        assertEquals(TopDownTuning.walker(UNIT), TopDownTuning.builder(UNIT).build());
    }

    // ------------------------------------------------------------------------
    // Reading like the thing it describes
    // ------------------------------------------------------------------------

    @Test
    public void aTuningIsWrittenOneNamedValueAtATime() {
        var tuning = PlatformerTuning.builder(UNIT)
                .groundSpeed(25).groundAccelTime(0.1f).groundStopTime(0.08f)
                .airSpeed(35).airAccelTime(0.5f).airStopTime(0.2f)
                .maxFallSpeed(100)
                .jumpHeight(10).jumpTimeToPeak(0.4f)
                .jumpCutGravityMultiplier(2.5f).fallGravityMultiplier(2f)
                .jumpBufferTime(0.1f).coyoteTime(0.12f)
                .abilities(Abilities.builder()
                        .ledgeGrab(LedgeGrab.PUSH).ledgeGrabReach(1f).ledgeRegrabTime(0.2f))
                .build();

        var positional = new PlatformerTuning(UNIT,
                25, 0.1f, 0.08f,
                35, 0.5f, 0.2f, 100,
                10, 0.4f,
                2.5f, 2f,
                0.1f, 0.12f,
                new Abilities(0, 0, 0, LedgeGrab.PUSH, 1f, 0.2f, 0, 0, 0));
        assertEquals(positional, tuning);
    }

    @Test
    public void abilitiesMayBeGivenBuiltOrStillBuilding() {
        var dash = Abilities.builder().dashSpeed(20).dashTime(0.2f).dashCooldown(0.4f);
        assertEquals(PlatformerTuning.builder(UNIT).abilities(dash.build()).build(),
                PlatformerTuning.builder(UNIT).abilities(dash).build());
        assertEquals(20f, PlatformerTuning.builder(UNIT).abilities(dash).build().abilities().dashSpeed(), 0f);
    }

    @Test
    public void aCopyChangesWhatItNamesAndKeepsTheRest() {
        var player = PlatformerTuning.player(UNIT);
        var floaty = player.toBuilder().jumpTimeToPeak(0.6f).fallGravityMultiplier(1f).build();
        assertEquals(0.6f, floaty.jumpTimeToPeak(), 0f);
        assertEquals(1f, floaty.fallGravityMultiplier(), 0f);
        assertEquals(player, floaty.toBuilder().jumpTimeToPeak(0.38f).fallGravityMultiplier(2f).build());

        var noDash = player.abilities().toBuilder().dashTime(0).build();
        assertEquals(0f, noDash.dashTime(), 0f);
        assertEquals(player.abilities().wallJumpSpeedX(), noDash.wallJumpSpeedX(), 0f);

        var slow = TopDownTuning.walker(UNIT).toBuilder().speed(2).build();
        assertEquals(new TopDownTuning(UNIT, 2, 0.08f, 0.08f), slow);
    }

    @Test
    public void theWithCopiesGoThroughTheBuilder() {
        var player = PlatformerTuning.player(UNIT);
        assertEquals(player.toBuilder().jumpHeight(8).build(), player.withJumpHeight(8));
        assertEquals(player.toBuilder().abilities(Abilities.NONE).build(), player.withAbilities(Abilities.NONE));
    }

    @Test
    public void aBuilderIsReusedForVariants() {
        var base = PlatformerTuning.builder(UNIT).groundSpeed(20);
        var low  = base.jumpHeight(3).build();
        var high = base.jumpHeight(9).build();
        assertEquals(3f, low.jumpHeight(), 0f);
        assertEquals(9f, high.jumpHeight(), 0f);
        assertEquals(20f, high.groundSpeed(), 0f);
    }

    // ------------------------------------------------------------------------
    // What build() refuses
    // ------------------------------------------------------------------------

    @Test
    public void buildNamesAValueNoMoverCanRunOn() {
        var unit = assertThrows(GdxRuntimeException.class, () -> PlatformerTuning.builder(0).build());
        assertTrue(unit.getMessage(), unit.getMessage().contains("unit"));

        var peak = assertThrows(GdxRuntimeException.class, () -> PlatformerTuning.builder(UNIT).jumpTimeToPeak(0).build());
        assertTrue(peak.getMessage(), peak.getMessage().contains("jumpTimeToPeak"));

        var none = assertThrows(GdxRuntimeException.class, () -> PlatformerTuning.builder(UNIT).abilities((Abilities) null).build());
        assertTrue(none.getMessage(), none.getMessage().contains("Abilities.NONE"));

        var topDown = assertThrows(GdxRuntimeException.class, () -> TopDownTuning.builder(-1).build());
        assertTrue(topDown.getMessage(), topDown.getMessage().contains("unit"));

        assertEquals("the unit may be set late", 8f, PlatformerTuning.builder(0).unit(8).build().unit(), 0f);
    }

    // ------------------------------------------------------------------------
    // Every component has its setter, and a round trip loses nothing
    // ------------------------------------------------------------------------

    @Test
    public void everyPlatformerComponentHasASetterAndSurvivesARoundTrip() throws Exception {
        var abilities = (Abilities) filled(Abilities.class, Abilities.builder(), 100);
        assertEquals(abilities, abilities.toBuilder().build());

        var builder = PlatformerTuning.builder(UNIT).abilities(abilities);
        var tuning = (PlatformerTuning) filled(PlatformerTuning.class, builder, 1);
        assertSame(abilities, tuning.abilities());
        assertEquals(tuning, tuning.toBuilder().build());
    }

    @Test
    public void everyTopDownComponentHasASetterAndSurvivesARoundTrip() throws Exception {
        var tuning = (TopDownTuning) filled(TopDownTuning.class, TopDownTuning.builder(UNIT), 1);
        assertEquals(tuning, tuning.toBuilder().build());
    }

    /**
     * Calls the builder's setter for every {@code float} component of {@code record} with a value of
     * its own (so two swapped in {@code build()} or {@code toBuilder()} would show), builds, and checks
     * each accessor returns what its setter was given. A component with no setter of its name fails here.
     */
    private static Object filled(Class<? extends Record> record, Object builder, int first) throws Exception {
        var components = record.getRecordComponents();
        int n = first;
        for (RecordComponent component : components) {
            if (component.getType() != float.class) {
                assertNotNull(component.getName(), setter(builder, component));
                continue;
            }
            setter(builder, component).invoke(builder, n + 0.5f);
            n++;
        }
        var built = builder.getClass().getMethod("build").invoke(builder);

        n = first;
        for (RecordComponent component : components) {
            if (component.getType() != float.class) continue;
            assertEquals(component.getName(), n + 0.5f, (float) component.getAccessor().invoke(built), 0f);
            n++;
        }
        return built;
    }

    private static Method setter(Object builder, RecordComponent component) {
        try {
            var setter = builder.getClass().getMethod(component.getName(), component.getType());
            assertSame(component.getName() + " chains", builder.getClass(), setter.getReturnType());
            return setter;
        } catch (NoSuchMethodException e) {
            throw new AssertionError("no builder setter for component '" + component.getName() + "' of " + component.getDeclaringRecord().getSimpleName());
        }
    }
}
