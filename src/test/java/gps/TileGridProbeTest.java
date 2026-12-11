package gps;

import gps.pathfinder.CollisionMap;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import net.runelite.api.Client;

/**
 * Gated probe: prints GPS's collision map around tiles, for choosing transport stand and landing tiles.
 * '#' blocked, '.' open, '@' the centre; rows north at the top. Also says whether each centre is reachable
 * in the {@link DestinationsReachableTest} flood.
 *
 * <p>Run: {@code ./gradlew test --tests gps.TileGridProbeTest -Dgps.tiles="x y plane;x y plane"}.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class TileGridProbeTest
{
	private static final int R = 6;

	@Mock
	Client client;
	@Mock
	ShortestPathConfig config;

	@Test
	public void probe()
	{
		String tiles = System.getProperty("gps.tiles");
		Assume.assumeTrue("Enable with -Dgps.tiles=\"x y plane;...\"", tiles != null);
		ProbeReachability world = new ProbeReachability(client, config);
		CollisionMap map = world.map;
		for (String spec : tiles.split(";"))
		{
			String[] p = spec.trim().split(" ");
			int cx = Integer.parseInt(p[0]);
			int cy = Integer.parseInt(p[1]);
			int plane = Integer.parseInt(p[2]);
			StringBuilder out = new StringBuilder("PROBE grid " + spec.trim() + " reachable="
				+ world.reachable.contains(WorldPointUtil.packWorldPoint(cx, cy, plane)) + "\n");
			for (int y = cy + R; y >= cy - R; y--)
			{
				out.append(String.format("%5d ", y));
				for (int x = cx - R; x <= cx + R; x++)
				{
					boolean blocked = map.isBlocked(x, y, plane);
					boolean reach = world.reachable.contains(WorldPointUtil.packWorldPoint(x, y, plane));
					out.append(x == cx && y == cy ? '@' : blocked ? '#' : reach ? 'o' : '.');
				}
				out.append('\n');
			}
			out.append("      ").append(cx - R).append(" .. ").append(cx + R).append('\n');
			System.out.println(out);
		}
	}
}
