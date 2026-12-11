package gps;

import gps.pathfinder.CollisionMap;
import gps.pathfinder.SplitFlagMap;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Assume;
import org.junit.Test;

/**
 * Gated probe: for land boxes ("minX minY maxX maxY" per line), the nearest wet tile (sailable and
 * blocked): smallest Chebyshev distance to the box, then the most wet tiles in its 5x5 window,
 * then lowest y, then lowest x. Run: ./gradlew test --tests gps.SeaSideProbeTest -Dgps.seaSide=<file>
 */
public class SeaSideProbeTest
{
	@Test
	public void probe() throws Exception
	{
		String in = System.getProperty("gps.seaSide");
		Assume.assumeTrue(in != null);
		CollisionMap map = new CollisionMap(SplitFlagMap.fromResources());
		StringBuilder out = new StringBuilder();
		for (String line : Files.readAllLines(Paths.get(in)))
		{
			if (line.trim().isEmpty())
			{
				continue;
			}
			String[] p = line.trim().split(" ");
			int x0 = Integer.parseInt(p[0]);
			int y0 = Integer.parseInt(p[1]);
			int x1 = Integer.parseInt(p[2]);
			int y1 = Integer.parseInt(p[3]);
			int bestR = Integer.MAX_VALUE;
			int bestOpen = -1;
			int bx = 0;
			int by = 0;
			for (int y = y0 - 6; y <= y1 + 6; y++)
			{
				for (int x = x0 - 6; x <= x1 + 6; x++)
				{
					if (!wet(map, x, y))
					{
						continue;
					}
					int r = Math.max(Math.max(x0 - x, x - x1), Math.max(y0 - y, y - y1));
					r = Math.max(r, 0);
					int open = 0;
					for (int dx = -2; dx <= 2; dx++)
					{
						for (int dy = -2; dy <= 2; dy++)
						{
							open += wet(map, x + dx, y + dy) ? 1 : 0;
						}
					}
					if (r < bestR || r == bestR && open > bestOpen)
					{
						bestR = r;
						bestOpen = open;
						bx = x;
						by = y;
					}
				}
			}
			out.append(line.trim()).append('\t').append(bx).append(' ').append(by).append('\t').append(bestR)
				.append('\t').append(bestOpen).append('\n');
		}
		Files.write(Paths.get(in + ".out"), out.toString().getBytes());
	}

	private static boolean wet(CollisionMap map, int x, int y)
	{
		return SailingSea.isSailable(WorldPointUtil.packWorldPoint(x, y, 0)) && map.isBlocked(x, y, 0);
	}
}
