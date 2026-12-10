package gps.pathfinder;

import java.util.Map;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import org.junit.Test;
import gps.HostedHouse;
import gps.transport.Transport;
import gps.transport.TransportLoader;
import gps.transport.TransportType;

public class TransportCountingTest
{
	private static final Map<Integer, Set<Transport>> transports = TransportLoader.loadAllFromResources();

	@Test
	public void testNumberOfCharterShips()
	{
		int actualCount = 0;
		for (int origin : transports.keySet())
		{
			for (Transport transport : transports.get(origin))
			{
				if (TransportType.CHARTER_SHIP.equals(transport.getType()))
				{
					actualCount++;
				}
			}
		}
		/*
		 * Info:
		 * There are currently 17 unique charter ship origin/destinations (The Pandemonium
		 * joined 2026-09-07). If every combination was possible then it would be 17^2 = 289.
		 * It is impossible to travel from and to the same place, so subtract the port count.
		 * It is also impossible to travel between certain places, presumably because the
		 * distance between them is too small: 12 of these among the original 16, plus the
		 * Pandemonium's two ferry neighbours (Musa Point and Port Sarim) in both directions.
		 * Deepfin Point, Port Roberts, Red Rock and The Summer Shore joined on 2026-10-28,
		 * each reachable from and to every other port: 21 ports.
		 */
		assertEquals(21 * 21 - 21 - 12 - 4, actualCount);
	}

	@Test
	public void testNumberOfGnomeGliders()
	{
		// All permutations of gnome glider transports are resolved from origins and
		// destinations
		int actualCount = 0;
		for (int origin : transports.keySet())
		{
			for (Transport transport : transports.get(origin))
			{
				if (TransportType.GNOME_GLIDER.equals(transport.getType()))
				{
					actualCount++;
				}
			}
		}
		/*
		 * Info:
		 * NB: Lemanto Andra (Digsite) can only be destination and not origin
		 * single_glider_origin_locations * (number_of_gnome_gliders - 1)
		 * 1 * 6 // Ta Quir Priw (Gnome Stronghold)
		 * + 3 * 6 // Gandius (Karamja)
		 * + 3 * 6 // Kar-Hewo (Al-Kharid)
		 * + 2 * 6 // Sindarpos (White Wolf Mountain)
		 * + 3 * 6 // Lemantolly Undri (Feldip Hills)
		 * + 3 * 6 // Ookookolly Undri (Ape Atoll)
		 * = 90 network permutations
		 * + 2 // Waydar's Monkey Madness flights: explicit rows in gnome_gliders.tsv, not network
		 * = 92
		 */
		assertEquals(92, actualCount);
	}

	@Test
	public void testNumberOfHotAirBalloons()
	{
		// All permutations of hot air balloon transports are resolved from origins and
		// destinations
		int actualCount = 0;
		for (int origin : transports.keySet())
		{
			for (Transport transport : transports.get(origin))
			{
				if (TransportType.HOT_AIR_BALLOON.equals(transport.getType()))
				{
					actualCount++;
				}
			}
		}
		/*
		 * Info:
		 * single_hot_air_balloon_origin_locations * (number_of_hot_air_balloons - 1)
		 * 6 * 5 // Entrana
		 * + 8 * 5 // Taverley
		 * + 8 * 5 // Crafting Guild
		 * + 8 * 5 // Varrock
		 * + 7 * 5 // Castle Wars
		 * + 8 * 5 // Grand Tree
		 * = 225
		 */
		assertEquals(225, actualCount);
	}

	@Test
	public void testNumberOfMagicMushtrees()
	{
		// All permutations of magic mushtree transports are resolved from origins and
		// destinations
		int actualCount = 0;
		for (int origin : transports.keySet())
		{
			for (Transport transport : transports.get(origin))
			{
				if (TransportType.MAGIC_MUSHTREE.equals(transport.getType()))
				{
					actualCount++;
				}
			}
		}
		/*
		 * Info:
		 * single_mushtree_origin_locations * (number_of_magic_mushtrees - 1)
		 * 2 * 3 // House on the Hill
		 * + 2 * 3 // Verdant Valley
		 * + 2 * 3 // Sticky Swamp
		 * + 2 * 3 // Mushroom Meadow
		 * = 24
		 */
		assertEquals(24, actualCount);
	}

