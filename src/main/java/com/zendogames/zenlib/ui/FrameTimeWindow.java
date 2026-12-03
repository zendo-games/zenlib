package com.zendogames.zenlib.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.Null;
import com.github.xpenatan.jparser.runtime.helper.NativeBoolArray;
import com.github.xpenatan.jparser.runtime.helper.NativeFloatArray;
import com.zendogames.zenlib.FramePool;
import com.zendogames.zenlib.render.WorldView;
import com.zendogames.zenlib.sim.SimulationStep;
import imgui.ImGui;
import imgui.ImTemp;
import imgui.enums.ImGuiCol;
import imgui.enums.ImGuiCond;
import imgui.enums.ImGuiWindowFlags;

/**
 * The frame time window: {@link FrameTimes} as two plots and a few lines, small enough to watch
 * while playing. Owned by {@code DebugUI} as {@code frameTimes} and drawn after the Debug window, so
 * it shows on every screen whenever the debug UI does; {@link #visible} (a checkbox in the Debug
 * window) hides it. The counting never stops, shown or not.
 * <p>
 * It sits in a corner of the game window and moves to another when something it was told to
 * {@link #avoid} comes near, unless it is pinned. The Debug window is avoided without being told:
 * its collapsed strip pushes the top corners down, and expanded it is one more thing to stay off.
 * Most of the text is behind "more".
 */
public class FrameTimeWindow {

    static final float PLOT_HEIGHT = 44f;
    /** Window pixels between the window and the edges of its corner. */
    static final float EDGE = 8f;
    /** Something to avoid within this many window pixels sends the window to a corner with this much more room. */
    static final float CLEARANCE = 24f;
    /** Seconds the window stays where it has just moved to, whatever comes near. */
    static final float SETTLE = 0.5f;
    /** Frames between looks at the display's refresh rate, which changes when the game window moves to another monitor. */
    static final int REFRESH_CHECK = 120;
    /** The armed button green of {@code DebugActions}; IM_COL32 is 0xAABBGGRR. */
    private static final int PINNED_COLOR = 0xff2a9d2a;

    /** The window's corners, clockwise; {@code x} and {@code y} are 0 at the game window's left and top, 1 at its right and bottom. */
    enum Corner {
        TOP_LEFT(0, 0), TOP_RIGHT(1, 0), BOTTOM_RIGHT(1, 1), BOTTOM_LEFT(0, 1);

        final float x, y;

        Corner(float x, float y) {
            this.x = x;
            this.y = y;
        }

        Corner next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    public final FrameTimes times = new FrameTimes();

    /** False hides the window; the frames are counted all the same. */
    public boolean visible = true;

    /** Made on the first draw: native buffers cannot exist before {@code ImGuiGdx.load()}, and this object does. */
    private NativeFloatArray history, bars;
    /** {@code times.written} when {@link #history} was last brought up to date. */
    private long copied;

    private Corner corner = Corner.BOTTOM_RIGHT;
    private boolean pinned, expanded;
    private float settle;
    /** The window's size as ImGui laid it out last frame. */
    private float width, height;
    /** Where the top corners start: under the Debug window's strip while that lies collapsed across the top. */
    private float topInset;
    /** What to stay off this frame: x, y, width and height of each, in window pixels from the top left. */
    private final FloatArray avoid = new FloatArray();

    /** Once per frame, from {@code ZenGame}: starts the frame's keep-off list over and counts the frame. */
    public void sample(@Null SimulationStep step) {
        avoid.clear();
        if (times.frames % REFRESH_CHECK == 0 && Gdx.graphics != null) {
            var mode = Gdx.graphics.getDisplayMode();
            times.refreshRate((mode != null) ? mode.refreshRate : 0); // 0 is taken for 60 Hz
        }
        times.sample(step);
    }

    // ------------------------------------------------------------------------
    // What to stay off
    // ------------------------------------------------------------------------

    /**
     * Something the window should stay off, in window pixels from the top left (ImGui's own). Call for
     * each one every frame, any time before the debug UI is drawn: from the screen's {@code update},
     * or first thing in its {@code renderImGui} override.
     */
    public void avoid(float x, float y, float width, float height) {
        avoid.add(x, y, width, height);
    }

