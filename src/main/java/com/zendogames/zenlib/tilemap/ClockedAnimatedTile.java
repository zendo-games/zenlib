package com.zendogames.zenlib.tilemap;

import com.badlogic.gdx.maps.tiled.tiles.AnimatedTiledMapTile;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;

/**
 * An animated tile whose frame comes from a clock its layer sets, not from the wall clock. libGDX's
 * {@link AnimatedTiledMapTile} reads {@code TimeUtils.millis()}, so its tiles go on cycling through
 * a hit pause or a frame step and never restart with the map. {@code ZenTmxMapLoader} makes these
 * instead, and {@code TileLayer} sets {@link #clockMillis} from its world's simulation time before it
 * draws, the way the stock class sets its base time: one static for every tile, so they stay in step.
 */
public class ClockedAnimatedTile extends AnimatedTiledMapTile {

    /** Milliseconds on the clock of the layer being drawn; negative is no clock, and the tile falls back on the wall clock. */
    public static long clockMillis = -1;

    private int loopDuration;

    public ClockedAnimatedTile(IntArray intervals, Array<StaticTiledMapTile> frameTiles) {
        super(intervals, frameTiles);
        loopDuration = sum(getAnimationIntervals());
    }

    @Override
    public void setAnimationIntervals(int[] intervals) {
        super.setAnimationIntervals(intervals);
        loopDuration = sum(getAnimationIntervals());
    }

    @Override
    public int getCurrentFrameIndex() {
        if (clockMillis < 0 || loopDuration <= 0) return super.getCurrentFrameIndex();

        // The same walk as the stock tile, on the layer's clock
        var intervals = getAnimationIntervals();
        int time = (int) (clockMillis % loopDuration);
        for (int i = 0; i < intervals.length; i++) {
            if (time <= intervals[i]) return i;
            time -= intervals[i];
        }
        return intervals.length - 1;
    }

    private static int sum(int[] intervals) {
        int total = 0;
        for (int interval : intervals) total += interval;
        return total;
    }
}