	@Test
	public void testNumberOfMountainGuides()
	{
		int actualCount = 0;
		for (int origin : transports.keySet())
		{
			for (Transport transport : transports.get(origin))
			{
				if (TransportType.MOUNTAIN_GUIDE.equals(transport.getType()))
				{
					actualCount++;
				}
			}
		}
		/*
		 * Info:
		 * 6 // Quidamortem triangle (3 stops, all directed pairs)
		 * + 2 // Auburn Valley <-> Quetzacalli Gorge
		 * = 8
		 */
		assertEquals(8, actualCount);
	}

	@Test
	public void testNumberOfQuetzals()
	{
		// All but 2 permutations of quetzal transports are resolved from origins and destinations
		int actualCount = 0;
		for (int origin : transports.keySet())
		{
			for (Transport transport : transports.get(origin))
			{
				if (TransportType.QUETZAL.equals(transport.getType()))
				{
					actualCount++;
				}
			}
		}
		/*
		 * Info:
		 * NB: Primio can only be used between Varrock and Civitas illa Fortis (2 point-to-point
		 * flights, quetzal-typed so they are toggleable/excludable like the rest of the network)
		 * single_quetzal_origin_locations * (number_of_quetzals - 1) + 2
		 *   1 * 13 // Aldarin
		 * + 1 * 13 // Auburnvale
		 * + 1 * 13 // Civitas illa Fortis
		 * + 1 * 13 // Hunter Guild
		 * + 1 * 13 // Quetzacalli Gorge
		 * + 1 * 13 // Sunset Coast
		 * + 1 * 13 // Tal Teklan
		 * + 1 * 13 // The Teomat
		 * + 1 * 13 // Cam Torum entrance
		 * + 1 * 13 // Colossal Wyrm Remains
		 * + 1 * 13 // Fortis Colosseum
		 * + 1 * 13 // Kastori
		 * + 1 * 13 // Outer Fortis
		 * + 1 * 13 // Salvager Overlook
		 * + 2      // Primio
		 * = 184
		 */
		assertEquals(184, actualCount);
	}

	@Test
	public void testNumberOfQuetzalWhistles()
	{
		int actualCount = 0;
		for (int origin : transports.keySet())
		{
			for (Transport transport : transports.get(origin))
			{
				if (TransportType.QUETZAL_WHISTLE.equals(transport.getType()))
				{
					actualCount++;
				}
			}
		}
		/*
		 * 8 always-available destinations (after Twilight's Promise)
		 * + 6 destinations requiring a built platform
		 * = 14
		 */
		assertEquals(14, actualCount);
	}

	@Test
	public void testNumberOfSpiritTrees()
	{
		// All permutations of spirit tree transports are resolved from origins and
		// destinations
		int actualCount = 0;
		int guestCount = 0;
		for (int origin : transports.keySet())
		{
			for (Transport transport : transports.get(origin))
			{
				if (TransportType.SPIRIT_TREE.equals(transport.getType()))
				{
					if (HostedHouse.isRoute(transport)) guestCount++;
					else actualCount++;
				}
			}
		}
		/*
		 * Info:
		 * single_tree_origin_locations * (number_of_spirit_trees - 1)
		 * 15 * 13 // Tree Gnome Village
		 * + 14 * 13 // Gnome Stronghold
		 * + 8 * 13 // Battlefield of Khazard
		 * + 8 * 13 // Grand Exchange
		 * + 8 * 13 // Feldip Hills
		 * + 7 * 13 // Prifddinas
		 * + 12 * 13 // Port Sarim
		 * + 12 * 13 // Etceteria
		 * + 12 * 13 // Brimhaven
		 * + 12 * 13 // Hosidius
		 * + 12 * 13 // Farming Guild
		 * + 1 * 13 // Player-owned house
		 * + 12 * 13 // Poison Waste
		 * + 9 * 13 // Laguna Aurorae
		 * = 1846
		 */
		assertEquals(1846, actualCount);
		// The scanned host tree can depart to every network destination except the house.
		assertEquals(13, guestCount);
	}
}
