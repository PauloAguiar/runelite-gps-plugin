package gps;

import gps.transport.Transport;
import gps.transport.TransportLoader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.cache.EntityOpsDefinition;
import net.runelite.cache.ObjectManager;
import net.runelite.cache.definitions.ObjectDefinition;
import net.runelite.cache.fs.Store;
import net.runelite.cache.region.Location;
import net.runelite.cache.region.Region;
import net.runelite.cache.region.RegionLoader;
import net.runelite.cache.util.XteaKeyManager;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

/**
 * Gated probe: checks candidate dungeon entrances (another plugin's leads, a TSV of
 * {@code pins, origin, landing, name, object, link, exit object, exit stand, exit landing, ...})
 * against the game cache and GPS's own data before any becomes a row: the entrance object is
 * placed next to the stand tile with the action named, the exit object likewise, the tiles are
 * walkable in GPS's map, which side GPS reaches already, how much new ground the landing opens,
 * and whether GPS has rows for either object already (perhaps with other tiles).
 *
 * <p>Run: {@code ./gradlew test --tests gps.EntranceCandidateProbeTest -Dgps.entrances=<tsv>
 * -Dgps.cacheDir=<cache>}; writes {@code build/wm-gaps/entrances-checked.tsv}.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class EntranceCandidateProbeTest
{
	private static final int BRIDGE_FLAG = 2;
	private static final int NEAR = 3;

	@Mock
	Client client;
	@Mock
	ShortestPathConfig config;

	static final class Placed
	{
		final int id;
		final int x;
		final int y;
		final int plane;
		final String name;
		final String ops;

		Placed(int id, int x, int y, int plane, String name, String ops)
		{
			this.id = id;
			this.x = x;
			this.y = y;
			this.plane = plane;
			this.name = name;
			this.ops = ops;
		}
	}

	@Test
	public void probe() throws IOException
	{
		String path = System.getProperty("gps.entrances");
		Assume.assumeTrue("Enable with -Dgps.entrances=<tsv> -Dgps.cacheDir=<cache>", path != null);
		ProbeReachability world = new ProbeReachability(client, config);
		Map<Integer, Set<Transport>> all = TransportLoader.loadAllFromResources();
		Map<Integer, List<String>> rowsByObject = new HashMap<>();
		for (Set<Transport> set : all.values())
		{
			for (Transport t : set)
			{
				String info = t.getObjectInfo();
				int space = info == null ? -1 : info.lastIndexOf(' ');
				if (space > 0 && info.substring(space + 1).matches("\\d+"))
				{
					rowsByObject.computeIfAbsent(Integer.parseInt(info.substring(space + 1)), k -> new ArrayList<>())
						.add(point(t.getOrigin()) + ">" + point(t.getDestination()));
				}
			}
		}
		Map<Long, List<Placed>> byCell = placements(new File(System.getProperty("gps.cacheDir")));

		StringBuilder out = new StringBuilder("# verdict\tpins\tname\tobject\torigin\tlanding\texit\texit stand\texit landing"
			+ "\tentrance in cache\texit in cache\torigin reachable\tlanding walkable\tnew ground\texit landing reachable"
			+ "\tGPS rows of the entrance object\tGPS rows of the exit object\twiki\n");
		for (String line : Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8))
		{
			if (line.isEmpty() || line.startsWith("#"))
			{
				continue;
			}
			String[] f = line.split("\t", -1);
			int origin = parse(f[1]);
			int landing = parse(f[2]);
			int object = Integer.parseInt(f[4]);
			String exitText = f[6];
			Integer exitObject = null;
			Integer exitAt = null;
			if (!exitText.isEmpty())
			{
				String[] at = exitText.substring(exitText.lastIndexOf('@') + 1).split(" ");
				exitAt = WorldPointUtil.packWorldPoint(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
			}
			Placed entrance = find(byCell, origin, object, null);
			Placed exit = exitAt == null ? null : find(byCell, exitAt, -1, f[9]);
			if (exit != null)
			{
				exitObject = exit.id;
			}
			int snapped = world.snap(landing, 2);
			boolean landingWalkable = !world.map.isBlocked(WorldPointUtil.unpackWorldX(snapped), WorldPointUtil.unpackWorldY(snapped),
				WorldPointUtil.unpackWorldPlane(snapped));
			boolean originReach = world.reachable.contains(world.snap(origin, 2));
			boolean landingReach = world.reachable.contains(snapped);
			int ground = landingReach ? 0 : world.flood(List.of(snapped), 150_000, world.reachable, true).tiles.size();
			Integer exitLanding = f[8].isEmpty() ? null : parse(f[8]);
			boolean exitBack = exitLanding != null && world.reachable.contains(world.snap(exitLanding, 2));
			List<String> entranceRows = rowsByObject.getOrDefault(object, List.of());
			List<String> exitRows = exitObject == null ? List.of() : rowsByObject.getOrDefault(exitObject, List.of());
			String verdict = entrance == null ? "entrance not in cache"
				: !landingWalkable ? "landing not in GPS map"
				: landingReach ? "GPS reaches it already"
				: !originReach ? "origin unreachable"
				: exit == null ? "no exit found"
				: "candidate";
			out.append(String.join("\t", verdict, f[0], f[3], String.valueOf(object), f[1], f[2], exitText, f[7], f[8],
				entrance == null ? "" : entrance.name + " (" + entrance.ops + ") @" + entrance.x + "," + entrance.y + "," + entrance.plane,
				exit == null ? "" : exit.id + " " + exit.name + " (" + exit.ops + ") @" + exit.x + "," + exit.y + "," + exit.plane,
				String.valueOf(originReach), String.valueOf(landingWalkable), String.valueOf(ground), String.valueOf(exitBack),
				String.join(" ", entranceRows.subList(0, Math.min(4, entranceRows.size()))),
				String.join(" ", exitRows.subList(0, Math.min(4, exitRows.size()))), f.length > 10 ? f[10] : "")).append('\n');
		}
		Path dir = Paths.get("build/wm-gaps");
		Files.createDirectories(dir);
		Files.write(dir.resolve("entrances-checked.tsv"), out.toString().getBytes(StandardCharsets.UTF_8));
		Map<String, Integer> verdicts = new java.util.TreeMap<>();
		for (String l : out.toString().split("\n"))
		{
			if (!l.startsWith("#"))
			{
				verdicts.merge(l.split("\t")[0], 1, Integer::sum);
			}
		}
		System.out.println("PROBE verdicts " + verdicts);
	}

	/** The object of that id (or, for -1, any object whose name and action fit) within NEAR tiles of the tile. */
	private static Placed find(Map<Long, List<Placed>> byCell, int tile, int id, String nameAction)
	{
		int x = WorldPointUtil.unpackWorldX(tile);
		int y = WorldPointUtil.unpackWorldY(tile);
		int plane = WorldPointUtil.unpackWorldPlane(tile);
		Placed best = null;
		for (int cx = (x - NEAR) >> 3; cx <= (x + NEAR) >> 3; cx++)
		{
			for (int cy = (y - NEAR) >> 3; cy <= (y + NEAR) >> 3; cy++)
			{
				for (Placed p : byCell.getOrDefault((long) cx << 20 | cy, List.of()))
				{
					if (p.plane != plane || Math.abs(p.x - x) > NEAR || Math.abs(p.y - y) > NEAR)
					{
						continue;
					}
					boolean fits = id >= 0 ? p.id == id
						: nameAction != null && !nameAction.isEmpty() && p.ops.toLowerCase(Locale.ROOT)
						.contains(nameAction.split(" ")[0].toLowerCase(Locale.ROOT))
						&& nameAction.toLowerCase(Locale.ROOT).contains(p.name.toLowerCase(Locale.ROOT));
					if (fits && (best == null || Math.max(Math.abs(p.x - x), Math.abs(p.y - y))
						< Math.max(Math.abs(best.x - x), Math.abs(best.y - y))))
					{
						best = p;
					}
				}
			}
		}
		return best;
	}

	/** Every named object with an action, on its game floor, by 8x8 cell. */
	private static Map<Long, List<Placed>> placements(File cacheDir) throws IOException
	{
		Map<Long, List<Placed>> byCell = new HashMap<>();
		try (Store store = new Store(cacheDir))
		{
			store.load();
			ObjectManager objects = new ObjectManager(store);
			objects.load();
			RegionLoader regions = new RegionLoader(store, new XteaKeyManager());
			regions.loadRegions();
			Map<Integer, String[]> named = new HashMap<>();
			for (Region region : regions.getRegions())
			{
				for (Location loc : region.getLocations())
				{
					String[] nameOps = named.computeIfAbsent(loc.getId(), id -> nameAndOps(objects, id));
					if (nameOps == null)
					{
						continue;
					}
					int x = loc.getPosition().getX();
					int y = loc.getPosition().getY();
					boolean bridge = (region.getTileSetting(1, x - region.getBaseX(), y - region.getBaseY()) & BRIDGE_FLAG) != 0;
					int z = loc.getPosition().getZ();
					int plane = bridge && z > 0 ? z - 1 : z;
					byCell.computeIfAbsent((long) (x >> 3) << 20 | (y >> 3), k -> new ArrayList<>())
						.add(new Placed(loc.getId(), x, y, plane, nameOps[0], nameOps[1]));
				}
			}
		}
		return byCell;
	}

	/** Name and every op of an object, its varbit states' included; null when it has none. */
	private static String[] nameAndOps(ObjectManager objects, int id)
	{
		ObjectDefinition def = objects.getObject(id);
		if (def == null)
		{
			return null;
		}
		List<ObjectDefinition> states = new ArrayList<>();
		states.add(def);
		if (def.getConfigChangeDest() != null)
		{
			for (int s : def.getConfigChangeDest())
			{
				ObjectDefinition d = s < 0 ? null : objects.getObject(s);
				if (d != null)
				{
					states.add(d);
				}
			}
		}
		String name = null;
		List<String> ops = new ArrayList<>();
		for (ObjectDefinition s : states)
		{
			if (name == null && s.getName() != null && !"null".equals(s.getName()))
			{
				name = s.getName();
			}
			EntityOpsDefinition e = s.getOps();
			if (e != null && e.ops != null)
			{
				for (EntityOpsDefinition.Op op : e.ops)
				{
					if (op != null && op.text != null && !ops.contains(op.text))
					{
						ops.add(op.text);
					}
				}
			}
		}
		return name == null || ops.isEmpty() ? null : new String[]{name, String.join("/", ops)};
	}

	private static int parse(String text)
	{
		String[] p = text.trim().split(" ");
		return WorldPointUtil.packWorldPoint(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
	}

	private static String point(int packed)
	{
		return WorldPointUtil.unpackWorldX(packed) + "," + WorldPointUtil.unpackWorldY(packed) + "," + WorldPointUtil.unpackWorldPlane(packed);
	}
}
