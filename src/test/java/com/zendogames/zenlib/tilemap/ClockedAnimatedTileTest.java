package com.zendogames.zenlib.tilemap;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.XmlReader;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.*;

/** An animated tile whose frame follows {@link ClockedAnimatedTile#clockMillis} instead of the wall clock. */
public class ClockedAnimatedTileTest {

    private static Array<StaticTiledMapTile> frames(int count) {
        var frames = new Array<StaticTiledMapTile>();
        for (int i = 0; i < count; i++) {
            var frame = new StaticTiledMapTile(new TextureRegion());
            frame.setId(10 + i);
            frames.add(frame);
        }
        return frames;
    }

    private static ClockedAnimatedTile tile() {
        return new ClockedAnimatedTile(IntArray.with(100, 200, 100), frames(3));
    }

    @After
    public void noClock() {
        ClockedAnimatedTile.clockMillis = -1;
    }

    @Test
    public void theFrameFollowsTheClock() {
        var tile = tile();
        int[][] expected = { {0, 0}, {50, 0}, {100, 0}, {101, 1}, {300, 1}, {301, 2}, {399, 2} };
        for (var at : expected) {
            ClockedAnimatedTile.clockMillis = at[0];
            assertEquals("at " + at[0] + " ms", at[1], tile.getCurrentFrameIndex());
            assertEquals("at " + at[0] + " ms", 10 + at[1], tile.getCurrentFrame().getId());
        }
    }

    @Test
    public void theAnimationLoops() {
        var tile = tile();
        ClockedAnimatedTile.clockMillis = 400;
        assertEquals(0, tile.getCurrentFrameIndex());
        ClockedAnimatedTile.clockMillis = 400 * 1000 + 150;
        assertEquals(1, tile.getCurrentFrameIndex());
    }

    @Test
    public void aStoppedClockHoldsTheFrame() throws InterruptedException {
        var tile = tile();
        ClockedAnimatedTile.clockMillis = 150;
        int frame = tile.getCurrentFrameIndex();
        Thread.sleep(250); // the stock tile would have moved on
        assertEquals(frame, tile.getCurrentFrameIndex());
    }

    @Test
    public void everyTileIsInStep() {
        var a = tile();
        var b = tile();
        for (int ms = 0; ms < 800; ms += 37) {
            ClockedAnimatedTile.clockMillis = ms;
            assertEquals(a.getCurrentFrameIndex(), b.getCurrentFrameIndex());
        }
    }

    @Test
    public void withNoClockItRunsOnTheWallClockAsBefore() {
        var tile = tile();
        ClockedAnimatedTile.clockMillis = -1;
        int frame = tile.getCurrentFrameIndex();
        assertTrue(frame >= 0 && frame < 3);
    }

    @Test
    public void newIntervalsAreFollowed() {
        var tile = tile();
        tile.setAnimationIntervals(new int[] { 10, 10, 10 });
        ClockedAnimatedTile.clockMillis = 25;
        assertEquals(2, tile.getCurrentFrameIndex());
        ClockedAnimatedTile.clockMillis = 31;
        assertEquals("a 30 ms loop now", 0, tile.getCurrentFrameIndex());
    }

    // ------------------------------------------------------------------------
    // What both loader delegates call
    // ------------------------------------------------------------------------

    private static TiledMapTileSet tileset() {
        var tileset = new TiledMapTileSet();
        for (int id = 1; id <= 4; id++) {
            var tile = new StaticTiledMapTile(new TextureRegion());
            tile.setId(id);
            tileset.putTile(id, tile);
        }
        return tileset;
    }

    @Test
    public void theLoaderBuildsOneFromATilesAnimationElement() {
        var tileset = tileset();
        var element = new XmlReader().parse("""
                <tile id="1">
                 <animation>
                  <frame tileid="1" duration="100"/>
                  <frame tileid="3" duration="250"/>
                 </animation>
                </tile>
                """);

        var animated = ZenTmxMapLoader.clockedTile(tileset, tileset.getTile(2), element, 1);

        assertTrue(animated instanceof ClockedAnimatedTile);
        assertEquals("takes the place of the tile it animates", 2, animated.getId());
        assertArrayEquals(new int[] { 100, 250 }, animated.getAnimationIntervals());
        assertSame("frames are the tileset's tiles, firstgid added", tileset.getTile(2), animated.getFrameTiles()[0]);
        assertSame(tileset.getTile(4), animated.getFrameTiles()[1]);
    }

    @Test
    public void aTileWithoutAnAnimationIsLeftAlone() {
        var tileset = tileset();
        var element = new XmlReader().parse("<tile id=\"0\" type=\"spawner\"/>");
        assertNull(ZenTmxMapLoader.clockedTile(tileset, tileset.getTile(1), element, 1));
    }
}
