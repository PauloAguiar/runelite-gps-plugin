package gps;

import gps.pathfinder.PathStep;
import gps.pathfinder.PathfinderConfig;
import gps.pathfinder.TestPathfinderConfig;
import gps.transport.BankPickupRequirements;
import gps.transport.Transport;
import gps.transport.TransportType;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.QuestState;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;
import org.mockito.Mockito;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The bank pickup names what the rest of the route needs from the bank, and now also says which
 * bank slots hold it, for the bank highlight: the ids of the items actually in the bank, so a
 * Games necklace(7) is both named and highlighted when the bank holds that variant.
 */
public class BankPickupItemIdsTest
{
	private static final int CAMULET_LANDING = WorldPointUtil.packWorldPoint(3106, 9315, 2);
	private static final int BURTHORPE = WorldPointUtil.packWorldPoint(2899, 3553, 0);

	@Test
	public void bankHighlightsTheShortfallUntilBothRemainingTeleportsAreCovered()
	{
		int tablet = 8007;
		var transport = new Transport.TransportBuilder().type(TransportType.TELEPORTATION_ITEM)
			.destination(BURTHORPE).itemRequirements(tablet + "=1").isConsumable(true).build();
		var use = new PathStep(BURTHORPE, true, 4, false, transport);
		var path = List.of(new PathStep(CAMULET_LANDING, false, 0), use, use, use);
		var route = new RouteOption(path, List.of(), List.of(), List.of(), 12, 12, true, Set.of(), List.of(), 0);
		route.setRoundTripPickups(Map.of(tablet, 1)); // Already carried one when the route was planned.
		Item[] bank = {new Item(tablet, 5)};
		assertEquals(Set.of(tablet), route.remainingPickups(1, null));
		assertEquals(Set.of(tablet), route.remainingPickups(1, new RoundTripItems(Map.of(tablet, 1), bank, id -> 0)));
		assertTrue(route.remainingPickups(1, new RoundTripItems(Map.of(tablet, 2), bank, id -> 0)).isEmpty());
	}

	@Test
	public void thePickupListsTheBankSlotsOfEveryItemTheRouteStillNeeds()
	{
		Client client = client();
		ShortestPathConfig config = Mockito.mock(ShortestPathConfig.class, invocation ->
		{
			String name = invocation.getMethod().getName();
			Class<?> type = invocation.getMethod().getReturnType();
			if (type == boolean.class)
			{
				return !"avoidWilderness".equals(name);
			}
			if (type == int.class)
			{
				return "calculationCutoff".equals(name) ? 120 : 0;
			}
			if (type == TeleportationItem.class)
			{
				return TeleportationItem.INVENTORY_AND_BANK;
			}
			return HybridPageFillTest.defaultValue(type);
		});
		PathfinderConfig owned = new TestPathfinderConfig(client, config, QuestState.FINISHED, true, true);
		Item[] bank = {new Item(ItemID.CAMULET, 1), new Item(ItemID.NECKLACE_OF_MINIGAMES_7, 1)};
		owned.setBankSnapshot(bank);
		owned.refresh();

		Set<Integer> banks = owned.getDestinations("bank");
		int bankTile = banks.iterator().next();
		List<PathStep> path = List.of(
			new PathStep(bankTile, false, 0),
			new PathStep(CAMULET_LANDING, true, 4),
			new PathStep(BURTHORPE, true, 8));

		BankPickupRequirements.Pickup pickup = BankPickupRequirements.compute(client, bank, owned,
			(a, b) -> EdgeTransports.forEdge(owned, a, b), banks, path, 0);

		assertEquals("one phrase per item step", 2, pickup.phrases.size());
		assertEquals("the phrase names the banked necklace", List.of("1 Item " + ItemID.CAMULET, "1 Item " + ItemID.NECKLACE_OF_MINIGAMES_7),
			pickup.phrases);
		assertEquals("the slots to light: the Camulet and the necklace the bank actually holds",
			Set.of(ItemID.CAMULET, ItemID.NECKLACE_OF_MINIGAMES_7), pickup.itemIds);
		assertFalse("the absent necklace is not highlighted", pickup.itemIds.contains(ItemID.NECKLACE_OF_MINIGAMES_8));
	}

