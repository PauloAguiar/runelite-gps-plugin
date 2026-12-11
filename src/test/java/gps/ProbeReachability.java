package gps;

import gps.pathfinder.CollisionMap;
import gps.pathfinder.PathfinderConfig;
import gps.pathfinder.TestPathfinderConfig;
import gps.transport.Transport;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.GameState;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The world as {@link DestinationsReachableTest} floods it, for the data probes: every transport
 * with a universal bank and sailing on, walked from Lumbridge plus every landing of a teleport
 * usable anywhere. {@link #flood} also floods from other starts with the same steps.
 */
final class ProbeReachability
{
	static final int LUMBRIDGE = WorldPointUtil.packWorldPoint(3222, 3218, 0);

	final CollisionMap map;
	final PrimitiveIntHashMap<Transport[]> transports;
	final Set<Integer> reachable;

	/** {@code client} and {@code config} are the caller's mocks; they are stubbed here. */
	ProbeReachability(Client client, ShortestPathConfig config)
	{
		when(config.calculationCutoff()).thenReturn(120);
		when(config.useTeleportationItems()).thenReturn(TeleportationItem.ALL);
		when(config.useSailing()).thenReturn(true);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenReturn(Thread.currentThread());
		TestPathfinderConfig testConfig = new TestPathfinderConfig(client, config);
		net.runelite.api.ItemContainer universalBank = mock(net.runelite.api.ItemContainer.class);
		net.runelite.api.Item[] everyItem = new net.runelite.api.Item[40000];
		for (int i = 0; i < everyItem.length; i++)
		{
			everyItem[i] = new net.runelite.api.Item(i, 1000);
		}
		when(universalBank.getItems()).thenReturn(everyItem);
		testConfig.bank = universalBank;
		PathfinderConfig planning = testConfig.copyForPlanning();
		planning.refresh();
		map = planning.getMap();
		transports = planning.getTransportsPacked(true);

		List<Integer> starts = new ArrayList<>();
		starts.add(LUMBRIDGE);
		Transport[] anywhere = transports.get(Transport.UNDEFINED_ORIGIN);
		if (anywhere != null)
		{
			for (Transport transport : anywhere)
			{
				if (transport.getDestination() != WorldPointUtil.UNDEFINED)
				{
					starts.add(transport.getDestination());
				}
			}
		}
		reachable = flood(starts, Integer.MAX_VALUE, null, true).tiles;
	}

	static final class Flood
	{
		final Set<Integer> tiles;
		/** Reached a tile of the stop set. */
		final boolean stopped;
		/** Grew past the limit. */
		final boolean limited;

		Flood(Set<Integer> tiles, boolean stopped, boolean limited)
		{
			this.tiles = tiles;
			this.stopped = stopped;
			this.limited = limited;
		}
	}

	/**
	 * Floods from the starts with the reachability test's steps (walking, onto and off transport
	 * tiles, and the transports themselves when {@code transportsToo}), until it runs out, grows
	 * past {@code limit} tiles, or reaches a tile of {@code stopAt}.
	 */
	Flood flood(Collection<Integer> starts, int limit, Set<Integer> stopAt, boolean transportsToo)
	{
		Set<Integer> seen = new HashSet<>(starts);
		ArrayDeque<Integer> queue = new ArrayDeque<>(starts);
		while (!queue.isEmpty())
		{
			if (seen.size() > limit)
			{
				return new Flood(seen, false, true);
			}
			int at = queue.poll();
			if (stopAt != null && stopAt.contains(at))
			{
				return new Flood(seen, true, false);
			}
			int x = WorldPointUtil.unpackWorldX(at);
			int y = WorldPointUtil.unpackWorldY(at);
			int plane = WorldPointUtil.unpackWorldPlane(at);
			for (int dx = -1; dx <= 1; dx++)
			{
				for (int dy = -1; dy <= 1; dy++)
				{
					if (dx == 0 && dy == 0)
					{
						continue;
					}
					int next = WorldPointUtil.packWorldPoint(x + dx, y + dy, plane);
					if (!seen.contains(next)
						&& (map.canStep(at, next) || transportsToo && transports.get(next) != null
							|| (transportsToo && transports.get(at) != null && !map.isBlocked(x + dx, y + dy, plane))))
					{
						seen.add(next);
						queue.add(next);
					}
				}
			}
			Transport[] fromHere = transportsToo ? transports.get(at) : null;
			if (fromHere != null)
			{
				for (Transport transport : fromHere)
				{
					int destination = transport.getDestination();
					if (destination != WorldPointUtil.UNDEFINED && seen.add(destination))
					{
						queue.add(destination);
					}
				}
			}
		}
		return new Flood(seen, false, false);
	}

	/** Walking steps from one tile to another (GPS's collision only), or -1 past {@code maxSteps}. */
	int walkSteps(int from, int to, int maxSteps)
	{
		if (from == to)
		{
			return 0;
		}
		Set<Integer> seen = new HashSet<>();
		seen.add(from);
		List<Integer> frontier = new ArrayList<>();
		frontier.add(from);
		for (int step = 1; step <= maxSteps && !frontier.isEmpty(); step++)
		{
			List<Integer> next = new ArrayList<>();
			for (int at : frontier)
			{
				int x = WorldPointUtil.unpackWorldX(at);
				int y = WorldPointUtil.unpackWorldY(at);
				int plane = WorldPointUtil.unpackWorldPlane(at);
				for (int dx = -1; dx <= 1; dx++)
				{
					for (int dy = -1; dy <= 1; dy++)
					{
						int n = WorldPointUtil.packWorldPoint(x + dx, y + dy, plane);
						if ((dx != 0 || dy != 0) && !seen.contains(n) && map.canStep(at, n))
						{
							if (n == to)
							{
								return step;
							}
							seen.add(n);
							next.add(n);
						}
					}
				}
			}
			frontier = next;
		}
		return -1;
	}

	/** The tile, or the nearest walkable one within {@code radius}; the tile itself when none. */
	int snap(int packed, int radius)
	{
		int x = WorldPointUtil.unpackWorldX(packed);
		int y = WorldPointUtil.unpackWorldY(packed);
		int plane = WorldPointUtil.unpackWorldPlane(packed);
		if (!map.isBlocked(x, y, plane))
		{
			return packed;
		}
		for (int r = 1; r <= radius; r++)
		{
			for (int dx = -r; dx <= r; dx++)
			{
				for (int dy = -r; dy <= r; dy++)
				{
					if (Math.max(Math.abs(dx), Math.abs(dy)) == r && !map.isBlocked(x + dx, y + dy, plane))
					{
						return WorldPointUtil.packWorldPoint(x + dx, y + dy, plane);
					}
				}
			}
		}
		return packed;
	}
}
