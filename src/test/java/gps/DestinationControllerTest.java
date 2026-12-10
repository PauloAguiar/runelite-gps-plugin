package gps;

import com.google.gson.Gson;
import gps.pathfinder.PathfinderConfig;
import java.util.Set;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plan step L36: the destination, out of the plugin class. A pin records where the player
 * stands, the target, its source and a fresh one-way budget, arms the journey and resets the
 * off-route tracker; a clear forgets everything and keeps the catalog streaming; without a
 * player position nothing changes; a round-trip category keeps its flag past the target setter
 * and recomputes at once, and the next ordinary pin drops it; find-closest appends the category's
 * sites to the current targets; a recalculation moves the start, drops the pick and regenerates.
 */
@RunWith(MockitoJUnitRunner.class)
public class DestinationControllerTest
{
	private static final int HERE = WorldPointUtil.packWorldPoint(3200, 3200, 0);
	private static final int THERE = WorldPointUtil.packWorldPoint(3210, 3205, 0);
	private static final int BANK = WorldPointUtil.packWorldPoint(3185, 3436, 0);

	@Mock
	ShortestPathPlugin plugin;
	@Mock
	ClientThread clientThread;
	@Mock
	ShortestPathConfig config;
	@Mock
	ConfigManager configManager;
	@Mock
	AlternativeRoutesService service;
	@Mock
	PathfinderConfig pathfinderConfig;
	@Mock
	WorldMapPointManager mapPoints;
	@Mock
	Client client;

	private RouteSession session;
	private WorldMapMarker marker;
	private OffRouteTracker offRoute;
	private JourneyTracker journey;
	private DestinationController destination;

	@Before
	public void setUp()
	{
		lenient().doAnswer(i ->
		{
			((Runnable) i.getArgument(0)).run();
			return null;
		}).when(clientThread).invoke(any(Runnable.class));
		lenient().doAnswer(i ->
		{
			((Runnable) i.getArgument(0)).run();
			return null;
		}).when(clientThread).invokeLater(any(Runnable.class));
		when(plugin.getClientThread()).thenReturn(clientThread);
		when(plugin.getGpsConfig()).thenReturn(config);
		when(config.defaultRouteCount()).thenReturn(10);
		lenient().when(plugin.getPathfinderConfig()).thenReturn(pathfinderConfig);
		lenient().when(plugin.getPlayerLocation()).thenReturn(HERE);
		// The route controller reads the destination through the plugin's delegates.
		lenient().when(plugin.getPathTargets()).thenAnswer(i -> destination.targets());
		lenient().when(plugin.isRoundTripWanted()).thenAnswer(i -> destination.isRoundTrip());
		lenient().when(plugin.altStart()).thenReturn(HERE);

		ChoiceStore choices = new ChoiceStore(() -> configManager, Gson::new, "gps");
		session = new RouteSession();
		RouteController routes = new RouteController(plugin, session, new MethodExclusions(choices, DestinationControllerTest::noop), choices,
			new PluginMessageBridge(plugin, () -> null));
		routes.start(service);
		marker = new WorldMapMarker(() -> mapPoints);
		offRoute = new OffRouteTracker();
		journey = new JourneyTracker();
		destination = new DestinationController(plugin, session, routes, marker, offRoute, journey);
	}

	@Test
	public void onlyTheCurrentRequestCanRecoverWildernessTargetsOnRefresh()
	{
		int first = WorldPointUtil.packWorldPoint(3339, 3696, 0);
		int next = WorldPointUtil.packWorldPoint(3037, 3700, 0);
		org.mockito.Mockito.doAnswer(i -> {
			Set<Integer> sites = i.getArgument(0);
			if (sites.contains(BANK)) sites.remove(first);
			return null;
		}).when(pathfinderConfig).filterLocations(any());
		destination.set(HERE, new java.util.HashSet<>(Set.of(BANK, first)), false);
		assertEquals(Set.of(BANK), destination.targets());
		org.mockito.Mockito.doNothing().when(pathfinderConfig).filterLocations(any());
		destination.set(HERE, new java.util.HashSet<>(destination.targets()), true);
		assertEquals(Set.of(BANK, first), destination.targets());
		destination.set(HERE, new java.util.HashSet<>(Set.of(next)), false);
		assertEquals(Set.of(next), destination.targets());
	}

