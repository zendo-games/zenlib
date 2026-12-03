package com.zendogames.zenlib.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.Array;
import com.github.xpenatan.jparser.runtime.helper.NativeBoolArray;
import imgui.ImGui;
import imgui.ImTemp;
import imgui.enums.ImGuiCond;
import imgui.enums.ImGuiTreeNodeFlags;

/**
 * The debug window: a full-width strip at the top, collapsed on first show, with the ImGui tool
 * toggles, the views the game pinned with {@link #always}, then one collapsing header per view
 * the current screen lists in {@code ZenScreen.debugViews}, and the frame pool last. Owned by
 * {@code ZenGame} as {@code debugUI}; drawn once per frame from {@code ZenGame.draw()}. ImGui
 * keeps each header's open state by title for the life of the process.
 * <p>
 * The {@link #frameTimes} window is drawn with it, in a corner of its own: it is told where this
 * window is so that it keeps off it.
 */
public class DebugUI {

    /** Frame pacing in a small window of its own; {@code ZenGame} samples it every frame. */
    public final FrameTimeWindow frameTimes = new FrameTimeWindow();

    private final Array<DebugView> pinned = new Array<>();
    private final DebugView framePool = DebugViews.framePool();

    /** What {@code Begin} reported last frame, and whether {@link #toggleCollapsed} asked to flip it. */
    private boolean collapsed, toggleRequested;

    /** Collapses or expands the window on the next frame; {@code ScreenInputProcessor.debugKey} binds it to the tilde key. */
    public void toggleCollapsed() {
        toggleRequested = true;
    }

    /** Views drawn on every screen, in order, before the screen's own. */
    public DebugUI always(DebugView... views) {
        pinned.addAll(views);
        return this;
    }

    /** Draws the window with the pinned views, {@code views}, then the frame pool; then the frame time window. */
    public void render(Array<DebugView> views) {
        ImGui.SetNextWindowCollapsed(true, ImGuiCond.Once);
        ImGui.SetNextWindowPos(ImTemp.ImVec2_1(0, 0), ImGuiCond.Once);
        ImGui.SetNextWindowSize(ImTemp.ImVec2_1(Gdx.graphics.getWidth(), 0), ImGuiCond.Once);
        if (toggleRequested) {
            ImGui.SetNextWindowCollapsed(!collapsed, ImGuiCond.Always); // overrides the Once above for this frame
            toggleRequested = false;
        }
        ImGui.Begin("Debug");
        collapsed = ImGui.IsWindowCollapsed();
        var position = ImGui.GetWindowPos(); // one shared ImVec2: read before the next call that returns one
        float x = position.get_x();
        float y = position.get_y();
        float width  = ImGui.GetWindowWidth();
        float height = ImGui.GetWindowHeight(); // the title bar's while collapsed
        {
            ImGuiTools.frameTimes.setValue(0, frameTimes.visible);
            if (ImGui.Checkbox("frame times", ImGuiTools.frameTimes)) {
                frameTimes.visible = ImGuiTools.frameTimes.getValue(0);
            }
            tools();
            for (int i = 0; i < pinned.size; i++) section(pinned.get(i));
            for (int i = 0; i < views.size;  i++) section(views.get(i));
            section(framePool);
        }
        ImGui.End();

        frameTimes.debugWindow(x, y, width, height, collapsed);
        frameTimes.draw();
    }

    private void section(DebugView view) {
        var flags = view.openByDefault() ? ImGuiTreeNodeFlags.DefaultOpen : ImGuiTreeNodeFlags.None;
        if (ImGui.CollapsingHeader(view.title(), flags)) {
            ImGui.Indent();
            view.draw();
            ImGui.Unindent();
        }
    }

    private void tools() {
        if (!ImGui.CollapsingHeader("ImGui Tools")) return;
        ImGui.Checkbox("demo",      ImGuiTools.demo);
        ImGui.SameLine(); ImGui.Checkbox("metrics",   ImGuiTools.metrics);
        ImGui.SameLine(); ImGui.Checkbox("debug-log", ImGuiTools.debugLog);
        ImGui.SameLine(); ImGui.Checkbox("id-stack",  ImGuiTools.idStack);
        ImGui.SameLine(); ImGui.Checkbox("about",     ImGuiTools.about);
        ImGui.SameLine(); ImGui.Checkbox("styles",    ImGuiTools.styles);

        if (ImGuiTools.demo.getValue(0))     ImGui.ShowDemoWindow(ImGuiTools.demo);
        if (ImGuiTools.metrics.getValue(0))  ImGui.ShowMetricsWindow(ImGuiTools.metrics);
        if (ImGuiTools.debugLog.getValue(0)) ImGui.ShowDebugLogWindow(ImGuiTools.debugLog);
        if (ImGuiTools.idStack.getValue(0))  ImGui.ShowIDStackToolWindow(ImGuiTools.idStack);
        if (ImGuiTools.about.getValue(0))    ImGui.ShowAboutWindow(ImGuiTools.about);
        if (ImGuiTools.styles.getValue(0))   ImGui.ShowStyleEditor();
    }


    /** Native buffers allocated on first use, after {@code ImGuiGdx.load()}. */
    private static class ImGuiTools {
        static final NativeBoolArray demo     = new NativeBoolArray(1);
        static final NativeBoolArray metrics  = new NativeBoolArray(1);
        static final NativeBoolArray debugLog = new NativeBoolArray(1);
        static final NativeBoolArray idStack  = new NativeBoolArray(1);
        static final NativeBoolArray about    = new NativeBoolArray(1);
        static final NativeBoolArray styles   = new NativeBoolArray(1);
        static final NativeBoolArray frameTimes = new NativeBoolArray(1);
    }
}
