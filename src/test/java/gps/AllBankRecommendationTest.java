package gps;

import gps.pathfinder.TestPathfinderConfig;
import gps.transport.TransportType;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static gps.AlternativeRoutesMode.ALL_EVERYTHING;
import static gps.AlternativeRoutesMode.OWNED_INVENTORY;
import static gps.AlternativeRoutesMode.OWNED_WITH_BANK;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class AllBankRecommendationTest
{
	private static final int GE_BANK = WorldPointUtil.packWorldPoint(3162, 3489, 0);
	private static final int GE_TREE = WorldPointUtil.packWorldPoint(3185, 3508, 0);
	private static final int VARROCK_SQUARE = WorldPointUtil.packWorldPoint(3213, 3429, 0);
	private static final Item TABLET = new Item(8007, 1);
	private final ItemContainer inventory = mock(ItemContainer.class);
	private final ShortestPathConfig config = spy(new ShortestPathConfig() { });
	private AlternativeRoutesService service;
	private TestPathfinderConfig live;

	@Before
	public void setUp()
	{
		Client client = mock(Client.class, withSettings().stubOnly());
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenAnswer(call -> Thread.currentThread());
		when(client.getBoostedSkillLevel(any(Skill.class))).thenReturn(99);
		when(client.getVarbitValue(VarbitID.POH_HOUSE_LOCATION)).thenReturn(1);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_TELE_6)).thenReturn(1); // Varrock, via the menu
		when(inventory.getItems()).thenReturn(new Item[0]);
		when(client.getItemContainer(InventoryID.INV)).thenReturn(inventory);
		ClientThread clientThread = mock(ClientThread.class);
		doAnswer(call -> {
			((Runnable) call.getArgument(0)).run();
			return null;
		}).when(clientThread).invokeLater(any(Runnable.class));
		TypeOverrides.only(TransportType.SPIRIT_TREE, TransportType.TELEPORTATION_PORTAL_POH, TransportType.TELEPORTATION_ITEM);
		live = new TestPathfinderConfig(client, config, QuestState.FINISHED, false, false);
		live.setPohPortalScan(Set.of(), true);
		service = new AlternativeRoutesService(clientThread, live.copyForPlanning());
	}

	@After
	public void tearDown()
	{
		if (service != null) service.shutdown();
		TypeOverrides.clear();
	}

	@Test
	public void fromTheGeBankAllIncludesThePickupInTheWinningTabletRoute() throws Exception
	{
		live.setBankSnapshot(new Item[]{TABLET});
		List<RouteOption> page = routes(GE_BANK, ALL_EVERYTHING);
		RouteOption first = page.get(0);
		assertTrue(first.isUsableNow());
		assertTrue("the winning route withdraws the tablet", first.getBankMethods().stream()
			.anyMatch(method -> "Varrock tablet".equals(method.getDisplayInfo())));
		assertEquals(GE_BANK, first.getPath().stream().filter(step -> step.isBankVisited()).findFirst().orElseThrow().getPackedPosition());
		// Default pickup 15, tablet 4 game ticks (8 units), then 5 tiles to the square.
		assertEquals(28, first.getTotalCost());
		assertTrue("the carry-it-first planning alternative remains below", page.stream().skip(1)
			.anyMatch(route -> uses(route, "Varrock tablet") && !route.isViaBank() && route.getTotalCost() == 13));
		assertTrue(uses(routes(GE_BANK, OWNED_INVENTORY).get(0), "Portal Nexus: Varrock"));
		List<RouteOption> owned = routes(GE_BANK, OWNED_WITH_BANK);
		assertSameRecommendation(first, owned);
		assertTrue(owned.stream().noneMatch(route -> uses(route, "Varrock tablet") && !route.isViaBank()));
	}

	@Test
	public void fromTheGeTreeAllSkipsTheSlowerBankTrip() throws Exception
	{
		live.setBankSnapshot(new Item[]{TABLET});
		RouteOption first = routes(GE_TREE, ALL_EVERYTHING).get(0);
		assertTrue(first.isUsableNow());
		assertFalse(first.isViaBank());
		assertTrue(uses(first, "Portal Nexus: Varrock"));
		assertEquals(17, first.getTotalCost());
		assertSameRecommendation(first, routes(GE_TREE, OWNED_WITH_BANK));
	}

	@Test
	public void carriedTabletsDoNotRequireAnotherCopyFromTheBank() throws Exception
	{
		live.setBankSnapshot(new Item[]{TABLET});
		when(inventory.getItems()).thenReturn(new Item[]{TABLET});
		RouteOption first = routes(GE_BANK, ALL_EVERYTHING).get(0);
		assertTrue(uses(first, "Varrock tablet"));
		assertFalse(first.isViaBank());
		assertEquals(13, first.getTotalCost());
		assertSameRecommendation(first, routes(GE_BANK, OWNED_WITH_BANK));
	}

	@Test
	public void anUnknownOrNewlyEmptiedBankSuppliesNoTablet() throws Exception
	{
		assertTrue(uses(routes(GE_BANK, ALL_EVERYTHING).get(0), "Portal Nexus: Varrock"));
		live.setBankSnapshot(new Item[]{TABLET});
		assertTrue(routes(GE_BANK, ALL_EVERYTHING).get(0).isViaBank());
		live.setBankSnapshot(new Item[0]);
		assertTrue(uses(routes(GE_BANK, ALL_EVERYTHING).get(0), "Portal Nexus: Varrock"));
	}

	@Test
	public void equallyFastRoutesSkipTheBank() throws Exception
	{
		// At this tile both routes cost 42 units with a 29-unit bank pickup.
		doReturn(29).when(config).costBankPickup();
		live.setBankSnapshot(new Item[]{TABLET});
		RouteOption first = routes(GE_BANK, ALL_EVERYTHING).get(0);
		assertEquals(42, first.getTotalCost());
		assertFalse(first.isViaBank());
		assertTrue(uses(first, "Portal Nexus: Varrock"));
	}

	private static void assertSameRecommendation(RouteOption planning, List<RouteOption> usable)
	{
		RouteOption first = RouteOption.fastestUsable(usable, r -> RouteVerdicts.reachesTarget(r, Set.of(VARROCK_SQUARE), 2));
		assertNotNull(first);
		assertEquals(planning.getTotalCost(), first.getTotalCost());
		assertEquals(planning.getMethods(), first.getMethods());
		assertEquals(planning.isViaBank(), first.isViaBank());
	}

	private List<RouteOption> routes(int start, AlternativeRoutesMode mode) throws Exception
	{
		CompletableFuture<List<RouteOption>> result = new CompletableFuture<>();
		service.generate(start, Set.of(VARROCK_SQUARE), Set.of(), mode, 10, 3, false, 2,
			(page, catalog, unavailable, done) -> {
				if (done) result.complete(page);
			});
		return result.get(45, TimeUnit.SECONDS);
	}

	private static boolean uses(RouteOption route, String label)
	{
		return route.getMethods().stream().anyMatch(method -> label.equals(method.getDisplayInfo()));
	}
}
