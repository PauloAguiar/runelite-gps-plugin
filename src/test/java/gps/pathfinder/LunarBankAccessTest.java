package gps.pathfinder;

import gps.Destinations;
import gps.ShortestPathConfig;
import gps.WorldPointUtil;
import java.util.HashSet;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class LunarBankAccessTest
{
	private final Client client = mock(Client.class, withSettings().stubOnly());
	private final ItemContainer inventory = mock(ItemContainer.class);
	private final ItemContainer equipment = mock(ItemContainer.class);
	private final Item[] seal = {new Item(ItemID.LUNAR_SEAL_OF_PASSAGE, 1)};
	private QuestState mentor = QuestState.IN_PROGRESS;
	private QuestState diplomacy = QuestState.FINISHED;

	@Test
	public void withdrawalsFollowTheCharacterAtEachBooth()
	{
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenAnswer(call -> Thread.currentThread());
		when(client.getItemContainer(InventoryID.INV)).thenReturn(inventory);
		when(client.getItemContainer(InventoryID.WORN)).thenReturn(equipment);
		when(inventory.getItems()).thenReturn(new Item[0]);
		when(equipment.getItems()).thenReturn(new Item[0]);
		TestPathfinderConfig config = new TestPathfinderConfig(client, new ShortestPathConfig() { })
		{
			@Override public QuestState getQuestState(Quest quest)
			{
				if (quest == Quest.DREAM_MENTOR) return mentor;
				if (quest == Quest.LUNAR_DIPLOMACY) return diplomacy;
				return QuestState.FINISHED;
			}
		};
		when(client.getVarbitValue(VarbitID.LUNAR_QUEST_MAIN)).thenReturn(190);
		config.setBankSnapshot(seal);
		assertBooths(config, false, false);
		when(client.getVarbitValue(VarbitID.FREMENNIK_DIARY_ELITE_COMPLETE)).thenReturn(1);
		assertBooths(config, false, false);
		mentor = QuestState.FINISHED;
		assertBooths(config, false, true);
		when(inventory.getItems()).thenReturn(seal);
		assertBooths(config, true, true);
		when(inventory.getItems()).thenReturn(new Item[0]);
		when(equipment.getItems()).thenReturn(seal);
		assertBooths(config, true, true);
		when(equipment.getItems()).thenReturn(new Item[0]);
		mentor = QuestState.NOT_STARTED;
		when(client.getVarbitValue(VarbitID.FREMENNIK_ELITE_REWARD)).thenReturn(1);
		assertBooths(config, true, true);
		when(client.getVarbitValue(VarbitID.FREMENNIK_ELITE_REWARD)).thenReturn(0);
		diplomacy = QuestState.IN_PROGRESS;
		when(inventory.getItems()).thenReturn(seal);
		when(client.getVarbitValue(VarbitID.LUNAR_QUEST_MAIN)).thenReturn(120);
		assertBooths(config, false, false);
		when(client.getVarbitValue(VarbitID.LUNAR_QUEST_MAIN)).thenReturn(125);
		assertBooths(config, true, true);
		when(inventory.getItems()).thenReturn(new Item[0]);
		assertBooths(config, false, false);
	}

	private static void assertBooths(PathfinderConfig config, boolean normal, boolean jack)
	{
		config.refresh();
		var search = config.copyForParallelSearch();
		int otherAmenity = WorldPointUtil.packWorldPoint(3200, 3200, 0);
		var nearest = new HashSet<>(Set.of(otherAmenity));
		for (int x = 2097; x <= 2099; x++) nearest.add(WorldPointUtil.packWorldPoint(x, 3919, 0));
		config.filterInaccessibleBanks(nearest);
		assertTrue(nearest.contains(otherAmenity));
		for (int x = 2097; x <= 2099; x++)
		{
			int tile = WorldPointUtil.packWorldPoint(x, 3919, 0);
			boolean expected = x == 2099 ? jack : normal;
			assertEquals("standing at booth " + x, expected, config.bankAccessible(tile));
			assertEquals(expected, search.bankAccessible(tile));
			assertEquals(expected, nearest.contains(tile));
		}
	}

	@Test
	public void rawNearestBankTargetsCannotBypassTheThreeCuratedBooths()
	{
		Set<Integer> raw = Destinations.tilesForCategory("bank", null);
		for (int x = 2096; x <= 2100; x++)
			for (int y = 3919; y <= 3922; y++)
				if (x < 2097 || x > 2099 || y != 3919)
					assertFalse("invalid bank access tile " + x + ", " + y,
						raw.contains(WorldPointUtil.packWorldPoint(x, y, 0)));
	}
}
