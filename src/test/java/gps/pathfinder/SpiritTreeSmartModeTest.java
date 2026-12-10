package gps.pathfinder;

import gps.AlternativeRoutesMode;
import gps.MethodAvailability;
import gps.PlayerOwnedHouse;
import gps.ShortestPathConfig;
import gps.TeleportationItem;
import gps.transport.Transport;
import gps.transport.TransportType;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.gameval.VarbitID;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import static gps.WorldPointUtil.packWorldPoint;
import static java.util.Map.entry;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class SpiritTreeSmartModeTest
{
	private static final Set<String> PERMANENT = Set.of("Tree Gnome Village", "Gnome Stronghold",
		"Battlefield of Khazard", "Grand Exchange", "Feldip Hills", "Prifddinas", "Poison Waste", "Laguna Aurorae");
	private static final Set<String> PATCHES = Set.of("Port Sarim", "Etceteria", "Brimhaven", "Hosidius", "Farming Guild");

	// A departure tile for each station. Etceteria's landing is a different tile from its departure.
	private static final Map<String, Integer> ORIGINS = Map.ofEntries(
		entry("Tree Gnome Village", packWorldPoint(2542, 3170, 0)),
		entry("Gnome Stronghold", packWorldPoint(2461, 3444, 0)),
		entry("Battlefield of Khazard", packWorldPoint(2555, 3259, 0)),
		entry("Grand Exchange", packWorldPoint(3185, 3508, 0)),
		entry("Feldip Hills", packWorldPoint(2488, 2850, 0)),
		entry("Prifddinas", packWorldPoint(3274, 6123, 0)),
		entry("Port Sarim", packWorldPoint(3058, 3257, 0)),
		entry("Etceteria", packWorldPoint(2613, 3856, 0)),
		entry("Brimhaven", packWorldPoint(2800, 3203, 0)),
		entry("Hosidius", packWorldPoint(1693, 3540, 0)),
		entry("Farming Guild", packWorldPoint(1251, 3750, 0)),
		entry("Your house", PlayerOwnedHouse.LANDING),
		entry("Poison Waste", packWorldPoint(2339, 3109, 0)),
		entry("Laguna Aurorae", packWorldPoint(1202, 2785, 0)));

	@Mock
	Client client;
	@Mock
	ShortestPathConfig config;

	private PathfinderConfig main;

	@Before
	public void before()
	{
		when(config.calculationCutoff()).thenReturn(30);
		when(config.useSpiritTrees()).thenReturn(true);
		when(config.useTeleportationItems()).thenReturn(TeleportationItem.NONE);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenReturn(Thread.currentThread());
		when(client.getBoostedSkillLevel(any(Skill.class))).thenReturn(99);
		main = new TestPathfinderConfig(client, config);
	}

	private static Set<String> destinationsFrom(PathfinderConfig search, String origin, boolean bankVisited)
	{
		Set<String> destinations = new HashSet<>();
		for (Transport edge : search.getTransportsPacked(bankVisited)
			.getOrDefault(ORIGINS.get(origin), TransportAvailability.EMPTY_TRANSPORTS))
		{
			if (edge.getType() == TransportType.SPIRIT_TREE)
			{
				String label = edge.getDisplayInfo();
				destinations.add(label.substring(label.indexOf(": ") + 2));
			}
		}
		return destinations;
	}

	private static void assertNetwork(PathfinderConfig search, Set<String> planted, boolean houseTree)
	{
		Set<String> open = new HashSet<>(PERMANENT);
		open.addAll(planted);
		if (houseTree) open.add("Your house");

		// Check the exact destination set in BOTH directions, including travel between patches.
		for (String origin : ORIGINS.keySet())
		{
			Set<String> expected = new HashSet<>();
			if (open.contains(origin))
			{
				expected.addAll(open);
				expected.remove(origin);
			}
			for (boolean bankVisited : new boolean[]{false, true})
			{
				assertEquals("Destinations from " + origin + ", bank visited=" + bankVisited,
					expected, destinationsFrom(search, origin, bankVisited));
			}
		}
	}

	@Test
	public void smartOffAssumesAllFarmableTrees()
	{
		when(config.spiritTreeSmartMode()).thenReturn(false);
		main.refresh();
		assertNetwork(main, PATCHES, false);
	}

	@Test
	public void unsyncedAndConfirmedEmptyAllowOnlyPermanentStations()
	{
		when(config.spiritTreeSmartMode()).thenReturn(true);
		PathfinderConfig planning = main.copyForPlanning();
		planning.refresh();
		assertNetwork(planning, Set.of(), false);
		main.availableSpiritTrees = Set.of();
		planning.refresh();
		assertNetwork(planning, Set.of(), false);
	}

	@Test
	public void eachConfirmedPatchCanBeUsedInBothDirections()
	{
		when(config.spiritTreeSmartMode()).thenReturn(true);
		for (String patch : PATCHES)
		{
			main.availableSpiritTrees = Set.of(patch);
			main.refresh();
			assertNetwork(main, Set.of(patch), false);
		}
	}

	@Test
	public void planningModesKeepTheSamePlantingAndHouseRequirements()
	{
		when(config.spiritTreeSmartMode()).thenReturn(true);
		when(config.usePoh()).thenReturn(true);
		main.availableSpiritTrees = Set.of("Etceteria", "Brimhaven");
		PathfinderConfig planning = main.copyForPlanning();
		for (boolean houseTree : new boolean[]{false, true})
		{
			when(config.usePohSpiritTree()).thenReturn(houseTree);
			for (AlternativeRoutesMode mode : AlternativeRoutesMode.values())
			{
				planning.setPlanningMode(mode == AlternativeRoutesMode.ALL_EVERYTHING);
				planning.setBypassItemPossession(!mode.isOwned());
				planning.setConsiderBank(mode == AlternativeRoutesMode.OWNED_WITH_BANK);
				planning.refresh();
				assertNetwork(planning, main.availableSpiritTrees, houseTree);
			}
		}
	}

	@Test
	public void lagunaAuroraeDestinationRequiresHavingMoored()
	{
		PathfinderConfig planning = new TestPathfinderConfig(client, config, QuestState.FINISHED, false, false).copyForPlanning();
		planning.setPlanningMode(false);
		planning.setBypassItemPossession(false);
		planning.refresh();
		assertFalse(destinationsFrom(planning, "Grand Exchange", false).contains("Laguna Aurorae"));

		// All may plan for an unlock the character lacks, but must show it as unavailable.
		planning.setPlanningMode(true);
		planning.setBypassItemPossession(true);
		planning.refresh();
		assertTrue(destinationsFrom(planning, "Grand Exchange", false).contains("Laguna Aurorae"));
		var laguna = planning.getMethodCatalog().stream()
			.filter(method -> method.getType() == TransportType.SPIRIT_TREE && method.label().equals("E: Laguna Aurorae"))
			.findFirst().orElseThrow();
		assertEquals(MethodAvailability.LOCKED, planning.getMethodAvailability().get(laguna));

		when(client.getVarbitValue(VarbitID.LAGUNA_AURORAE_VISITED)).thenReturn(1);
		planning.setPlanningMode(false);
		planning.setBypassItemPossession(false);
		planning.refresh();
		assertTrue(destinationsFrom(planning, "Grand Exchange", false).contains("Laguna Aurorae"));
		assertEquals(MethodAvailability.AVAILABLE, planning.getMethodAvailability().get(laguna));
	}

	@Test
	public void farmingGuildArrivalRequiresBoosted85EvenAfterPlanting()
	{
		when(config.spiritTreeSmartMode()).thenReturn(true);
		main.availableSpiritTrees = Set.of("Farming Guild");
		when(client.getBoostedSkillLevel(Skill.FARMING)).thenReturn(84);
		main.refresh();
		assertFalse(destinationsFrom(main, "Grand Exchange", false).contains("Farming Guild"));
		assertTrue(destinationsFrom(main, "Farming Guild", false).contains("Grand Exchange"));

		when(client.getBoostedSkillLevel(Skill.FARMING)).thenReturn(85);
		main.refresh();
		assertTrue(destinationsFrom(main, "Grand Exchange", false).contains("Farming Guild"));
	}

	@Test
	public void nestedReachabilityProbeReadsTheLiveCharactersPlantedTrees()
	{
		when(config.spiritTreeSmartMode()).thenReturn(true);
		PathfinderConfig planning = main.copyForPlanning();
		PathfinderConfig probe = planning.copyForPlanning();
		main.availableSpiritTrees = Set.of("Hosidius");
		probe.refresh();
		assertNetwork(probe, Set.of("Hosidius"), false);
	}
}
