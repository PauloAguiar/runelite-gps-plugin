package gps;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Client;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

/**
 * Gated probe: which of another plugin's route targets (a TSV of {@code task, monster, label, x, y, plane, spawns},
 * e.g. the Slayer Best-in-Bank plugin's spawn areas) GPS can reach, with the world flooded as
 * {@link DestinationsReachableTest} floods it (every item and quest). An unreachable target gets the walking pocket
 * it sits in (size, an id so targets sharing a sealed cave group together, its bounding box, and GPS's own
 * known-unreachable pins inside it), the distance to the nearest reachable tile within 15 on its floor, and whether
 * another floor within 2 tiles is reachable.
 *
 * <p>Run: {@code ./gradlew test --tests gps.SlayerTargetsProbeTest -Dgps.slayerTargets=<in.tsv> -Dgps.slayerOut=<out.tsv>}.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class SlayerTargetsProbeTest
{
	private static final int POCKET_LIMIT = 150_000;
	private static final int NEAR = 15;

	@Mock
	Client client;
	@Mock
	ShortestPathConfig config;

	/** One sealed walking pocket: its size (-1 past the limit), id tile, box and the known pins inside. */
	private static final class Pocket
	{
		int tiles;
		int id = Integer.MAX_VALUE;
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		final List<String> pins = new ArrayList<>();
	}

	@Test
	public void probe() throws IOException
	{
		String in = System.getProperty("gps.slayerTargets");
		String out = System.getProperty("gps.slayerOut");
		Assume.assumeTrue("Enable with -Dgps.slayerTargets=<tsv> -Dgps.slayerOut=<tsv>",
			in != null && out != null && Files.isRegularFile(Paths.get(in)));
		// A maxed player: skill, total level and quest point gates open (the mock client otherwise reads 0 for all).
		org.mockito.Mockito.when(client.getBoostedSkillLevel(org.mockito.ArgumentMatchers.any(net.runelite.api.Skill.class)))
			.thenReturn(99);
		org.mockito.Mockito.when(client.getTotalLevel()).thenReturn(2277);
		org.mockito.Mockito.when(client.getVarpValue(net.runelite.api.gameval.VarPlayerID.QP)).thenReturn(300);
		ProbeReachability world = new ProbeReachability(client, config);
		Set<Integer> reachable = world.reachable;

		Map<String, Set<Integer>> knownPins = new LinkedHashMap<>();
		for (String line : Files.readAllLines(Paths.get("src/test/resources/expected-unreachable.tsv"), StandardCharsets.UTF_8))
		{
			if (line.isEmpty() || line.startsWith("#"))
			{
				continue;
			}
			String[] p = line.split("\t");
			knownPins.put(p[0] + " / " + p[1], Destinations.walkableTargets(world.map,
				WorldPointUtil.packWorldPoint(Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]))));
		}

		Map<Integer, Pocket> pocketOf = new HashMap<>();
		StringBuilder report = new StringBuilder("status\ttask\tmonster\tlabel\tx\ty\tplane\tspawns\tstandable"
			+ "\tpocket tiles\tpocket id\tnearest reachable\tpocket box\tother floor reachable\treachable planes at x y\tknown pins in pocket\n");
		int total = 0;
		int unreachable = 0;
		List<String> lines = Files.readAllLines(Paths.get(in), StandardCharsets.UTF_8);
		for (String line : lines.subList(1, lines.size()))
		{
			if (line.isEmpty())
			{
				continue;
			}
			String[] f = line.split("\t", -1);
			int x = Integer.parseInt(f[3]);
			int y = Integer.parseInt(f[4]);
			int plane = Integer.parseInt(f[5]);
			int packed = WorldPointUtil.packWorldPoint(x, y, plane);
			Set<Integer> targets = Destinations.walkableTargets(world.map, packed);
			total++;
			boolean ok = false;
			for (int t : targets)
			{
				if (reachable.contains(t))
				{
					ok = true;
					break;
				}
			}
			report.append(ok ? "ok" : "UNREACHABLE").append('\t').append(f[0]).append('\t').append(f[1]).append('\t')
				.append(f[2]).append('\t').append(x).append('\t').append(y).append('\t').append(plane).append('\t')
				.append(f[6]).append('\t').append(targets.size());
			if (ok)
			{
				report.append("\t\t\t\t\t\t\t\n");
				continue;
			}
			unreachable++;
			Pocket pocket = targets.isEmpty() ? null : pocketOf.get(targets.iterator().next());
			if (pocket == null && !targets.isEmpty())
			{
				ProbeReachability.Flood flood = world.flood(targets, POCKET_LIMIT, null, false);
				pocket = new Pocket();
				pocket.tiles = flood.limited ? -1 : flood.tiles.size();
				for (int t : flood.tiles)
				{
					pocketOf.put(t, pocket);
					pocket.id = Math.min(pocket.id, t);
					pocket.minX = Math.min(pocket.minX, WorldPointUtil.unpackWorldX(t));
					pocket.maxX = Math.max(pocket.maxX, WorldPointUtil.unpackWorldX(t));
					pocket.minY = Math.min(pocket.minY, WorldPointUtil.unpackWorldY(t));
					pocket.maxY = Math.max(pocket.maxY, WorldPointUtil.unpackWorldY(t));
				}
				for (Map.Entry<String, Set<Integer>> pin : knownPins.entrySet())
				{
					for (int t : pin.getValue())
					{
						if (flood.tiles.contains(t))
						{
							pocket.pins.add(pin.getKey());
							break;
						}
					}
				}
			}
			int best = Integer.MAX_VALUE;
			for (int dx = -NEAR; dx <= NEAR; dx++)
			{
				for (int dy = -NEAR; dy <= NEAR; dy++)
				{
					if (reachable.contains(WorldPointUtil.packWorldPoint(x + dx, y + dy, plane)))
					{
						best = Math.min(best, Math.max(Math.abs(dx), Math.abs(dy)));
					}
				}
			}
			boolean otherFloor = false;
			for (int p = 0; p < 4; p++)
			{
				for (int dx = -2; dx <= 2 && p != plane; dx++)
				{
					for (int dy = -2; dy <= 2; dy++)
					{
						otherFloor |= reachable.contains(WorldPointUtil.packWorldPoint(x + dx, y + dy, p));
					}
				}
			}
			report.append('\t');
			if (pocket != null)
			{
				report.append(pocket.tiles < 0 ? ">" + POCKET_LIMIT : String.valueOf(pocket.tiles)).append('\t')
					.append(WorldPointUtil.unpackWorldX(pocket.id)).append(' ').append(WorldPointUtil.unpackWorldY(pocket.id))
					.append(' ').append(WorldPointUtil.unpackWorldPlane(pocket.id));
			}
			else
			{
				report.append('\t');
			}
			report.append('\t').append(best == Integer.MAX_VALUE ? ">" + NEAR : String.valueOf(best)).append('\t');
			if (pocket != null)
			{
				report.append(pocket.minX).append('-').append(pocket.maxX).append(' ').append(pocket.minY).append('-')
					.append(pocket.maxY);
			}
			StringBuilder planes = new StringBuilder();
			for (int p = 0; p < 4; p++)
			{
				for (int t : Destinations.walkableTargets(world.map, WorldPointUtil.packWorldPoint(x, y, p)))
				{
					if (reachable.contains(t))
					{
						planes.append(planes.length() == 0 ? "" : ",").append(p);
						break;
					}
				}
			}
			report.append('\t').append(otherFloor ? "yes" : "").append('\t').append(planes).append('\t');
			if (pocket != null && !pocket.pins.isEmpty())
			{
				report.append(pocket.pins.size()).append(": ")
					.append(String.join("; ", pocket.pins.subList(0, Math.min(4, pocket.pins.size()))));
			}
			report.append('\n');
		}
		Path outPath = Paths.get(out);
		Files.write(outPath, report.toString().getBytes(StandardCharsets.UTF_8));
		System.out.println("PROBE slayer targets: " + total + " checked, " + unreachable + " unreachable -> " + outPath);
	}
}
