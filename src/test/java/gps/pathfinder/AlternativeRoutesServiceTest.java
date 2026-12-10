package gps.pathfinder;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Skill;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.callback.ClientThread;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.Mock;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import org.mockito.junit.MockitoJUnitRunner;
import gps.AlternativeRoutesMode;
import gps.AlternativeRoutesService;
import gps.MethodAvailability;
import gps.RouteOption;
import gps.ShortestPathConfig;
import gps.TeleportMethod;
import gps.TeleportationItem;
import gps.WorldPointUtil;
import gps.TypeOverrides;
import gps.transport.TransportType;

/**
 * Covers the alternative-routes generator: the walk cheapest case now stops at the pure-walk option
 * (nothing costlier shown after it), teleport weights are charged into route cost, and user exclusions
 * keep a method out of the results.
 */
@RunWith(MockitoJUnitRunner.class)
public class AlternativeRoutesServiceTest
{
	// Two tiles west of Varrock centre: walking (cost 2) beats every teleport, so walking is the whole
	// route list.
	private static final int START = WorldPointUtil.packWorldPoint(3215, 3424, 0);
	private static final int TARGET = WorldPointUtil.packWorldPoint(3213, 3424, 0);
	// Lumbridge, far south: here the Varrock Teleport lands on TARGET (Varrock centre) and beats the long
	// walk, so a teleport route is the cheapest and does show up — used to test weights and exclusions.
	private static final int FAR_START = WorldPointUtil.packWorldPoint(3222, 3218, 0);

	@Mock
	Client client;
	@Mock
	ClientThread clientThread;
	@Mock
	ItemContainer inventory;
	@Mock
	ItemContainer bank;
	@Mock
	ShortestPathConfig config;

	@After
	public void clearTypeOverrides()
	{
		TypeOverrides.clear();
	}

	@Before
	public void before()
	{
		when(config.calculationCutoff()).thenReturn(30);
		TypeOverrides.only(TransportType.TELEPORTATION_SPELL);
		when(config.currencyThreshold()).thenReturn(10000000);
		when(config.useTeleportationItems()).thenReturn(TeleportationItem.NONE);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenAnswer(invocation -> Thread.currentThread());
		when(client.getBoostedSkillLevel(any(Skill.class))).thenReturn(99);
		// Runes for Varrock Teleport in the inventory.
		doReturn(new Item[]{
			new Item(ItemID.LAWRUNE, 10),
			new Item(ItemID.AIRRUNE, 30),
			new Item(ItemID.FIRERUNE, 10),
		}).when(inventory).getItems();
		when(client.getItemContainer(InventoryID.INV)).thenReturn(inventory);
		// The service bounces refreshes onto the client thread; run them inline.
		doAnswer(invocation ->
		{
			((Runnable) invocation.getArgument(0)).run();
			return null;
		}).when(clientThread).invokeLater(any(Runnable.class));
	}

	@Test
	public void walkBestRouteStopsAtWalk() throws Exception
	{
		// Walking the 2 tiles beats every teleport, so we stop at the pure-walk option: the result is
		// just the walk route, with no costlier teleport routes tacked on after it.
		PathfinderConfig planning = new TestPathfinderConfig(client, config).copyForPlanning();
		planning.setPlanningMode(false);
		planning.setConsiderBank(false);
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);