	@Test
	public void packedBankTripKeepsThePickupListAndResumesTheOriginalDestination()
	{
		destination.pin(THERE);
		var tablet = new TeleportMethod(gps.transport.TransportType.TELEPORTATION_ITEM, "Falador tablet", THERE);
		var route = new RouteOption(java.util.List.of(), java.util.List.of(tablet), java.util.List.of(), java.util.List.of(),
			10, 10, true, Set.of(tablet), java.util.List.of(), 0);
		route.markOncePacked();
		when(plugin.getClient()).thenReturn(client);
		destination.goToNearestBank(false, route);
		assertEquals(java.util.List.of("Falador tablet"), destination.packingList());
		assertEquals(Set.of(THERE), destination.pendingResume().targets);
		destination.arrived();
		assertTrue(destination.packingList().isEmpty());
		assertEquals(Set.of(THERE), destination.targets());
	}

	@Test
	public void changingCharacterDropsThePackedTripAndPreservesAnOrdinaryPin()
	{
		destination.pin(THERE);
		destination.cancelPacking();
		assertEquals(Set.of(THERE), destination.targets());
		var route = new RouteOption(java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of(),
			10, 10, true, Set.of(), java.util.List.of(), 0);
		route.markOncePacked();
		destination.goToNearestBank(false, route);
		assertNotNull(destination.pendingResume());
		destination.cancelPacking();
		assertTrue(destination.targets().isEmpty());
		assertNull(destination.pendingResume());
		assertNull(destination.packedChoice());
		assertTrue(destination.packingList().isEmpty());
	}

	@Test
	public void aClearAlreadyQueuedAfterThePackedClickCannotBeOverwrittenByAnotherBankTask()
	{
		destination.pin(THERE);
		var queue = new java.util.ArrayDeque<Runnable>();
		org.mockito.Mockito.doAnswer(i -> queue.add(i.getArgument(0))).when(clientThread).invokeLater(any(Runnable.class));
		var route = new RouteOption(java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of(),
			10, 10, true, Set.of(), java.util.List.of(), 0);
		route.markOncePacked();
		queue.add(() -> destination.goToNearestBank(false, route)); // RouteController has just validated this click.
		queue.add(destination::clear);
		while (!queue.isEmpty()) queue.remove().run();
		assertFalse(destination.hasTargets());
		assertTrue(destination.packingList().isEmpty());
	}

	@Test
	public void aPinRecordsTheDestinationAndArmsTheJourney()
	{
		session.begin(HERE, Set.of(BANK));
		destination.pin(THERE);

		assertEquals(HERE, destination.start());
		assertEquals(Set.of(THERE), destination.targets());
		assertTrue(destination.hasTargets());
		assertEquals("map pin", destination.source());
		assertFalse(destination.isRoundTrip());
		assertEquals("the pin sits on the target", THERE, marker.pinnedTile());
		assertEquals("a fresh destination starts at the default cost band", RouteSession.DEFAULT_COST_MULTIPLE, session.costMultiple());
		verify(pathfinderConfig).refresh();
		verify(pathfinderConfig).filterLocations(Set.of(THERE));
		assertEquals("the journey is armed, not started", 0, journey.elapsedMillis(1000));
	}

	@Test
	public void aClearForgetsEverythingAndKeepsTheCatalogStreaming()
	{
		destination.pin(THERE);
		destination.clear();

		assertEquals(WorldPointUtil.UNDEFINED, destination.start());
		assertTrue(destination.targets().isEmpty());
		assertNull(destination.source());
		assertEquals(WorldPointUtil.UNDEFINED, marker.pinnedTile());
		verify(service).generate(eq(WorldPointUtil.UNDEFINED), eq(Set.of()), any(), any(), anyInt(), anyInt(), anyBoolean(), eq(0), any());
	}

	@Test
	public void withoutAPlayerPositionNothingChanges()
	{
		when(plugin.getPlayerLocation()).thenReturn(WorldPointUtil.UNDEFINED);
		destination.pin(THERE);
		assertTrue(destination.targets().isEmpty());
		assertEquals(WorldPointUtil.UNDEFINED, marker.pinnedTile());
		verify(pathfinderConfig, never()).refresh();
	}

