package gps.pathfinder;

import gps.HostedHouse;
import gps.PlayerOwnedHouse;
import gps.ShortestPathConfig;
import gps.TeleportationItem;
import gps.transport.Transport;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.QuestState;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;
import static gps.WorldPointUtil.packWorldPoint;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class HouseTabletAccessTest {
	@Test public void carriedHouseTabletOffersOnlyThePlayersOwnEntranceAndOutsideLocation() {
		var client = mock(Client.class);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenReturn(Thread.currentThread());
		var inventory = mock(ItemContainer.class);
		when(inventory.getItems()).thenReturn(new Item[]{new Item(ItemID.POH_TABLET_TELEPORTTOHOUSE, 1)});
		when(client.getItemContainer(InventoryID.INV)).thenReturn(inventory);
		ShortestPathConfig config = new ShortestPathConfig() {
			@Override public TeleportationItem useTeleportationItems() { return TeleportationItem.INVENTORY; }
		};
		var routes = new TestPathfinderConfig(client, config, QuestState.FINISHED, false, false).copyForPlanning();
		routes.setPlanningMode(false);
		routes.setBypassItemPossession(false);
		routes.setConsiderBank(false);

		when(client.getVarbitValue(VarbitID.POH_HOUSE_LOCATION)).thenReturn(1);
		assertEquals(Map.of("Inside", PlayerOwnedHouse.LANDING, "Outside Rimmington", packWorldPoint(2953, 3224, 0)), houseTabletEdges(routes));
		when(client.getVarbitValue(VarbitID.POH_HOUSE_LOCATION)).thenReturn(2);
		assertEquals(Map.of("Inside", PlayerOwnedHouse.LANDING, "Outside Taverley", packWorldPoint(2893, 3465, 0)), houseTabletEdges(routes));
		when(client.getVarbitValue(VarbitID.POH_HOUSE_LOCATION)).thenReturn(0);
		assertTrue(houseTabletEdges(routes).isEmpty());
	}

	private static Map<String, Integer> houseTabletEdges(PathfinderConfig routes) {
		routes.refresh();
		String prefix = "Teleport to House tablet (";
		return Arrays.stream(routes.getUsableTeleports(false))
			.filter(row -> row.getDisplayInfo() != null && row.getDisplayInfo().startsWith(prefix))
			.peek(row -> assertNotEquals("A normal house tablet cannot directly enter a host", HostedHouse.LANDING, row.getDestination()))
			.collect(Collectors.toMap(row -> row.getDisplayInfo().substring(prefix.length(), row.getDisplayInfo().length() - 1),
				Transport::getDestination));
	}
}
