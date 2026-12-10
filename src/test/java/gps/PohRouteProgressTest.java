package gps;

import gps.pathfinder.PathStep;
import gps.pathfinder.PathfinderConfig;
import gps.transport.TransportType;
import gps.transport.Transport;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnitRunner;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(MockitoJUnitRunner.Silent.class)
public class PohRouteProgressTest
{
	private static final int START = WorldPointUtil.packWorldPoint(2969, 3224, 0);
	private static final int GE = WorldPointUtil.packWorldPoint(3165, 3479, 0);
	private static final int ROOM = WorldPointUtil.packWorldPoint(1947, 7109, 1);
	private static final int LANDING = PlayerOwnedHouse.LANDING;
	private static final Transport CAPE = new Transport.TransportBuilder().type(TransportType.TELEPORTATION_ITEM)
		.displayInfo("Construction cape: Tele to POH").destination(LANDING).itemRequirements("9789=1||9790=1").build();
	private static final Transport NEXUS = new Transport.TransportBuilder().type(TransportType.TELEPORTATION_PORTAL_POH)
		.displayInfo("Portal Nexus: Grand Exchange").origin(LANDING).destination(GE).objectInfo("Teleport Portal Nexus 33408").build();

	@Mock private Client client;
	@Mock private Player player;
	@Mock private WorldView view;
	@Mock private PathfinderConfig config;
	@Spy @InjectMocks private ShortestPathPlugin plugin;
	private RouteDirectionsOverlay hud;
	private RouteOption route;