	@Test
	public void aRoundTripCategoryKeepsItsFlagAndRecomputesAtOnce()
	{
		destination.setNearestCategory(Set.of(BANK, THERE), "nearest bank", true);
		assertTrue(destination.isRoundTrip());
		assertEquals(Set.of(BANK, THERE), destination.targets());
		assertEquals("nearest bank", destination.source());
		assertEquals("a category has no single tile to pin", WorldPointUtil.UNDEFINED, marker.pinnedTile());
		verify(service, times(1)).generate(eq(HERE), eq(Set.of(BANK, THERE)), any(), any(), anyInt(), anyInt(), eq(true), eq(0), any());

		destination.pin(THERE);
		assertFalse("an ordinary destination is one-way again", destination.isRoundTrip());
		destination.setNearestCategory(Set.of(), "nothing", true);
		assertEquals("an empty category is ignored", Set.of(THERE), destination.targets());
	}

	@Test
	public void nearestBankAndMapIconDropUnavailableBoothsAfterRefreshing()
	{
		int jack = WorldPointUtil.packWorldPoint(2099, 3919, 0);
		int blocked = WorldPointUtil.packWorldPoint(2097, 3919, 0);
		when(pathfinderConfig.getDestinations("bank")).thenReturn(Set.of(jack, blocked));
		lenient().doAnswer(call ->
		{
			Set<Integer> sites = call.getArgument(0);
			sites.remove(blocked);
			return null;
		}).when(pathfinderConfig).filterInaccessibleBanks(any());
		destination.findClosest("bank");
		assertEquals(Set.of(jack), destination.targets());
		destination.goToNearest(nearest("bank"));
		assertTrue(destination.targets().contains(jack));
		assertFalse(destination.targets().contains(blocked));
		destination.goToNearest(nearest("bank_round_trip"));
		assertTrue(destination.targets().contains(jack));
		assertFalse(destination.targets().contains(blocked));
		verify(pathfinderConfig, times(3)).refresh();

		destination.pin(blocked);
		destination.findClosest("bank");
		assertTrue("appending bank choices preserves a player's explicit pin", destination.targets().contains(blocked));
	}

	@Test
	public void findClosestAppendsTheCategoryToTheCurrentTargets()
	{
		when(pathfinderConfig.getDestinations("bank")).thenReturn(Set.of(BANK));
		destination.pin(THERE);
		destination.findClosest("bank");
		assertEquals(Set.of(THERE, BANK), destination.targets());
	}

	@Test
	public void aRecalculationMovesTheStartDropsThePickAndRegenerates()
	{
		destination.pin(THERE);
		int elsewhere = WorldPointUtil.packWorldPoint(3250, 3250, 0);
		destination.recalculateFrom(elsewhere, Set.of(THERE));
		assertEquals(elsewhere, destination.start());
		verify(service).generate(eq(elsewhere), eq(Set.of(THERE)), any(), any(), anyInt(), anyInt(), anyBoolean(), eq(0), any());
	}

	private static Destinations.NearestOption nearest(String id)
	{
		return Destinations.NEAREST_OPTIONS.stream().filter(o -> o.id.equals(id)).findFirst().orElseThrow();
	}

	/** A player suggestion: the destination a nearest-bank trip replaced is resumed at the bank. */
	@Test
	public void aBankTripResumesTheDestinationItReplacedOnArrival()
	{
		when(plugin.getEngineBankTiles()).thenReturn(Set.of(BANK));
		when(plugin.getClient()).thenReturn(client);
		destination.pin(THERE);

		destination.goToNearest(nearest("bank"));
		assertTrue("the bank trip targets the engine's banks", destination.targets().contains(BANK));
		assertEquals("nearest bank", destination.source());

		destination.arrived();
		assertEquals("the pin is back", Set.of(THERE), destination.targets());
		assertEquals("map pin", destination.source());
		assertEquals(THERE, marker.pinnedTile());
		verify(client).addChatMessage(eq(ChatMessageType.GAMEMESSAGE), eq(""), anyString(), eq(null));

		destination.arrived();
		assertTrue("arriving at the resumed destination just clears it", destination.targets().isEmpty());
	}

