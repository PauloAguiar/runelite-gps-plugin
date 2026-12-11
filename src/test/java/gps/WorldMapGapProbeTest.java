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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.runelite.api.Client;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

/**
 * Gated probe: sorts another plugin's travel edges that GPS has no row for (a TSV of
 * {@code kind, status, origin, destination, name, needs, source}, e.g. Reimagined World Map's,
 * compared by a script) by what they would change for GPS: already walkable in GPS's collision
 * map, opening ground GPS cannot reach (with the {@code expected-unreachable.tsv} pins that
 * ground holds), or another way between places GPS reaches already. Leads for checking against
 * the game, never rows.
 *
 * <p>Run: {@code ./gradlew test --tests gps.WorldMapGapProbeTest -Dgps.wmGaps=<edges.tsv>};
 * writes {@code build/wm-gaps/classified.tsv} and {@code summary.txt}.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class WorldMapGapProbeTest
{
	/** Walking this many steps or fewer between a passage's ends: GPS's map is open there already. */
	private static final int WALKABLE_STEPS = 40;
	private static final int SNAP = 2;
	private static final int POCKET_LIMIT = 150_000;

	@Mock
	Client client;
	@Mock
	ShortestPathConfig config;

	@Test
	public void probe() throws IOException
	{
		String edgesPath = System.getProperty("gps.wmGaps");
		Assume.assumeTrue("Enable with -Dgps.wmGaps=<edges.tsv>", edgesPath != null && Files.isRegularFile(Paths.get(edgesPath)));
		ProbeReachability world = new ProbeReachability(client, config);
		Set<Integer> reachable = world.reachable;

		// The listed unreachable pins, each as the tiles a route to it may end on.
		Map<String, Set<Integer>> pins = new LinkedHashMap<>();
		for (String line : Files.readAllLines(Paths.get("src/test/resources/expected-unreachable.tsv"), StandardCharsets.UTF_8))
		{
			if (line.isEmpty() || line.startsWith("#"))
			{
				continue;
			}
			String[] f = line.split("\t");
			int packed = WorldPointUtil.packWorldPoint(Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]));
			pins.put(f[0] + " / " + f[1], Destinations.walkableTargets(world.map, packed));
		}

		// Pockets already flooded, so edges into the same ground share one flood.
		List<Set<Integer>> pockets = new ArrayList<>();
		Map<Set<Integer>, List<String>> pinsIn = new HashMap<>();

		StringBuilder out = new StringBuilder("# kind\tclass\twalk steps\tpins freed\torigin\tdestination\tname\tneeds\tsource\tpins (first 3)\n");
		Map<String, Map<String, Integer>> counts = new TreeMap<>();
		Set<String> freedPins = new TreeSet<>();
		for (String line : Files.readAllLines(Paths.get(edgesPath), StandardCharsets.UTF_8))
		{
			if (line.isEmpty() || line.startsWith("#"))
			{
				continue;
			}
			String[] f = line.split("\t", -1);
			String kind = f[0];
			String status = f[1];
			if (!status.equals("missing") && !status.equals("dest"))
			{
				continue;
			}
			Integer origin = parse(f[2]);
			Integer dest = parse(f[3]);
			if (dest == null)
			{
				continue;
			}
			boolean passage = !kind.equals("teleport") && !kind.startsWith("network");
			int d = world.snap(dest, SNAP);
			Integer o = origin == null ? null : world.snap(origin, SNAP);
			boolean destReach = reachable.contains(d);
			boolean originReach = o == null || reachable.contains(o);
			int steps = passage && o != null && WorldPointUtil.unpackWorldPlane(o) == WorldPointUtil.unpackWorldPlane(d)
				? world.walkSteps(o, d, WALKABLE_STEPS) : -1;

			String cls;
			List<String> freed = List.of();
			if (steps >= 0)
			{
				cls = kind.equals("gate") ? "gate open in GPS" : "walkable in GPS";
			}
			else if (!destReach)
			{
				Set<Integer> pocket = null;
				for (Set<Integer> p : pockets)
				{
					if (p.contains(d))
					{
						pocket = p;
						break;
					}
				}
				if (pocket == null)
				{
					pocket = world.flood(List.of(d), POCKET_LIMIT, reachable, true).tiles;
					pockets.add(pocket);
					List<String> inside = new ArrayList<>();
					for (Map.Entry<String, Set<Integer>> pin : pins.entrySet())
					{
						for (int t : pin.getValue())
						{
							if (pocket.contains(t))
							{
								inside.add(pin.getKey());
								break;
							}
						}
					}
					pinsIn.put(pocket, inside);
				}
				freed = pinsIn.get(pocket);
				cls = originReach ? "opens ground" : "both ends unreachable";
				if (originReach)
				{
					freedPins.addAll(freed);
				}
			}
			else
			{
				cls = originReach ? "another way" : "origin unreachable";
			}
			counts.computeIfAbsent(kind, k -> new TreeMap<>()).merge(cls, 1, Integer::sum);
			out.append(kind).append('\t').append(cls).append('\t').append(steps).append('\t').append(freed.size())
				.append('\t').append(f[2]).append('\t').append(f[3]).append('\t').append(f[4]).append('\t').append(f[5])
				.append('\t').append(f[6]).append('\t').append(String.join(" | ", freed.subList(0, Math.min(3, freed.size()))))
				.append('\n');
		}

		StringBuilder summary = new StringBuilder();
		summary.append(String.format(Locale.ROOT, "%-24s %s%n", "kind", "classes"));
		for (Map.Entry<String, Map<String, Integer>> e : counts.entrySet())
		{
			summary.append(String.format(Locale.ROOT, "%-24s %s%n", e.getKey(), e.getValue()));
		}
		summary.append("expected-unreachable pins in ground the edges open: ").append(freedPins.size()).append(" of ").append(pins.size()).append('\n');
		Path dir = Paths.get("build/wm-gaps");
		Files.createDirectories(dir);
		Files.write(dir.resolve("classified.tsv"), out.toString().getBytes(StandardCharsets.UTF_8));
		Files.write(dir.resolve("summary.txt"), summary.toString().getBytes(StandardCharsets.UTF_8));
		System.out.print("PROBE " + summary.toString().replace("\n", "\nPROBE "));
		System.out.println("written to " + dir.toAbsolutePath());
	}

	/** Whether GPS's map lets one step between tile pairs: {@code -Dgps.edges="x y z>x y z;..."}. */
	@Test
	public void edges()
	{
		String spec = System.getProperty("gps.edges");
		Assume.assumeTrue("Enable with -Dgps.edges=\"x y z>x y z;...\"", spec != null);
		ProbeReachability world = new ProbeReachability(client, config);
		for (String pair : spec.split(";"))
		{
			String[] ends = pair.split(">");
			int a = parse(ends[0]);
			int b = parse(ends[1]);
			System.out.println("PROBE edge " + pair.trim() + ": a->b " + world.map.canStep(a, b) + ", b->a " + world.map.canStep(b, a)
				+ ", a reachable " + world.reachable.contains(a) + ", b reachable " + world.reachable.contains(b));
		}
	}

	private static Integer parse(String text)
	{
		String[] p = text.trim().split(" ");
		if (p.length != 3)
		{
			return null;
		}
		return WorldPointUtil.packWorldPoint(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
	}
}