	@Test
	public void thePickupIsTheSameOnTheMainConfigsLegacyDefaults()
	{
		// The plugin computes the pickup on its MAIN config: permanent items only, no bank path,
		// as the hidden settings default. The route was generated under the route mode, so the
		// pickup must still name what its steps need: the consumable necklace as much as the Camulet.
		Client client = client();
		ShortestPathConfig config = Mockito.mock(ShortestPathConfig.class, invocation ->
		{
			String name = invocation.getMethod().getName();
			Class<?> type = invocation.getMethod().getReturnType();
			if (type == boolean.class)
			{
				return !"avoidWilderness".equals(name) && !"includeBankPath".equals(name);
			}
			if (type == int.class)
			{
				return "calculationCutoff".equals(name) ? 120 : 0;
			}
			if (type == TeleportationItem.class)
			{
				return TeleportationItem.INVENTORY_NON_CONSUMABLE;
			}
			return HybridPageFillTest.defaultValue(type);
		});
		PathfinderConfig main = new TestPathfinderConfig(client, config, QuestState.FINISHED, true, true);
		Item[] bank = {new Item(ItemID.CAMULET, 1), new Item(ItemID.NECKLACE_OF_MINIGAMES_7, 1)};
		main.setBankSnapshot(bank);
		main.refresh();
		Set<Integer> banks = main.getDestinations("bank");
		int bankTile = banks.iterator().next();
		List<PathStep> path = List.of(
			new PathStep(bankTile, false, 0),
			new PathStep(CAMULET_LANDING, true, 4),
			new PathStep(BURTHORPE, true, 8));

		// The route as generated: both teleports are its methods, both gated on the bank.
		TeleportMethod camulet = new TeleportMethod(TransportType.TELEPORTATION_ITEM, "Camulet: Inside Enakhra's Temple", CAMULET_LANDING);
		TeleportMethod necklace = new TeleportMethod(TransportType.TELEPORTATION_ITEM, "Games necklace: Burthorpe", BURTHORPE);
		RouteOption route = new RouteOption(path, List.of(camulet, necklace), List.of(1, 2), List.of(4, 4), 8, 8, true,
			Set.of(camulet, necklace), List.of(0, 0), 0);
		assertTrue("the main config alone sees neither step",
			EdgeTransports.forEdge(main, path.get(0), path.get(1)).isEmpty() && EdgeTransports.forEdge(main, path.get(1), path.get(2)).isEmpty());

		BankPickupRequirements.Pickup pickup = BankPickupRequirements.compute(client, bank, main,
			(a, b) -> EdgeTransports.forRouteEdge(main, route, a, b), banks, path, 0);

		assertEquals(Set.of(ItemID.CAMULET, ItemID.NECKLACE_OF_MINIGAMES_7), pickup.itemIds);
	}

	/** A canoe step asks the bank for an axe unless one is stored at the stations (then nothing). */
	@Test
	public void aStoredCanoeAxeIsNotPickedUp()
	{
		for (boolean stored : new boolean[]{false, true})
		{
			Client client = client();
			ShortestPathConfig config = Mockito.mock(ShortestPathConfig.class, invocation ->
			{
				String name = invocation.getMethod().getName();
				Class<?> type = invocation.getMethod().getReturnType();
				if (type == boolean.class)
				{
					return "canoeAxeStored".equals(name) ? stored : !"avoidWilderness".equals(name);
				}
				if (type == int.class)
				{
					return "calculationCutoff".equals(name) ? 120 : 0;
				}
				if (type == TeleportationItem.class)
				{
					return TeleportationItem.INVENTORY_AND_BANK;
				}
				return HybridPageFillTest.defaultValue(type);
			});
			PathfinderConfig owned = new TestPathfinderConfig(client, config, QuestState.FINISHED, true, true);
			Item[] bank = {new Item(ItemID.BRONZE_AXE, 1)};
			owned.setBankSnapshot(bank);
			owned.refresh();
			int station = WorldPointUtil.packWorldPoint(3132, 3510, 0);
			List<PathStep> path = List.of(
				new PathStep(station, false, 0),
				new PathStep(WorldPointUtil.packWorldPoint(3240, 3242, 0), true, 30));
			TeleportMethod canoe = new TeleportMethod(TransportType.CANOE, "Lumbridge", path.get(1).getPackedPosition());
			RouteOption route = new RouteOption(path, List.of(canoe), List.of(1), List.of(30), 30, 30, true, Set.of(canoe), List.of(0), 0);
			BankPickupRequirements.Pickup pickup = BankPickupRequirements.compute(client, bank, owned,
				(a, b) -> EdgeTransports.forRouteEdge(owned, route, a, b), Set.of(station), path, 0);
			assertEquals(stored ? "stored: nothing to withdraw" : "no axe stored: the bank's bronze axe",
				stored ? Set.of() : Set.of(ItemID.BRONZE_AXE), pickup.itemIds);
		}
	}

	@Test
	public void offTheBankTileThereIsNothingToPickUp()
	{
		Client client = client();
		PathfinderConfig owned = new TestPathfinderConfig(client, Mockito.mock(ShortestPathConfig.class));
		Item[] bank = {new Item(ItemID.CAMULET, 1)};
		List<PathStep> path = List.of(new PathStep(CAMULET_LANDING, true, 0), new PathStep(BURTHORPE, true, 4));
		BankPickupRequirements.Pickup pickup = BankPickupRequirements.compute(client, bank, owned,
			(a, b) -> EdgeTransports.forEdge(owned, a, b), Set.of(), path, 0);
		assertTrue(pickup.phrases.isEmpty());
		assertTrue(pickup.itemIds.isEmpty());
	}

	/** A logged-in client with nothing on the player; item names read "Item <id>". */
	private static Client client()
	{
		final Thread clientThread = Thread.currentThread();
		return (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class},
			(proxy, method, args) ->
			{
				switch (method.getName())
				{
					case "getGameState":
						return GameState.LOGGED_IN;
					case "getClientThread":
						return clientThread;
					case "getBoostedSkillLevel":
						return 99;
					case "getItemDefinition":
						ItemComposition item = Mockito.mock(ItemComposition.class);
						Mockito.when(item.getName()).thenReturn("Item " + args[0]);
						return item;
					default:
						return HybridPageFillTest.defaultValue(method.getReturnType());
				}
			});
	}
}