	@Before
	public void setUp() throws ReflectiveOperationException
	{
		var fossil = ShortestPathPlugin.class.getDeclaredField("fossilTravel");
		fossil.setAccessible(true);
		fossil.set(plugin, new FossilTravel(client, null));
		when(config.getAllTransports()).thenReturn(new Transport[0]);
		when(config.getTransportsPacked(false)).thenReturn(new PrimitiveIntHashMap<>(1));
		when(config.getUsableTeleports(false)).thenReturn(new Transport[0]);
		when(client.getLocalPlayer()).thenReturn(player);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getWorldView(WorldView.TOPLEVEL)).thenReturn(view);
		when(player.getWorldView()).thenReturn(view);
		when(view.getId()).thenReturn(WorldView.TOPLEVEL);
		hud = new RouteDirectionsOverlay(client, plugin);
		doAnswer(call -> route).when(plugin).getDisplayedRoute();
		doAnswer(call -> hud.reachedIndexFor(route)).when(plugin).displayedRouteProgress();
		doReturn(true).when(plugin).routeReachesTarget(any());
		route = trip(true);
		shore(START);
	}

	private RouteOption trip(boolean fromOutside)
	{
		List<PathStep> path = new ArrayList<>();
		if (fromOutside) path.add(new PathStep(START, false));
		path.add(new PathStep(LANDING, false, 0, false, fromOutside ? CAPE : null));
		path.add(new PathStep(GE, false, 0, false, NEXUS));
		for (int y = 3480; y <= 3487; y++)
			path.add(new PathStep(WorldPointUtil.packWorldPoint(3165, y, 0), false, 0, true, null));
		return new RouteOption(path, fromOutside ? List.of(CAPE.method(), NEXUS.method()) : List.of(NEXUS.method()),
			fromOutside ? List.of(1, 2) : List.of(1), fromOutside ? List.of(4, 3) : List.of(3),
			16, 16, true, Set.of(), fromOutside ? List.of(0, 0) : List.of(0), 1);
	}

	private void shore(int packed)
	{
		when(view.isInstance()).thenReturn(false);
		when(view.getBaseX()).thenReturn(WorldPointUtil.unpackWorldX(packed));
		when(view.getBaseY()).thenReturn(WorldPointUtil.unpackWorldY(packed));
		when(player.getLocalLocation()).thenReturn(new LocalPoint(0, 0, WorldView.TOPLEVEL));
	}

	private void room(int region)
	{
		when(view.isInstance()).thenReturn(true);
		when(view.getMapRegions()).thenReturn(new int[]{region});
		// Actual template room (1947,7109,1), independent of the graph's landing (1923,5709,0).
		when(view.getInstanceTemplateChunks()).thenReturn(new int[][][]{{{(1 << 24) | (243 << 14) | (888 << 3)}}});
		when(player.getLocalLocation()).thenReturn(new LocalPoint(3 << 7, 5 << 7, WorldView.TOPLEVEL));
	}

	private void enteredUsingCape()
	{
		var visit = plugin.hostedHouseVisit();
		when(client.getTickCount()).thenReturn(5);
		MenuEntry entry = mock(MenuEntry.class);
		when(entry.getType()).thenReturn(MenuAction.CC_OP);
		when(entry.getParam1()).thenReturn(InterfaceID.Inventory.ITEMS);
		when(entry.getItemId()).thenReturn(ItemID.SKILLCAPE_CONSTRUCTION_TRIMMED);
		when(entry.getOption()).thenReturn("Tele to POH");
		when(entry.getTarget()).thenReturn("<col=ff9040>Construct. cape(t)</col>");
		plugin.onMenuOptionClicked(new MenuOptionClicked(entry));
		visit.locate(false, false, false, 5);
		room(7791);
		visit.locate(true, false, false, 6);
	}

	private String instruction()
	{
		List<RouteDirections.Step> steps = RouteDirections.build(plugin, route);
		hud.updateProgress(route, steps, System.currentTimeMillis());
		return hud.currentStep(steps).getText();
	}

	@Test
	public void capeArrivalAdvancesToNexusAndAReplanStartsInside()
	{
		assertTrue(instruction().contains("Construction cape"));
		assertTrue(plugin.nextStepItems().itemIds.contains(ItemID.SKILLCAPE_CONSTRUCTION_TRIMMED));
		enteredUsingCape();
		assertEquals("Use Portal Nexus: Grand Exchange", instruction());
		assertNull(plugin.nextStepItems());
		assertSame(NEXUS, RouteObjectHighlight.nextDeparture(route, plugin.displayedRouteProgress()));
		assertEquals(LANDING, plugin.altStart());
		route = trip(false);
		assertEquals("Use Portal Nexus: Grand Exchange", instruction());
		assertEquals(LANDING, plugin.altStart());
		shore(GE);
		assertTrue(instruction().startsWith("Walk"));
		assertEquals(GE, plugin.altStart());
	}

	@Test
	public void aDifferentGuestNexusRevokesThisVisitEvenAfterTheMenuCloses()
	{
		assertEquals(START, plugin.altStart());
		enteredUsingCape();
		assertEquals(LANDING, plugin.altStart());
		Widget menu = mock(Widget.class);
		when(client.getWidget(InterfaceID.TelenexusTeleport.UNIVERSE)).thenReturn(menu);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_TELE_45)).thenReturn(11);
		assertEquals(ROOM, plugin.altStart());
		plugin.hostedHouseVisit().locate(true, PohNexus.differentOpenMenu(client), false, 7);
		when(menu.isHidden()).thenReturn(true);
		assertEquals(ROOM, plugin.altStart());
	}

	@Test
	public void changingCharacterWhileIndoorsForgetsTheRoutedVisit()
	{
		assertEquals(START, plugin.altStart());
		enteredUsingCape();
		assertEquals(LANDING, plugin.altStart());
		plugin.onRuneScapeProfileChanged(null);
		assertEquals(ROOM, plugin.altStart());
	}

	@Test
	public void switchingDisplayedSpellsUpdatesTheCueWithinTheSameTick()
	{
		List<PathStep> path = List.of(new PathStep(START, false), new PathStep(GE, false));
		for (String name : List.of("Varrock Teleport", "Falador Teleport"))
		{
			Transport spell = new Transport.TransportBuilder().type(TransportType.TELEPORTATION_SPELL)
				.displayInfo(name).destination(GE).build();
			route = new RouteOption(path, List.of(spell.method()), List.of(1), List.of(3), 6, 6, true,
				Set.of(), List.of(0), 0);
			doReturn(Set.of(spell)).when(plugin).transportsForEdge(path.get(0), path.get(1));
			assertEquals(name, plugin.nextStepItems().spell);
		}
	}

	@Test
	public void aPersonalRouteOnScreenIsNotEvidenceOfWhoseHouseThePlayerEntered()
	{
		assertEquals(START, plugin.altStart());
		room(7791);
		plugin.hostedHouseVisit().locate(true, false, false, 3);
		assertEquals(ROOM, plugin.altStart());
		assertTrue(instruction().contains("Construction cape"));
	}

	@Test
	public void anotherInstanceAndAnUnrelatedHouseNeverClaimTheNextLeg()
	{
		instruction();
		room(1234);
		assertEquals(ROOM, plugin.altStart());
		route = null;
		shore(START);
		assertEquals(START, plugin.getPlayerLocation());
		room(7791);
		route = trip(true);
		assertEquals(ROOM, plugin.altStart());
		assertTrue(instruction().contains("Construction cape"));
	}
}
