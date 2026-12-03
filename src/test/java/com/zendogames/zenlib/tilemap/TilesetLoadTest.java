package com.zendogames.zenlib.tilemap;

import com.badlogic.gdx.assets.AssetManager;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.objects.TiledMapTileMapObject;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.zendogames.zenlib.ecs.World;
import com.zendogames.zenlib.ecs.components.TileLayer;
import com.zendogames.zenlib.ecs.components.Tilemap;
import com.zendogames.zenlib.sim.SimulationStep;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.*;

/**
 * A map with a tileset through {@link ZenTmxMapLoader}, headless: the tileset's image comes from a
 * manager that answers every texture with one that was never uploaded. Pins what a tile carries to
 * the things made from it:
 * <ul>
 *   <li>a tile object reads its tile's class and properties through {@link TiledProps} unless it
 *       sets its own (Tiled leaves the inherited ones out of the file);</li>
 *   <li>an animated tile is a {@link ClockedAnimatedTile}, on the clock of the layer that draws it.</li>
 * </ul>
 */
public class TilesetLoadTest {

    static final String TMX = """
            <?xml version="1.0" encoding="UTF-8"?>
            <map version="1.10" tiledversion="1.12.2" orientation="orthogonal" renderorder="right-down" width="4" height="2" tilewidth="16" tileheight="16" infinite="0" nextlayerid="3" nextobjectid="9">
             <tileset firstgid="1" name="things" tilewidth="16" tileheight="16" tilecount="4" columns="4">
              <image source="things.png" width="64" height="16"/>
              <tile id="0" type="spawner">
               <properties>
                <property name="playerNumber" type="int" value="1"/>
                <property name="team" value="red"/>
               </properties>
              </tile>
              <tile id="1">
               <animation>
                <frame tileid="1" duration="100"/>
                <frame tileid="2" duration="200"/>
                <frame tileid="3" duration="100"/>
               </animation>
              </tile>
             </tileset>
             <layer id="1" name="ground" width="4" height="2">
              <data encoding="csv">
            2,1,0,0,
            0,0,0,3
            </data>
             </layer>
             <objectgroup id="2" name="objects">
              <object id="5" gid="1" x="16" y="32" width="16" height="16"/>
              <object id="6" name="blue-one" gid="1" x="32" y="32" width="16" height="16">
               <properties>
                <property name="team" value="blue"/>
               </properties>
              </object>
              <object id="7" name="box" type="crate" gid="1" x="48" y="32" width="16" height="16"/>
              <object id="8" name="plain" x="0" y="0" width="16" height="16"/>
             </objectgroup>
            </map>
            """;

    static TiledMap map;
    static AssetManager manager;

    @BeforeClass
    public static void load() throws IOException {
        var dir = Files.createTempDirectory("zenlib-tileset");
        Files.writeString(dir.resolve("test.tmx"), TMX);
        FileHandleResolver resolver = name -> new FileHandle(dir.resolve(name).toFile());

        // every texture asked for is the tileset's image: 64x16, four tiles
        var image = HeadlessGl.region(64, 16).getTexture();
        manager = new AssetManager(resolver, false) {
            @SuppressWarnings("unchecked")
            @Override public synchronized <T> T get(String fileName, Class<T> type) {
                assertSame(Texture.class, type);
                return (T) image;
            }
        };

        var loader = new ZenTmxMapLoader(resolver);
        var params = new ZenTmxMapLoader.Parameters();
        var file = resolver.resolve("test.tmx");
        assertEquals("the tileset image", 1, loader.getDependencies("test.tmx", file, params).size);
        loader.loadAsync(manager, "test.tmx", file, params);
        map = loader.loadSync(manager, "test.tmx", file, params);
    }

    @AfterClass
    public static void dispose() {
        manager.dispose();
        ClockedAnimatedTile.clockMillis = -1;
    }

    private static MapObject object(int id) {
        for (var object : map.getLayers().get("objects").getObjects()) {
            if (TiledProps.id(object) == id) return object;
        }
        throw new AssertionError("no object " + id);
    }

    // ------------------------------------------------------------------------
    // Tile objects
    // ------------------------------------------------------------------------

    @Test
    public void theLoaderLeavesWhatATileObjectInheritsOnTheTile() {
        var placed = object(5);
        assertTrue(placed instanceof TiledMapTileMapObject);
        assertFalse("which is why TiledProps looks there", placed.getProperties().containsKey("playerNumber"));
        assertFalse(placed.getProperties().containsKey(TiledProps.TYPE));
        assertEquals("spawner", ((TiledMapTileMapObject) placed).getTile().getProperties().get(TiledProps.TYPE));
    }

