package gps;

import java.awt.Rectangle;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.worldmap.WorldMap;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.when;

/**
 * Plan step L13: the world-map projection, out of the plugin class. A world point projects to
 * the map widget's pixels from the map's zoom, centre and bounds; a pixel projects back to the
 * world point (the shift-click "Set GPS Target" on the world map); no map widget means no
 * projection. Both overlays use the same tile footprint at fractional zoom.
 */
@RunWith(MockitoJUnitRunner.class)
public class WorldMapProjectionTest
{
	@Mock
	Client client;
	@Mock
	WorldMap worldMap;
	@Mock
	Widget mapWidget;

	@Test
	public void projectsThereAndBack()
	{
		when(client.getWorldMap()).thenReturn(worldMap);
		when(worldMap.getWorldMapZoom()).thenReturn(4f);
		when(worldMap.getWorldMapPosition()).thenReturn(new Point(3200, 3200));
		when(client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER)).thenReturn(mapWidget);
		when(mapWidget.getBounds()).thenReturn(new Rectangle(100, 50, 800, 600));
		WorldMapProjection projection = new WorldMapProjection(client);

		int point = WorldPointUtil.packWorldPoint(3210, 3210, 0);
		assertEquals(542, projection.view().pixelX(point));
		assertEquals(308, projection.view().pixelY(point));
		assertEquals(new Rectangle(540, 306, 4, 4), projection.view().tileBounds(point));
		assertEquals("a pixel maps back to the tile it shows", point, projection.worldPointAt(542, 308));
	}

	@Test
	public void tileBoundsRespectBothAxesAtFractionalZoom()
	{
		WorldMapProjection.View view = new WorldMapProjection.View(
			new Rectangle(100, 50, 799, 601), new Point(3200, 3200), 2.5f);
		int tile = WorldPointUtil.packWorldPoint(3211, 3210, 0);
		assertEquals(new Rectangle(526, 323, 3, 2), view.tileBounds(tile));
	}

	@Test
	public void noMapWidgetMeansNoProjection()
	{
		WorldMapProjection projection = new WorldMapProjection(client);
		assertNull(projection.view());
		assertEquals(WorldPointUtil.UNDEFINED, projection.worldPointAt(542, 308));
	}
}