	@Test
	public void aNamedSearchKeepsItsPlaceThroughABankStopAndClearsOnANewPin()
	{
		when(plugin.getClient()).thenReturn(client);
		destination.routeToPlace(new Destinations.Entry("place", "Dwarven Mine", THERE));
		assertEquals(Set.of(THERE), destination.targets());
		assertEquals("search", destination.source());
		assertEquals("To Dwarven Mine", destination.headerLine());
		destination.visitStop(Set.of(BANK), "nearest bank", false);
		assertEquals("Bank stop, then Dwarven Mine", destination.headerLine());
		destination.arrived();
		assertEquals("To Dwarven Mine", destination.headerLine());
		destination.routeToPlace(new Destinations.Entry("bank", "Falador Bank", BANK, Set.of(BANK, THERE), null));
		assertEquals("To Falador Bank", destination.headerLine());
		assertEquals(Set.of(BANK, THERE), destination.targets());
		destination.pin(HERE);
		assertEquals("Destination set by map pin", destination.headerLine());
		destination.clear();
		assertNull(destination.headerLine());
	}

	@Test
	public void balloonSetupStopResumesTheOriginalPin()
	{
		when(plugin.getClient()).thenReturn(client);
		destination.pin(THERE);
		destination.visitStop(Set.of(WorldPointUtil.packWorldPoint(2941, 3420, 0)), "balloon station", false);
		destination.arrived();
		assertEquals(Set.of(THERE), destination.targets());
		verify(client).addChatMessage(ChatMessageType.GAMEMESSAGE, "", "GPS: resuming your previous route.", null);
	}

	@Test
	public void anotherDestinationDuringTheTripCancelsTheResume()
	{
		when(plugin.getEngineBankTiles()).thenReturn(Set.of(BANK));
		destination.pin(THERE);
		destination.goToNearest(nearest("bank"));
		int elsewhere = WorldPointUtil.packWorldPoint(3250, 3250, 0);
		destination.pin(elsewhere);

		destination.arrived();
		assertTrue(destination.targets().isEmpty());
		verify(plugin, never()).getClient();
	}

	@Test
	public void aBankTripWithNothingActiveJustArrives()
	{
		when(plugin.getEngineBankTiles()).thenReturn(Set.of(BANK));
		destination.goToNearest(nearest("bank"));
		destination.arrived();
		assertTrue(destination.targets().isEmpty());
		verify(plugin, never()).getClient();
	}

	@Test
	public void andBackDuringTheTripStillResumesTheOriginal()
	{
		when(plugin.getEngineBankTiles()).thenReturn(Set.of(BANK));
		when(plugin.getClient()).thenReturn(client);
		destination.pin(THERE);
		destination.goToNearest(nearest("bank"));
		destination.goToNearest(nearest("bank_round_trip"));
		assertTrue(destination.isRoundTrip());

		destination.arrived();
		assertEquals(Set.of(THERE), destination.targets());
		assertFalse("the resumed pin is one-way, as it was", destination.isRoundTrip());
	}

	@Test
	public void anotherPluginsNewTargetForgetsTheTrip()
	{
		when(plugin.getEngineBankTiles()).thenReturn(Set.of(BANK));
		destination.pin(THERE);
		destination.goToNearest(nearest("bank"));
		destination.forgetBankTrip();

		destination.arrived();
		assertTrue(destination.targets().isEmpty());
		verify(plugin, never()).getClient();
	}

	@Test
	public void aNonBankNearestOptionStartsNoTrip()
	{
		destination.pin(THERE);
		destination.goToNearest(nearest("altar"));
		assertEquals("nearest altar", destination.source());

		destination.arrived();
		assertTrue(destination.targets().isEmpty());
		verify(plugin, never()).getClient();
	}

	/** A no-op callback (checkstyle wants a block's braces on their own lines, so no inline lambda). */
	private static void noop()
	{
	}

	@Test
	public void aBankClickAddsAStopOnlyWithARouteUnderWay()
	{
		assertFalse("nothing set", destination.bankClickAddsStop());
		destination.pin(THERE);
		assertTrue("a pin resumes after the bank", destination.bankClickAddsStop());
		destination.clear();
		assertFalse(destination.bankClickAddsStop());
	}
}