    /** {@link #avoid(float, float, float, float)} for a rectangle of the world, wherever {@code view} has it in the window. */
    public void avoid(WorldView view, float worldX, float worldY, float width, float height) {
        var low  = view.project(worldX, worldY, FramePool.vec2());
        var high = view.project(worldX + width, worldY + height, FramePool.vec2());
        avoid(low.x, Gdx.graphics.getHeight() - high.y, high.x - low.x, high.y - low.y); // ImGui counts down from the top
    }

    /** From {@code DebugUI}, every frame before {@link #draw}: where the Debug window is. */
    void debugWindow(float x, float y, float width, float height, boolean collapsed) {
        var isStripOnTop = collapsed && (y <= EDGE);
        topInset = isStripOnTop ? y + height : 0f;
        if (!isStripOnTop) {
            avoid(x, y, width, height);
        }
    }

    // ------------------------------------------------------------------------
    // The window
    // ------------------------------------------------------------------------

    /** The window, in its corner. From {@code DebugUI}, after the Debug window. */
    void draw() {
        if (!visible) return;
        place();
        copyHistory();

        float x = (corner.x == 0) ? EDGE      : Gdx.graphics.getWidth()  - EDGE;
        float y = (corner.y == 0) ? topEdge() : Gdx.graphics.getHeight() - EDGE;
        ImGui.SetNextWindowPos(ImTemp.ImVec2_1(x, y), ImGuiCond.Always, ImTemp.ImVec2_2(corner.x, corner.y));
        ImGui.SetNextWindowBgAlpha(0.75f);
        ImGui.Begin("Frames", NativeBoolArray.NULL, ImGuiWindowFlags.NoDecoration // or() returns one shared instance: combined inline, never stored
                .or(ImGuiWindowFlags.AlwaysAutoResize)
                .or(ImGuiWindowFlags.NoMove)
                .or(ImGuiWindowFlags.NoDocking)
                .or(ImGuiWindowFlags.NoSavedSettings)
                .or(ImGuiWindowFlags.NoFocusOnAppearing)
                .or(ImGuiWindowFlags.NoNav));
        {
            // The plots set the window's width, a pixel per point inside their frame; the text wraps to it
            float plotWidth = FrameTimes.POINTS + 2 * ImGui.GetStyle().get_FramePadding().get_x();
            ImGui.PushTextWrapPos(ImGui.GetCursorPosX() + plotWidth);

            ImGui.TextUnformatted("%.1f ms, worst %.1f ms".formatted(times.lastMs, times.worstMs));
            ImGui.TextUnformatted("hitches: %d".formatted(times.hitches) + ((times.hitches > 0) ? ", last %.1f ms".formatted(times.hitchMs) : ""));

            float scale = 3f * times.interval();
            int perPoint = times.framesPerPoint();
            ImGui.PlotLines("##frames", history, FrameTimes.POINTS, times.cursor, "", 0f, scale, ImTemp.ImVec2_1(plotWidth, PLOT_HEIGHT));
            if (ImGui.IsItemHovered()) { // SetTooltip is printf underneath: no percent sign in the text
                ImGui.SetTooltip("the last %d frames, 0 to %.0f ms".formatted(FrameTimes.POINTS * perPoint, scale)
                        + ((perPoint > 1) ? ", each point the longest of %d".formatted(perPoint) : ""));
            }

            float tallest = 1f;
            for (int i = 0; i < FrameTimes.BARS; i++) {
                float bar = (float) Math.log10(1 + times.counts[i]);
                bars.setValue(i, bar);
                tallest = Math.max(tallest, bar);
            }
            ImGui.PlotHistogram("##spread", bars, FrameTimes.BARS, 0, "", 0f, tallest, ImTemp.ImVec2_1(plotWidth, PLOT_HEIGHT));
            if (ImGui.IsItemHovered()) {
                ImGui.SetTooltip("frames per millisecond since the reset, 0 to %d and over, log scale".formatted(FrameTimes.BARS - 1));
            }

            boolean wasPinned = pinned;
            if (wasPinned) ImGui.PushStyleColor(ImGuiCol.Button, PINNED_COLOR);
            if (ImGui.SmallButton("pin")) pinned = !pinned;
            if (wasPinned) ImGui.PopStyleColor();
            ImGui.SameLine();
            if (ImGui.SmallButton("move")) {
                corner = corner.next();
                settle = SETTLE;
            }
            ImGui.SameLine();
            if (ImGui.SmallButton(expanded ? "less###more" : "more###more")) expanded = !expanded;
            ImGui.SameLine();
            if (ImGui.SmallButton("reset")) times.reset();

            if (expanded) {
                // short lines: the window is about 27 characters wide
                ImGui.Separator();
                ImGui.TextUnformatted("display %.1f ms (%d Hz)".formatted(times.interval(), times.refreshRate()));
                ImGui.TextUnformatted("frames: %d".formatted(times.frames));
                ImGui.TextUnformatted("hitch: over %.1f ms".formatted(times.hitchThreshold()));
                if (times.hitches > 0 && times.hitchTick >= 0) ImGui.TextUnformatted("last hitch at tick %d".formatted(times.hitchTick));
                ImGui.TextUnformatted("over %.1f ms, time lost: %d".formatted(FrameTimes.CAP_MS, times.capped));
                if (times.hasTicks()) {
                    ImGui.TextUnformatted("ticks per frame:");
                    ImGui.TextUnformatted("  none %d, one %d, more %d".formatted(times.noTick, times.oneTick, times.moreTicks));
                } else {
                    ImGui.TextUnformatted("ticks per frame: no step");
                }
                ImGui.TextUnformatted((times.gcMillis >= 0) ? "GC: %d ms".formatted(times.gcMillis) : "GC: no clock");
            }
            ImGui.PopTextWrapPos();

            width  = ImGui.GetWindowWidth();
            height = ImGui.GetWindowHeight();
        }
        ImGui.End();
    }

