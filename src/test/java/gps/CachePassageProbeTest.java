package gps;

import gps.pathfinder.CollisionMap;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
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

import static org.mockito.Mockito.when;

/**
 * Gated probe: which ladders, stairs and entrances in the game cache would open the pins of
 * {@code expected-unreachable.tsv}. Each pin's pocket (what it reaches on foot and by transport,
 * the same steps as {@link DestinationsReachableTest}'s flood) is searched for passage objects on
 * its edge; each is paired with a passage object a floor up or down nearby, or at the dungeon
 * offset (y ± 6400), whose far side lands on ground reachable from Lumbridge. The game cache
 * does not say where a passage leads, so a pair is a lead for a capture or a probe, never a row.
 *
 * <p>Run: {@code ./gradlew test --tests gps.CachePassageProbeTest -Dgps.cachePassages=true
 * -Dgps.cacheDir=<tooling>/cache} (the cache the shipped collision map was dumped from). Writes
 * {@code build/cache-passages/report.txt} and {@code candidates.tsv}.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class CachePassageProbeTest
{
	private static final int INSTANCE_MIN_Y = 4160;
	private static final int INSTANCE_MAX_Y = 8000;
	/** Underground copies of the surface sit this far north. */
	private static final int DUNGEON_OFFSET = 6400;
	/** A pocket bigger than this is reported as large and not searched further. */
	private static final int POCKET_LIMIT = 150_000;
	/** Stairs and ladders: the other floor's object within this many tiles of this one's footprint. */
	private static final int NEAR_RADIUS = 4;
	/** Dungeon entrances: the other end within this many tiles of the offset point. */
	private static final int FAR_RADIUS = 24;
	/** A transport row of the same object within this many tiles counts as already mapped. */
	private static final int ROW_RADIUS = 3;
	private static final int BRIDGE_FLAG = 2;

	/** Passage verbs (lowercase prefixes); levers, boats and teleports have no pairable other end. */
	private static final String[] PASSAGE_VERBS = {
		"climb", "ascend", "descend", "enter", "exit", "leave", "escape", "go-", "walk-up",
		"walk-down", "squeeze", "crawl", "pass", "jump-down", "jump-up", "top-floor", "bottom-floor",
	};
	/** Same-floor obstacles (stiles, walls): agility shortcuts, not ways between floors or into dungeons. */
	private static final String[] SAME_FLOOR_VERBS = {"climb-over", "climb-across", "climb-on", "climb-under"};
	private static final String[] UP_VERBS = {"climb-up", "climb up", "ascend", "go-up", "walk-up", "jump-up", "top-floor"};
	private static final String[] DOWN_VERBS = {"climb-down", "climb down", "descend", "go-down", "walk-down", "jump-down", "bottom-floor"};
	/** Into a dungeon from above, and out of one: a dungeon pair has one of each. */
	private static final String[] IN_VERBS = {"enter", "climb-down", "climb down", "descend", "go-down", "jump-down", "walk-down"};
	private static final String[] OUT_VERBS = {"exit", "leave", "escape", "climb-up", "climb up", "ascend", "go-up", "jump-up", "walk-up"};
	/** Object ids this close are likely one passage's two ends (cave entrance 60166, its exit 60167). */
	private static final int ID_CLOSE = 10;
	/** Partners kept per pocket object, best first. */
	private static final int PARTNERS_KEPT = 2;
	private static final String[] CONFIDENCE = {"strong", "likely", "weak"};

	enum Way
	{
		UP, DOWN, BOTH, OTHER
	}

	/** Which way a passage goes between the surface and a dungeon; NONE when its verbs do not say. */
	enum Side
	{
		IN, OUT, NONE
	}

	/** A pocket object's likely other end, and how sure the pairing is. */
	static final class Lead
	{
		final Placement other;
		final boolean near;
		/** 0 strong (a floor pair, or opposite verbs and close ids), 1 likely (opposite verbs), 2 weak. */
		final int confidence;
		final int rank;

		Lead(Placement other, boolean near, int confidence, int rank)
		{
			this.other = other;
			this.near = near;
			this.confidence = confidence;
			this.rank = rank;
		}
	}

	static final class Placement
	{
		final int id;
		final String name;
		final String ops;
		final Way way;
		final Side side;
		final int x;
		final int y;
		final int plane;
		final int sizeX;
		final int sizeY;

		Placement(int id, String name, String ops, Way way, int x, int y, int plane, int sizeX, int sizeY)
		{
			this.id = id;
			this.name = name;
			this.ops = ops;
			this.way = way;
			this.side = side(ops);
			this.x = x;
			this.y = y;
			this.plane = plane;
			this.sizeX = sizeX;
			this.sizeY = sizeY;
		}

		/** Chebyshev distance between this footprint and a point. */
		int distanceTo(int px, int py)
		{
			int dx = px < x ? x - px : px > x + sizeX - 1 ? px - (x + sizeX - 1) : 0;
			int dy = py < y ? y - py : py > y + sizeY - 1 ? py - (y + sizeY - 1) : 0;
			return Math.max(dx, dy);
		}

		/** Chebyshev distance between two footprints. */
		int distanceTo(Placement o)
		{
			int dx = Math.max(0, Math.max(o.x - (x + sizeX - 1), x - (o.x + o.sizeX - 1)));
			int dy = Math.max(0, Math.max(o.y - (y + sizeY - 1), y - (o.y + o.sizeY - 1)));
			return Math.max(dx, dy);
		}

		String describe()
		{
			return name + " (" + ops + ") " + id + " @" + x + "," + y + "," + plane;
		}
	}

	static final class Pocket
	{
		final List<String> pins = new ArrayList<>();
		final Set<Integer> tiles;
		final boolean leaks;
		final boolean large;

		Pocket(Set<Integer> tiles, boolean leaks, boolean large)
		{
			this.tiles = tiles;
			this.leaks = leaks;
			this.large = large;
		}
	}

	@Mock
	Client client;
	@Mock
	ShortestPathConfig config;

	private ProbeReachability world;
	private CollisionMap map;

	@Test
	public void probe() throws IOException
	{
		Assume.assumeTrue("Enable with -Dgps.cachePassages=true -Dgps.cacheDir=<cache>", Boolean.getBoolean("gps.cachePassages"));
		File cacheDir = new File(System.getProperty("gps.cacheDir", ""));
		Assume.assumeTrue("No cache at " + cacheDir, new File(cacheDir, "main_file_cache.dat2").isFile());

		long started = System.currentTimeMillis();
		// -Dgps.maxLevels=true: a maxed player, to tell pins behind a level-gated row from real data gaps.
		if (Boolean.getBoolean("gps.maxLevels"))
		{
			when(client.getBoostedSkillLevel(org.mockito.ArgumentMatchers.any())).thenReturn(99);
			when(client.getRealSkillLevel(org.mockito.ArgumentMatchers.any())).thenReturn(99);
			when(client.getTotalLevel()).thenReturn(2277);
			when(client.getVarpValue(net.runelite.api.gameval.VarPlayerID.QP)).thenReturn(300);
		}
		world = new ProbeReachability(client, config);
		map = world.map;
		Set<Integer> reachable = world.reachable;
		System.out.println("PROBE reachable from Lumbridge: " + reachable.size() + " tiles");

		List<Pocket> pockets = new ArrayList<>();
		int pins = 0;
		int nowReachable = 0;
		for (String line : Files.readAllLines(Paths.get("src/test/resources/expected-unreachable.tsv"), StandardCharsets.UTF_8))
		{
			if (line.isEmpty() || line.startsWith("#"))
			{
				continue;
			}
			String[] f = line.split("\t");
			int packed = WorldPointUtil.packWorldPoint(Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]));
			pins++;
			Set<Integer> targets = Destinations.walkableTargets(map, packed);
			if (targets.stream().anyMatch(reachable::contains))
			{
				nowReachable++;
				continue;
			}
			Pocket pocket = pockets.stream().filter(p -> targets.stream().anyMatch(p.tiles::contains)).findFirst().orElse(null);
			if (pocket == null)
			{
				pocket = pocket(targets, reachable);
				pockets.add(pocket);
			}
			pocket.pins.add(f[0] + " / " + f[1] + " @" + f[2] + "," + f[3] + "," + f[4]);
		}
		System.out.println("PROBE pins " + pins + ", now reachable " + nowReachable + ", pockets " + pockets.size());

		List<Placement> placements = loadPassages(cacheDir);
		System.out.println("PROBE cache passage placements: " + placements.size());
		Map<Long, List<Placement>> byCell = new HashMap<>();
		for (Placement p : placements)
		{
			byCell.computeIfAbsent(cell(p.x, p.y), k -> new ArrayList<>()).add(p);
		}
		List<int[]> rows = transportRows();

		// Per pocket: its unmapped leads, best first. Confidence 0 strong, 1 likely, 2 weak; 3 = only mapped leads.
		StringBuilder tsv = new StringBuilder("# pins\tconfidence\tkind\tpocket_object\tstand\tother_object\tlanding\n");
		List<List<String>> sections = new ArrayList<>();
		for (int i = 0; i < 5; i++)
		{
			sections.add(new ArrayList<>());
		}
		int[] pocketsBy = new int[5];
		int[] pinsBy = new int[5];
		int leaking = 0;
		int large = 0;
		for (Pocket pocket : pockets)
		{
			leaking += pocket.leaks ? 1 : 0;
			large += pocket.large ? 1 : 0;
			List<Object[]> found = new ArrayList<>();
			boolean anyMapped = false;
			for (Placement a : edgeObjects(pocket, byCell))
			{
				Integer stand = ringTile(a, a.plane, pocket.tiles::contains);
				if (stand == null)
				{
					continue;
				}
				int kept = 0;
				for (Lead lead : partners(a, byCell))
				{
					Placement b = lead.other;
					Integer landing = kept < PARTNERS_KEPT ? ringTile(b, b.plane, reachable::contains) : null;
					if (landing == null)
					{
						continue;
					}
					kept++;
					// The way in is what the pocket lacks; a row only the other way is the strongest lead of all.
					if (mapped(rows, b, a))
					{
						anyMapped = true;
						continue;
					}
					boolean reverse = mapped(rows, a, b);
					found.add(new Object[]{reverse ? new Lead(b, lead.near, 0, -1) : lead, a, b, stand, landing, reverse});
				}
			}
			found.sort(java.util.Comparator.comparingInt((Object[] o) -> ((Lead) o[0]).confidence)
				.thenComparingInt(o -> ((Lead) o[0]).rank));
			int best = found.isEmpty() ? (anyMapped ? 3 : 4) : ((Lead) found.get(0)[0]).confidence;
			pocketsBy[best]++;
			pinsBy[best] += pocket.pins.size();
			List<String> section = sections.get(best);
			section.add(String.format(Locale.ROOT, "%d pins, pocket %d tiles%s%s: %s", pocket.pins.size(),
				pocket.tiles.size(), pocket.leaks ? " (leaks out)" : "", pocket.large ? " (large)" : "",
				String.join(" | ", pocket.pins.subList(0, Math.min(3, pocket.pins.size())))));
			for (Object[] o : found.subList(0, Math.min(4, found.size())))
			{
				Lead lead = (Lead) o[0];
				Placement a = (Placement) o[1];
				Placement b = (Placement) o[2];
				String kind = (boolean) o[5] ? "reverse" : lead.near ? "floor" : "dungeon";
				section.add(String.format(Locale.ROOT, "    %s %-7s %s -> %s, stand %s, landing %s",
					CONFIDENCE[lead.confidence], kind, a.describe(), b.describe(), point((int) o[3]), point((int) o[4])));
				tsv.append(pocket.pins.size()).append('\t').append(CONFIDENCE[lead.confidence]).append('\t').append(kind)
					.append('\t').append(a.describe()).append('\t').append(point((int) o[3]))
					.append('\t').append(b.describe()).append('\t').append(point((int) o[4])).append('\n');
			}
		}

		StringBuilder head = new StringBuilder();
		head.append("Cache passage probe (").append(cacheDir).append(")\n");
		head.append(String.format(Locale.ROOT,
			"pins %d (now reachable %d) in %d pockets; %d pockets leak out (one way only), %d large%n"
				+ "best unmapped lead strong: %d pockets / %d pins; likely: %d / %d; weak: %d / %d%n"
				+ "a way in is already mapped: %d / %d; no lead: %d / %d%n%n",
			pins, nowReachable, pockets.size(), leaking, large, pocketsBy[0], pinsBy[0], pocketsBy[1], pinsBy[1],
			pocketsBy[2], pinsBy[2], pocketsBy[3], pinsBy[3], pocketsBy[4], pinsBy[4]));
		StringBuilder report = new StringBuilder(head);
		String[] titles = {"Strong leads", "Likely leads", "Weak leads", "A way in is mapped (requirements?)", "No lead"};
		for (int i = 0; i < titles.length; i++)
		{
			report.append("== ").append(titles[i]).append('\n');
			sections.get(i).forEach(l -> report.append(l).append('\n'));
			report.append('\n');
		}

		Path out = Paths.get("build/cache-passages");
		Files.createDirectories(out);
		Files.write(out.resolve("report.txt"), report.toString().getBytes(StandardCharsets.UTF_8));
		Files.write(out.resolve("candidates.tsv"), tsv.toString().getBytes(StandardCharsets.UTF_8));
		System.out.print("PROBE " + head.toString().replace("\n", "\nPROBE "));
		System.out.println("report: " + out.toAbsolutePath() + " (" + (System.currentTimeMillis() - started) / 1000 + " s)");
	}

	/**
	 * Every placed object within a tile of the given points, on its game floor, with its states' ops:
	 * {@code -Dgps.objectsNear="x y plane;x y plane" -Dgps.cacheDir=<cache>}. For writing a row's object column.
	 */
	@Test
	public void objectsNear() throws IOException
	{
		String spec = System.getProperty("gps.objectsNear");
		Assume.assumeTrue("Enable with -Dgps.objectsNear=\"x y plane;...\" -Dgps.cacheDir=<cache>", spec != null);
		List<int[]> points = new ArrayList<>();
		for (String p : spec.split(";"))
		{
			String[] c = p.trim().split(" ");
			points.add(new int[]{Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2])});
		}
		try (Store store = new Store(new File(System.getProperty("gps.cacheDir"))))
		{
			store.load();
			ObjectManager objects = new ObjectManager(store);
			objects.load();
			RegionLoader regions = new RegionLoader(store, new XteaKeyManager());
			regions.loadRegions();
			for (Region region : regions.getRegions())
			{
				for (Location loc : region.getLocations())
				{
					int x = loc.getPosition().getX();
					int y = loc.getPosition().getY();
					boolean bridge = (region.getTileSetting(1, x - region.getBaseX(), y - region.getBaseY()) & BRIDGE_FLAG) != 0;
					int plane = bridge && loc.getPosition().getZ() > 0 ? loc.getPosition().getZ() - 1 : loc.getPosition().getZ();
					for (int[] p : points)
					{
						if (Math.abs(x - p[0]) <= 1 && Math.abs(y - p[1]) <= 1 && plane == p[2])
						{
							ObjectDefinition def = objects.getObject(loc.getId());
							System.out.println("PROBE near " + p[0] + "," + p[1] + "," + p[2] + ": " + loc.getId() + " '"
								+ (def == null ? null : def.getName()) + "' at " + x + "," + y + "," + plane + " type=" + loc.getType()
								+ " o=" + loc.getOrientation() + " ops=" + allOps(objects, def));
						}
					}
				}
			}
		}
	}

	private static String allOps(ObjectManager objects, ObjectDefinition def)
	{
		if (def == null)
		{
			return "";
		}
		List<String> out = new ArrayList<>();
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
		for (ObjectDefinition s : states)
		{
			if (s.getOps() != null && s.getOps().ops != null)
			{
				for (EntityOpsDefinition.Op op : s.getOps().ops)
				{
					if (op != null && op.text != null)
					{
						out.add(s.getId() + ":" + s.getName() + ":" + op.text);
					}
				}
			}
		}
		return String.join(", ", out);
	}

	/** A pin's pocket: flooded until it runs out, grows past the limit, or reaches Lumbridge's ground. */
	private Pocket pocket(Collection<Integer> targets, Set<Integer> reachable)
	{
		ProbeReachability.Flood flood = world.flood(targets, POCKET_LIMIT, reachable, true);
		return new Pocket(flood.tiles, flood.stopped, flood.limited);
	}

	/** Passage objects whose footprint touches the pocket on the same floor. */
	private static List<Placement> edgeObjects(Pocket pocket, Map<Long, List<Placement>> byCell)
	{
		Set<Placement> found = new LinkedHashSet<>();
		Set<Long> cells = new HashSet<>();
		for (int tile : pocket.tiles)
		{
			int x = WorldPointUtil.unpackWorldX(tile);
			int y = WorldPointUtil.unpackWorldY(tile);
			for (int dx = -1; dx <= 1; dx++)
			{
				for (int dy = -1; dy <= 1; dy++)
				{
					cells.add(cell(x + dx * 8, y + dy * 8));
				}
			}
		}
		for (long c : cells)
		{
			for (Placement p : byCell.getOrDefault(c, List.of()))
			{
				if (!found.contains(p) && touches(p, pocket.tiles))
				{
					found.add(p);
				}
			}
		}
		return new ArrayList<>(found);
	}

	private static boolean touches(Placement p, Set<Integer> tiles)
	{
		for (int x = p.x - 1; x <= p.x + p.sizeX; x++)
		{
			for (int y = p.y - 1; y <= p.y + p.sizeY; y++)
			{
				if (tiles.contains(WorldPointUtil.packWorldPoint(x, y, p.plane)))
				{
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * The object's likely other ends, best first: a floor up or down close by (strong), or the
	 * dungeon copy y ± 6400 away, whose verbs must go the other way (an Exit below pairs with an
	 * Enter above); close object ids make that strong, otherwise likely, unclear verbs weak.
	 */
	private static List<Lead> partners(Placement a, Map<Long, List<Placement>> byCell)
	{
		List<Lead> out = new ArrayList<>();
		if (a.way != Way.OTHER)
		{
			for (Placement b : around(byCell, a.x, a.y, NEAR_RADIUS + Math.max(a.sizeX, a.sizeY)))
			{
				boolean up = b.plane == a.plane + 1 && (a.way == Way.UP || a.way == Way.BOTH);
				boolean down = b.plane == a.plane - 1 && (a.way == Way.DOWN || a.way == Way.BOTH);
				int d = a.distanceTo(b);
				if ((up || down) && d <= NEAR_RADIUS)
				{
					out.add(new Lead(b, true, 0, d));
				}
			}
		}
		boolean below = a.y >= DUNGEON_OFFSET;
		// A dungeon's way in starts on the ground floor above it.
		if (below || a.way != Way.UP && a.plane == 0)
		{
			int farY = below ? a.y - DUNGEON_OFFSET : a.y + DUNGEON_OFFSET;
			// The pocket's object leaves a dungeon or goes down into one; the other end does the opposite.
			Side mine = below ? Side.OUT : Side.IN;
			Side theirs = below ? Side.IN : Side.OUT;
			for (Placement b : around(byCell, a.x, farY, FAR_RADIUS))
			{
				int d = b.distanceTo(a.x, farY);
				if (d > FAR_RADIUS || a.side == theirs || b.side == mine || below && b.plane != 0)
				{
					continue;
				}
				boolean verbsAgree = a.side == mine && b.side == theirs;
				boolean idClose = Math.abs(a.id - b.id) <= ID_CLOSE;
				int confidence = verbsAgree ? (idClose ? 0 : 1) : 2;
				out.add(new Lead(b, false, confidence, (idClose ? 0 : 100) + d));
			}
		}
		out.sort(java.util.Comparator.comparingInt((Lead l) -> l.confidence).thenComparingInt(l -> l.rank));
		return out;
	}

	private static Side side(String ops)
	{
		boolean in = false;
		boolean out = false;
		for (String op : ops.toLowerCase(Locale.ROOT).split("/"))
		{
			in |= startsWithAny(op, IN_VERBS);
			out |= startsWithAny(op, OUT_VERBS);
		}
		return in == out ? Side.NONE : in ? Side.IN : Side.OUT;
	}

	private static List<Placement> around(Map<Long, List<Placement>> byCell, int x, int y, int radius)
	{
		List<Placement> out = new ArrayList<>();
		for (int cx = (x - radius) >> 3; cx <= (x + radius) >> 3; cx++)
		{
			for (int cy = (y - radius) >> 3; cy <= (y + radius) >> 3; cy++)
			{
				out.addAll(byCell.getOrDefault((long) cx << 20 | cy, List.of()));
			}
		}
		return out;
	}

	/** A walkable tile next to the footprint (rings 1 and 2) that the predicate accepts, nearest first. */
	private Integer ringTile(Placement p, int plane, java.util.function.IntPredicate accept)
	{
		for (int r = 1; r <= 2; r++)
		{
			for (int x = p.x - r; x <= p.x + p.sizeX - 1 + r; x++)
			{
				for (int y = p.y - r; y <= p.y + p.sizeY - 1 + r; y++)
				{
					if (p.distanceTo(x, y) != r || map.isBlocked(x, y, plane))
					{
						continue;
					}
					int tile = WorldPointUtil.packWorldPoint(x, y, plane);
					if (accept.test(tile))
					{
						return tile;
					}
				}
			}
		}
		return null;
	}

	/** Whether a transport row already goes from one object's place to the other's. */
	private static boolean mapped(List<int[]> rows, Placement from, Placement to)
	{
		for (int[] r : rows)
		{
			if (from.distanceTo(r[0], r[1]) <= ROW_RADIUS && to.distanceTo(r[2], r[3]) <= ROW_RADIUS + 2)
			{
				return true;
			}
		}
		return false;
	}

	/** Every passage-verb placement, on its game floor (a bridge-flagged tile's objects sit one level up in the cache). */
	private static List<Placement> loadPassages(File cacheDir) throws IOException
	{
		List<Placement> out = new ArrayList<>();
		try (Store store = new Store(cacheDir))
		{
			store.load();
			ObjectManager objects = new ObjectManager(store);
			objects.load();
			RegionLoader regions = new RegionLoader(store, new XteaKeyManager());
			regions.loadRegions();
			Map<Integer, String[]> opsById = new HashMap<>();
			for (Region region : regions.getRegions())
			{
				for (Location loc : region.getLocations())
				{
					int x = loc.getPosition().getX();
					int y = loc.getPosition().getY();
					if (y >= INSTANCE_MIN_Y && y <= INSTANCE_MAX_Y)
					{
						continue;
					}
					String[] nameOps = opsById.computeIfAbsent(loc.getId(), id -> nameAndOps(objects, id));
					if (nameOps == null)
					{
						continue;
					}
					boolean bridge = (region.getTileSetting(1, x - region.getBaseX(), y - region.getBaseY()) & BRIDGE_FLAG) != 0;
					int level = loc.getPosition().getZ();
					if (bridge && level == 0)
					{
						continue;
					}
					int plane = bridge ? level - 1 : level;
					ObjectDefinition def = objects.getObject(loc.getId());
					boolean turned = loc.getOrientation() == 1 || loc.getOrientation() == 3;
					int sizeX = turned ? def.getSizeY() : def.getSizeX();
					int sizeY = turned ? def.getSizeX() : def.getSizeY();
					out.add(new Placement(loc.getId(), nameOps[0], nameOps[1], way(nameOps[1]), x, y, plane, sizeX, sizeY));
				}
			}
		}
		return out;
	}

	/** Name and passage ops of an object, its varbit states' included (a quest's ladder is often one); null when none. */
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
			for (int state : def.getConfigChangeDest())
			{
				ObjectDefinition s = state < 0 ? null : objects.getObject(state);
				if (s != null)
				{
					states.add(s);
				}
			}
		}
		String name = null;
		Set<String> ops = new LinkedHashSet<>();
		for (ObjectDefinition s : states)
		{
			if (name == null && s.getName() != null && !"null".equals(s.getName()))
			{
				name = s.getName();
			}
			EntityOpsDefinition entityOps = s.getOps();
			if (entityOps == null || entityOps.ops == null)
			{
				continue;
			}
			for (EntityOpsDefinition.Op op : entityOps.ops)
			{
				String lower = op == null || op.text == null ? "" : op.text.toLowerCase(Locale.ROOT);
				if (startsWithAny(lower, PASSAGE_VERBS) && !startsWithAny(lower, SAME_FLOOR_VERBS))
				{
					ops.add(op.text);
				}
			}
		}
		return name == null || ops.isEmpty() ? null : new String[]{name, String.join("/", ops)};
	}

	private static Way way(String ops)
	{
		boolean up = false;
		boolean down = false;
		boolean bareClimb = false;
		for (String op : ops.toLowerCase(Locale.ROOT).split("/"))
		{
			up |= startsWithAny(op, UP_VERBS);
			down |= startsWithAny(op, DOWN_VERBS);
			// A middle floor's ladder asks which way with a bare "Climb".
			bareClimb |= op.equals("climb");
		}
		return up && down || bareClimb ? Way.BOTH : up ? Way.UP : down ? Way.DOWN : Way.OTHER;
	}

	private static boolean startsWithAny(String text, String[] prefixes)
	{
		for (String prefix : prefixes)
		{
			if (text.startsWith(prefix))
			{
				return true;
			}
		}
		return false;
	}

	/** Every transport TSV row with both ends: {origin x, y, destination x, y}. */
	private static List<int[]> transportRows() throws IOException
	{
		List<int[]> rows = new ArrayList<>();
		try (DirectoryStream<Path> files = Files.newDirectoryStream(Paths.get("src/main/resources/transports"), "*.tsv"))
		{
			for (Path file : files)
			{
				for (String line : Files.readAllLines(file, StandardCharsets.UTF_8))
				{
					String[] cols = line.split("\t");
					if (line.startsWith("#") || cols.length < 2)
					{
						continue;
					}
					String[] o = cols[0].trim().split(" ");
					String[] d = cols[1].trim().split(" ");
					if (o.length >= 2 && d.length >= 2 && o[0].matches("\\d+") && o[1].matches("\\d+")
						&& d[0].matches("\\d+") && d[1].matches("\\d+"))
					{
						rows.add(new int[]{Integer.parseInt(o[0]), Integer.parseInt(o[1]), Integer.parseInt(d[0]), Integer.parseInt(d[1])});
					}
				}
			}
		}
		return rows;
	}

	private static long cell(int x, int y)
	{
		return (long) (x >> 3) << 20 | (y >> 3);
	}

	private static String point(int packed)
	{
		return WorldPointUtil.unpackWorldX(packed) + "," + WorldPointUtil.unpackWorldY(packed) + "," + WorldPointUtil.unpackWorldPlane(packed);
	}
}