		CountDownLatch done = new CountDownLatch(1);
		AtomicReference<List<RouteOption>> finalRoutes = new AtomicReference<>(List.of());
		service.generate(START, Set.of(TARGET), Set.of(), AlternativeRoutesMode.OWNED_INVENTORY, 10,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					finalRoutes.set(routes);
					done.countDown();
				}
			});
		assertTrue("Generation should complete", done.await(120, TimeUnit.SECONDS));
		service.shutdown();

		List<RouteOption> routes = finalRoutes.get();
		assertTrue("Expected the walking route", !routes.isEmpty());
		assertTrue("The last route must be the pure-walk option (nothing shown after it)",
			routes.get(routes.size() - 1).isWalkOnly());
		assertTrue("No teleport route should be shown once walking is the cheapest option",
			routes.stream().noneMatch(r -> r.getMethods().stream().anyMatch(
				m -> m.getType() == TransportType.TELEPORTATION_SPELL)));
		assertTrue("Every route should reach the target",
			routes.stream().allMatch(RouteOption::isReached));
	}

	/**
	 * Regression for a user capture (gps-capture-20260709-175143): with the best route a 9-cost
	 * direct teleport, the cost band (best x 3 = 27) truncated the 28-cost quetzal-whistle route a
	 * few tiles short of the target, and the truncated path was accepted through the unreachable-
	 * target closeness tolerance — showing a phantom "unreachable" route for a perfectly reachable
	 * target. Now: when the best route reached the target, unreached (cap-truncated) results are
	 * never accepted as routes, and the band's floor keeps short teleport+walk combos visible.
	 */
	@Test
	public void cappedSearchesProduceNoPhantomUnreachableRoutes() throws Exception
	{
		PathfinderConfig planning = new TestPathfinderConfig(client, config).copyForPlanning();
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);

		// The capture's query: east of Fenkenstrain's castle to the Hunter Guild entrance tiles.
		int start = WorldPointUtil.packWorldPoint(3601, 3528, 0);
		Set<Integer> targets = Set.of(
			WorldPointUtil.packWorldPoint(1558, 3047, 0),
			WorldPointUtil.packWorldPoint(1559, 3047, 0),
			WorldPointUtil.packWorldPoint(1558, 3048, 0),
			WorldPointUtil.packWorldPoint(1557, 3047, 0));

		CountDownLatch done = new CountDownLatch(1);
		AtomicReference<List<RouteOption>> finalRoutes = new AtomicReference<>(List.of());
		service.generate(start, targets, Set.of(), AlternativeRoutesMode.ALL_EVERYTHING, 10,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					finalRoutes.set(routes);
					done.countDown();
				}
			});
		assertTrue("Generation should complete", done.await(120, TimeUnit.SECONDS));
		service.shutdown();

		List<RouteOption> routes = finalRoutes.get();
		assertTrue("Expected several routes, got " + routes.size(), routes.size() >= 4);
		assertTrue("The target is walkable, so every listed route must actually reach it "
				+ "(a cap-truncated search must not become a phantom unreachable route)",
			routes.stream().allMatch(RouteOption::isReached));
	}

	@Test
	public void teleportWeightIsChargedIntoRouteCost() throws Exception
	{
		// Far from Varrock the teleport (landing on the target) beats the long walk, so it shows up.
		// With a 100-step weight on teleport spells, that route's cost must carry the surcharge.
		when(config.costTeleportationSpells()).thenReturn(100);
		PathfinderConfig planning = new TestPathfinderConfig(client, config).copyForPlanning();
		planning.setPlanningMode(false);
		planning.setConsiderBank(false);
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);

		CountDownLatch done = new CountDownLatch(1);
		AtomicReference<List<RouteOption>> finalRoutes = new AtomicReference<>(List.of());
		service.generate(FAR_START, Set.of(TARGET), Set.of(), AlternativeRoutesMode.OWNED_INVENTORY, 10,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					finalRoutes.set(routes);
					done.countDown();
				}
			});
		assertTrue("Generation should complete", done.await(120, TimeUnit.SECONDS));
		service.shutdown();

		RouteOption spellRoute = finalRoutes.get().stream()
			.filter(r -> r.getMethods().stream().anyMatch(m -> m.getType() == TransportType.TELEPORTATION_SPELL))
			.findFirst().orElse(null);
		assertTrue("A Varrock Teleport route should be the cheapest way there", spellRoute != null);
		assertTrue("The teleport route must carry the 100-step weight, got " + spellRoute.getTotalCost(),
			spellRoute.getTotalCost() >= 100);
	}

	@Test
	public void bankModeRouteShowsWalkToBankBeforeTeleport() throws Exception
	{
		// Cowbell amulet only in the bank (Varrock centre -> cowbell destination). The route must
		// contain the walked leg to a bank BEFORE the teleport jump — not teleport from the start tile.
		int varrockCentre = WorldPointUtil.packWorldPoint(3213, 3424, 0);
		int cowbellDestination = WorldPointUtil.packWorldPoint(3259, 3277, 0);
		doReturn(new Item[]{new Item(33104, 1)}).when(bank).getItems();
		PathfinderConfig base = new TestPathfinderConfig(client, config);
		base.bank = bank; // what ShortestPathPlugin.onItemContainerChanged does while the bank is open

		PathfinderConfig planning = base.copyForPlanning();
		planning.setPlanningMode(false);
		planning.setConsiderBank(true);
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);

		CountDownLatch done = new CountDownLatch(1);
		AtomicReference<List<RouteOption>> finalRoutes = new AtomicReference<>(List.of());
		service.generate(varrockCentre, Set.of(cowbellDestination), Set.of(), AlternativeRoutesMode.OWNED_WITH_BANK, 10,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					finalRoutes.set(routes);
					done.countDown();
				}
			});
		assertTrue("Generation should complete", done.await(120, TimeUnit.SECONDS));
		service.shutdown();

		RouteOption bankedRoute = finalRoutes.get().stream()
			.filter(r -> r.getMethods().stream().anyMatch(m -> m.getType() == TransportType.TELEPORTATION_ITEM))
			.findFirst().orElse(null);
		assertTrue("A route using the banked teleport item should exist", bankedRoute != null);

		List<PathStep> path = bankedRoute.getPath();
		int firstBankVisited = -1;
		for (int i = 0; i < path.size(); i++)
		{
			if (path.get(i).isBankVisited())
			{
				firstBankVisited = i;
				break;
			}
		}
		assertTrue("Route must pass through a bank (bankVisited must flip)", firstBankVisited >= 0);
		assertTrue("Route must include the walked leg to the bank before the teleport, but bankVisited "
				+ "flipped at step " + firstBankVisited + " of " + path.size(),
			firstBankVisited > 5);
		assertTrue("Route must be flagged as going via the bank (panel indicator)", bankedRoute.isViaBank());
		// The detour must be attributed to the right method: the banked teleport item, and only it —
		// so the panel can say which method the bank walk is for (user report: an equipped Ardougne
		// cloak looked like the reason for a bank trip that was actually for a banked item).
		assertTrue("The bank detour must be attributed to the teleport-item method",
			bankedRoute.getBankMethods().stream().anyMatch(m -> m.getType() == TransportType.TELEPORTATION_ITEM));
		assertTrue("Only bank-gated methods may be attributed to the bank detour",
			bankedRoute.getMethods().containsAll(bankedRoute.getBankMethods()));
	}

	@Test
	public void userExcludedTeleportIsNotSeeded() throws Exception
	{
		PathfinderConfig planning = new TestPathfinderConfig(client, config).copyForPlanning();
		planning.setPlanningMode(false);
		planning.setConsiderBank(false);
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);

		// Far from Varrock the Varrock Teleport (landing on the target) is the cheapest route, so it
		// surfaces. Capture its method identity from a first, unexcluded run.
		CountDownLatch firstDone = new CountDownLatch(1);
		AtomicReference<List<RouteOption>> firstRoutes = new AtomicReference<>(List.of());
		service.generate(FAR_START, Set.of(TARGET), Set.of(), AlternativeRoutesMode.OWNED_INVENTORY, 10,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					firstRoutes.set(routes);
					firstDone.countDown();
				}
			});
		assertTrue(firstDone.await(120, TimeUnit.SECONDS));
		Set<TeleportMethod> spellMethods = new java.util.HashSet<>();
		for (RouteOption route : firstRoutes.get())
		{
			for (TeleportMethod method : route.getMethods())
			{
				if (method.getType() == TransportType.TELEPORTATION_SPELL)
				{
					spellMethods.add(method);
				}
			}
		}
		assertTrue("Precondition: a spell route was found", !spellMethods.isEmpty());

		// Re-run with those methods excluded: no spell route may appear.
		CountDownLatch secondDone = new CountDownLatch(1);
		AtomicReference<List<RouteOption>> secondRoutes = new AtomicReference<>(List.of());
		service.generate(FAR_START, Set.of(TARGET), spellMethods, AlternativeRoutesMode.OWNED_INVENTORY, 10,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					secondRoutes.set(routes);
					secondDone.countDown();
				}
			});
		assertTrue(secondDone.await(120, TimeUnit.SECONDS));
		service.shutdown();

		assertTrue("Excluded spell must not be seeded back in",
			secondRoutes.get().stream().noneMatch(r -> r.getMethods().stream().anyMatch(spellMethods::contains)));
	}

	@Test
	public void inBankMethodFlaggedInBankRegardlessOfMode() throws Exception
	{
		// Cowbell amulet only in the bank: the availability map records IN_BANK as the reason in
		// EVERY mode (it's mode-independent — the panel decides usability, and the "Item in the bank"
		// filter needs to see it in bank mode too). The catalog contains the method either way.
		int cowbellDestination = WorldPointUtil.packWorldPoint(3259, 3277, 0);
		PathfinderConfig base = new TestPathfinderConfig(client, config);
		base.setBankSnapshot(new Item[]{new Item(33104, 1)});
		PathfinderConfig planning = base.copyForPlanning();
		planning.setPlanningMode(false);
		planning.setConsiderBank(false);
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);

		Map<TeleportMethod, MethodAvailability> inventoryUnavailable =
			finalUnavailable(service, AlternativeRoutesMode.OWNED_INVENTORY);
		Map<TeleportMethod, MethodAvailability> bankUnavailable =
			finalUnavailable(service, AlternativeRoutesMode.OWNED_WITH_BANK);
		service.shutdown();

		TeleportMethod cowbell = planning.getMethodCatalog().stream()
			.filter(m -> m.getType() == TransportType.TELEPORTATION_ITEM && m.getDestination() == cowbellDestination)
			.findFirst()
			.orElseThrow(() -> new AssertionError("Cowbell amulet method missing from the catalog"));
		assertTrue("Inventory mode must flag the banked item as IN_BANK",
			inventoryUnavailable.get(cowbell) == MethodAvailability.IN_BANK);
		assertTrue("Inv+bank mode must also record it as IN_BANK (usability is decided by the panel)",
			bankUnavailable.get(cowbell) == MethodAvailability.IN_BANK);
	}

	/**
	 * Runs one generation in the given mode and returns the final update's unavailable map.
	 */
	private Map<TeleportMethod, MethodAvailability> finalUnavailable(
		AlternativeRoutesService service, AlternativeRoutesMode mode) throws Exception
	{
		CountDownLatch done = new CountDownLatch(1);
		AtomicReference<Map<TeleportMethod, MethodAvailability>> result = new AtomicReference<>(Map.of());
		service.generate(START, Set.of(TARGET), Set.of(), mode, 10,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					result.set(unavailable);
					done.countDown();
				}
			});
		assertTrue("Generation should complete", done.await(120, TimeUnit.SECONDS));
		return result.get();
	}

	@Test
	public void bankPickupWeightChargedExactlyOnceIntoBankedRouteCost() throws Exception
	{
		// Run the same bank-pickup scenario twice: first with no bank-pickup weight, then with a
		// 60-step weight (small enough that banking still beats the ~147-tile walk, so the route isn't
		// dropped by the stop-at-walk rule). The banked route's cost must rise by exactly the weight —
		// charged once on entering the banked state, not per edge. The zero run is clamped to the
		// one-tick floor (MIN_BANK_PICKUP_COST), so the rise is the weight less that floor.
		when(config.costBankPickup()).thenReturn(0, 60);
		int varrockCentre = WorldPointUtil.packWorldPoint(3213, 3424, 0);
		int cowbellDestination = WorldPointUtil.packWorldPoint(3259, 3277, 0);
		doReturn(new Item[]{new Item(33104, 1)}).when(bank).getItems();
		PathfinderConfig base = new TestPathfinderConfig(client, config);
		base.bank = bank;
		PathfinderConfig planning = base.copyForPlanning();
		planning.setPlanningMode(false);
		planning.setConsiderBank(true);
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);

		int baseline = bankedRouteCost(service, varrockCentre, cowbellDestination);
		int weighted = bankedRouteCost(service, varrockCentre, cowbellDestination);
		service.shutdown();

		assertTrue("Baseline banked route should cost something, got " + baseline, baseline > 0);
		assertTrue("Banked route must carry the 60-step bank-pickup weight exactly once ("
				+ baseline + " -> " + weighted + ")",
			weighted == baseline + 60 - PathfinderConfig.MIN_BANK_PICKUP_COST);
	}

	/**
	 * Runs one Owned/Inv+bank generation and returns the via-bank route's total cost.
	 */
	private int bankedRouteCost(AlternativeRoutesService service, int start, int target) throws Exception
	{
		CountDownLatch done = new CountDownLatch(1);
		AtomicReference<List<RouteOption>> finalRoutes = new AtomicReference<>(List.of());
		service.generate(start, Set.of(target), Set.of(), AlternativeRoutesMode.OWNED_WITH_BANK, 10,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					finalRoutes.set(routes);
					done.countDown();
				}
			});
		assertTrue("Generation should complete", done.await(120, TimeUnit.SECONDS));
		RouteOption bankedRoute = finalRoutes.get().stream()
			.filter(RouteOption::isViaBank)
			.findFirst().orElse(null);
		assertTrue("A route via the bank should exist", bankedRoute != null);
		return bankedRoute.getTotalCost();
	}

	@Test
	public void routesAreOrderedByEtaWhenUnweighted() throws Exception
	{
		// With no configured weights (the mock returns 0 for every cost item), the blended cost must
		// equal the raw time-normalized cost, so the list order IS the ETA order — the bug this
		// guards against was ticks and tiles blending 1:1, letting a slower route sort first. Each
		// route's raw cost must also decompose exactly into its walked units plus its transport
		// travel times at 2 units per tick.
		PathfinderConfig planning = new TestPathfinderConfig(client, config).copyForPlanning();
		planning.setPlanningMode(false);
		planning.setConsiderBank(false);
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);

		CountDownLatch done = new CountDownLatch(1);
		AtomicReference<List<RouteOption>> finalRoutes = new AtomicReference<>(List.of());
		service.generate(FAR_START, Set.of(TARGET), Set.of(), AlternativeRoutesMode.OWNED_INVENTORY, 10,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					finalRoutes.set(routes);
					done.countDown();
				}
			});
		assertTrue("Generation should complete", done.await(120, TimeUnit.SECONDS));
		service.shutdown();

		List<RouteOption> routes = finalRoutes.get();
		assertTrue("Expected at least a teleport route and the walk option", routes.size() >= 2);
		int previousRaw = Integer.MIN_VALUE;
		for (RouteOption route : routes)
		{
			assertTrue("Unweighted: blended cost must equal the raw (ETA) cost, got "
					+ route.getTotalCost() + " vs " + route.getRawCost(),
				route.getTotalCost() == route.getRawCost());
			assertTrue("Routes must be ordered by ETA (raw cost), got " + route.getRawCost()
					+ " after " + previousRaw,
				route.getRawCost() >= previousRaw);
			previousRaw = route.getRawCost();

			int tiles = 0, elapsed = 0;
			var path = route.getPath();
			for (int i = 1; i < path.size(); i++)
			{
				PathStep arrival = path.get(i);
				if (arrival.isWalking()) tiles += WorldPointUtil.distanceBetween(path.get(i - 1).getPackedPosition(), arrival.getPackedPosition());
				elapsed += arrival.getElapsedUnits();
			}
			assertEquals("Physical half-ticks include every door and transport", elapsed, route.getRawCost());
			assertEquals("Walk labels count tiles only", tiles,
				route.getTrailingWalkSteps() + route.getWalkBeforeSteps().stream().mapToInt(Integer::intValue).sum());
		}
	}

	@Test
	public void roundTripRoutesGoOutAndComeBack() throws Exception
	{
		// "Bank (and back)": every produced route must end where it started, be flagged as a round
		// trip, and the list must be ranked by the combined out-and-back cost.
		int varrockCentre = WorldPointUtil.packWorldPoint(3213, 3424, 0);
		Set<Integer> bankTiles = gps.Destinations.tilesForCategory("bank_round_trip", null);
		assertTrue("Round-trip category must resolve to the bank tiles",
			bankTiles.equals(gps.Destinations.tilesForCategory("bank", null)) && !bankTiles.isEmpty());

		PathfinderConfig planning = new TestPathfinderConfig(client, config).copyForPlanning();
		planning.setPlanningMode(false);
		planning.setConsiderBank(false);
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);

		CountDownLatch done = new CountDownLatch(1);
		AtomicReference<List<RouteOption>> finalRoutes = new AtomicReference<>(List.of());
		service.generate(varrockCentre, bankTiles, Set.of(), AlternativeRoutesMode.OWNED_INVENTORY, 5, 0, true,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					finalRoutes.set(routes);
					done.countDown();
				}
			});
		assertTrue("Generation should complete", done.await(120, TimeUnit.SECONDS));
		service.shutdown();

		List<RouteOption> routes = finalRoutes.get();
		assertTrue("Round-trip routes should be found", !routes.isEmpty());
		int previousCost = -1;
		for (RouteOption route : routes)
		{
			assertTrue("Every route must be flagged as a round trip", route.isRoundTrip());
			assertTrue("Every route must reach", route.isReached());
			int first = route.getPath().get(0).getPackedPosition();
			int last = route.getPath().get(route.getPath().size() - 1).getPackedPosition();
			assertTrue("The route must start at the player", first == varrockCentre);
			assertTrue("The route must END back at the player (round trip), ended "
					+ WorldPointUtil.distanceBetween(last, varrockCentre) + " tiles away",
				last == varrockCentre);
			// The turnaround (where the outbound leg ends — the bank) must be a real interior
			// index away from the start: progress/arrival gate the return leg behind it.
			int turnaround = route.getTurnaroundIndex();
			assertTrue("Turnaround must be an interior path index, got " + turnaround,
				turnaround > 0 && turnaround < route.getPath().size() - 1);
			assertTrue("The turnaround tile must not be the start tile",
				route.getPath().get(turnaround).getPackedPosition() != varrockCentre);
			assertTrue("Routes must be ranked by combined cost", route.getTotalCost() >= previousCost);
			previousCost = route.getTotalCost();
		}
	}

	@Test
	public void everythingModeSurfacesTeleportsWithoutOwnedItems() throws Exception
	{
		// No inventory at all: the Owned modes could only walk, but "Everything" bypasses possession,
		// so teleport routes must still be offered.
		when(client.getItemContainer(InventoryID.INV)).thenReturn(null);
		PathfinderConfig planning = new TestPathfinderConfig(client, config).copyForPlanning();
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);

		CountDownLatch done = new CountDownLatch(1);
		AtomicReference<List<RouteOption>> finalRoutes = new AtomicReference<>(List.of());
		service.generate(FAR_START, Set.of(TARGET), Set.of(), AlternativeRoutesMode.ALL_EVERYTHING, 10,
			(routes, catalog, unavailable, isDone) ->
			{
				if (isDone)
				{
					finalRoutes.set(routes);
					done.countDown();
				}
			});
		assertTrue("Generation should complete", done.await(120, TimeUnit.SECONDS));
		service.shutdown();

		assertTrue("Everything mode must offer teleport routes despite owning no items",
			finalRoutes.get().stream().anyMatch(r -> !r.getMethods().isEmpty()));
	}
}