    /** Brings the native copy of the plot up to date: only the points written since the last draw, all of them after a reset. */
    private void copyHistory() {
        if (history == null) {
            history = new NativeFloatArray(FrameTimes.POINTS);
            bars    = new NativeFloatArray(FrameTimes.BARS);
            copied  = times.written - FrameTimes.POINTS;
        }
        long fresh = Math.min(times.written - copied, FrameTimes.POINTS);
        for (int i = 1; i <= fresh; i++) {
            int index = Math.floorMod(times.cursor - i, FrameTimes.POINTS); // the newest is the one before the cursor
            history.setValue(index, times.points[index]);
        }
        copied = times.written;
    }

    /** Unless pinned: stays while nothing to avoid is near, otherwise takes the corner with the most room, if one has clearly more. */
    private void place() {
        settle = Math.max(0f, settle - Gdx.graphics.getDeltaTime());
        if (pinned || settle > 0f) return;

        float room = room(corner);
        if (room > CLEARANCE) return;

        var best = corner;
        float bestRoom = room;
        for (var candidate : Corner.values()) {
            float candidateRoom = room(candidate);
            if (candidateRoom > bestRoom) {
                best = candidate;
                bestRoom = candidateRoom;
            }
        }
        if (bestRoom > room + CLEARANCE) { // not for a pixel's gain: that would have it hopping back and forth
            corner = best;
            settle = SETTLE;
        }
    }

    /** Window pixels between the window, were it in {@code at}, and the nearest thing to avoid; 0 with one under it. */
    private float room(Corner at) {
        float left = (at.x == 0) ? EDGE      : Gdx.graphics.getWidth()  - EDGE - width;
        float top  = (at.y == 0) ? topEdge() : Gdx.graphics.getHeight() - EDGE - height;
        float room = Float.MAX_VALUE;
        for (int i = 0; i < avoid.size; i += 4) {
            float x = avoid.get(i), y = avoid.get(i + 1), w = avoid.get(i + 2), h = avoid.get(i + 3);
            float dx = Math.max(0f, Math.max(x - (left + width), left - (x + w)));
            float dy = Math.max(0f, Math.max(y - (top + height), top  - (y + h)));
            room = Math.min(room, (float) Math.hypot(dx, dy));
        }
        return room;
    }

    /** Where a top corner starts: under the Debug window's strip when that lies across the top. */
    private float topEdge() {
        return EDGE + topInset;
    }
}