    @Test
    public void aTileObjectTakesItsTilesClassAndProperties() {
        var placed = object(5); // no name, no class, no properties of its own
        assertEquals("spawner", TiledProps.type(placed));
        assertEquals("spawner", TiledProps.key(placed));
        assertEquals(1, (int) TiledProps.require(placed, "playerNumber", Integer.class));
        assertEquals("red", TiledProps.get(placed, "team", "none", String.class));
        assertEquals("absent on both", "none", TiledProps.get(placed, "colour", "none", String.class));
    }

    @Test
    public void whatTheObjectSetsItselfWins() {
        var named = object(6);
        assertEquals("the tile's class still comes before the object's name", "spawner", TiledProps.key(named));
        assertEquals("blue", TiledProps.require(named, "team", String.class));
        assertEquals(1, (int) TiledProps.require(named, "playerNumber", Integer.class));

        var classed = object(7);
        assertEquals("crate", TiledProps.type(classed));
        assertEquals("crate", TiledProps.key(classed));
        assertEquals("a property the tile has is still inherited", 1, (int) TiledProps.require(classed, "playerNumber", Integer.class));
    }

    @Test
    public void anObjectThatIsNotATileObjectReadsOnlyItself() {
        var plain = object(8);
        assertNull(TiledProps.type(plain));
        assertEquals("plain", TiledProps.key(plain));
        assertEquals(-1, (int) TiledProps.get(plain, "playerNumber", -1, Integer.class));
    }

    @Test
    public void aSpawnerIsKeyedByTheTilesClass() {
        var seen = new StringBuilder();
        var spawner = new MapObjectSpawner()
                .on("spawner", (tilemap, object) -> seen.append("spawner#").append(TiledProps.id(object)).append(' '))
                .on("crate",   (tilemap, object) -> seen.append("crate#").append(TiledProps.id(object)).append(' '))
                .otherwise(    (tilemap, object) -> seen.append("other#").append(TiledProps.id(object)).append(' '));
        assertEquals(4, spawner.spawnAll(new Tilemap(map)));
        assertEquals("spawner#5 spawner#6 crate#7 other#8 ", seen.toString());
    }

    // ------------------------------------------------------------------------
    // Animated tiles
    // ------------------------------------------------------------------------

    @Test
    public void anAnimatedTileIsLoadedAsAClockedOne() {
        var ground = (TiledMapTileLayer) map.getLayers().get("ground");
        var tile = ground.getCell(0, 1).getTile(); // the csv's first row is the top one
        assertTrue(tile.getClass().getName(), tile instanceof ClockedAnimatedTile);
        assertEquals(2, tile.getId());
        assertSame("the tileset hands out the same one", tile, map.getTileSets().getTile(2));
        assertArrayEquals(new int[] { 100, 200, 100 }, ((ClockedAnimatedTile) tile).getAnimationIntervals());

        assertTrue("a tile without an animation stays static", ground.getCell(1, 1).getTile() instanceof StaticTiledMapTile);
        assertTrue(ground.getCell(3, 0).getTile() instanceof StaticTiledMapTile);
    }

    @Test
    public void spawnedLayersRunTheirAnimatedTilesOnTheWorldsSimulation() {
        var world = new World();
        for (int i = 0; i < 60; i++) world.update(SimulationStep.FIXED_DT); // the world is a second old when the map arrives
        var tilemap = new Tilemap(map);
        tilemap.spawn(world, TestMaps.Mask.SOLID, null, null);
        var layer = TileLayer.get(tilemap.layerEntities.first());
        var tile = (ClockedAnimatedTile) ((TiledMapTileLayer) map.getLayers().get("ground")).getCell(0, 1).getTile();

        assertEquals("the animation starts with the map", 0, layer.animationMillis());

        for (int i = 0; i < 15; i++) world.update(SimulationStep.FIXED_DT);
        assertEquals(250, layer.animationMillis(), 1);
        ClockedAnimatedTile.clockMillis = layer.animationMillis(); // what render() does before drawing
        assertEquals(1, tile.getCurrentFrameIndex());

        // nothing simulated, nothing animated: a hit pause, a frame step
        long before = layer.animationMillis();
        world.update(0f);
        assertEquals(before, layer.animationMillis());

        // spawned again (a reload), the animation starts over
        var again = new Tilemap(map);
        again.spawn(world, TestMaps.Mask.SOLID, null, null);
        assertEquals(0, TileLayer.get(again.layerEntities.first()).animationMillis());

        assertEquals("no step, the wall clock", -1, layer.animateOn(null).animationMillis());
    }
}
