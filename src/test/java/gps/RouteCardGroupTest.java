package gps;

import gps.pathfinder.PathStep;
import gps.transport.Transport;
import java.util.*;
import org.junit.Test;
import static gps.transport.TransportType.*;
import static org.junit.Assert.*;

public class RouteCardGroupTest
{
	private static final int GE = WorldPointUtil.packWorldPoint(3165, 3479, 0);
	private static final TeleportMethod SPELL = new TeleportMethod(TELEPORTATION_SPELL, "Varrock Teleport: GE", GE);
	private static final TeleportMethod TABLET = new TeleportMethod(TELEPORTATION_ITEM, "Varrock tablet: GE", GE);
	private static final TeleportMethod NEXUS = new TeleportMethod(TELEPORTATION_PORTAL_POH, "Portal Nexus: Grand Exchange", GE);
	private static final List<PathStep> PATH = List.of(new PathStep(PlayerOwnedHouse.LANDING, false, 0),
		new PathStep(GE, false, 8), new PathStep(GE + 1, false, 9, true, null));

	private static RouteOption trip(TeleportMethod method, List<PathStep> path, int ticks, Set<TeleportMethod> pickups)
	{
		return new RouteOption(path, List.of(method), List.of(1), List.of(ticks), 9, 9, true, pickups, List.of(0), 1);
	}

	private static RouteOption direct(TeleportMethod method)
	{
		return trip(method, PATH, 4, Set.of());
	}

	private static List<RouteCardGroup> groups(RouteOption... routes)
	{
		return RouteCardGroup.of(List.of(routes), Map.of(), r -> 0);
	}

	@Test
	public void packedGeAlternativesShareOneCardAndKeepTheirOriginalRoutes()
	{
		RouteOption spell = direct(SPELL), tablet = direct(TABLET);
		spell.markOncePacked();
		tablet.markOncePacked();
		var original = List.of(direct(NEXUS), tablet, direct(NEXUS), spell);
		var cards = RouteCardGroup.of(original,
			Map.of(SPELL, MethodAvailability.IN_BANK, TABLET, MethodAvailability.IN_BANK), r -> 0);
		assertEquals(3, cards.size());
		assertNull(cards.get(0).alternate);
		assertSame(tablet, cards.get(1).first);
		assertSame(spell, cards.get(1).alternate);
		assertEquals("Varrock teleport to GE", cards.get(1).label);
		assertSame(original.get(2), cards.get(2).first);
	}

	@Test
	public void ownershipAndPriorityDifferencesKeepSeparateCards()
	{
		RouteOption spell = direct(SPELL), tablet = direct(TABLET);
		var routes = List.of(spell, tablet);
		assertEquals(2, RouteCardGroup.of(routes, Map.of(SPELL, MethodAvailability.MISSING_LEVEL,
			TABLET, MethodAvailability.MISSING_ITEM), r -> 0).size());
		assertEquals(2, RouteCardGroup.of(routes, Map.of(), r -> r == tablet ? -5 : 0).size());
		tablet.markOncePacked();
		assertEquals(2, groups(spell, tablet).size());
		spell = direct(SPELL);
		spell.markUsableNow();
		assertEquals(2, groups(spell, direct(TABLET)).size());
	}

	@Test
	public void differentItineraryDurationWaitOrPickupKeepsItsOwnCard()
	{
		RouteOption spell = direct(SPELL);
		List<PathStep> differentWalk = List.of(PATH.get(0), PATH.get(1), new PathStep(GE + 2, false, 9, true, null));
		List<PathStep> waited = List.of(PATH.get(0), new PathStep(GE, false, 8, false, null, 1), PATH.get(2));
		assertEquals(2, groups(spell, trip(TABLET, differentWalk, 4, Set.of())).size());
		assertEquals(2, groups(spell, trip(TABLET, waited, 4, Set.of())).size());
		assertEquals(2, groups(spell, trip(TABLET, PATH, 9, Set.of())).size());
		assertEquals(2, groups(spell, trip(TABLET, PATH, 4, Set.of(TABLET))).size());
	}

	@Test
	public void separateMethodRowInstancesStillDescribeTheSameJourney()
	{
		var builder = new Transport.TransportBuilder().type(TELEPORTATION_SPELL).displayInfo(SPELL.getDisplayInfo()).destination(GE);
		Transport ownedRow = builder.build(), planningRow = builder.build();
		assertNotSame(ownedRow, planningRow);
		var owned = trip(SPELL, List.of(PATH.get(0), new PathStep(GE, false, 8, false, ownedRow), PATH.get(2)), 4, Set.of());
		var planning = trip(SPELL, List.of(PATH.get(0), new PathStep(GE, false, 8, false, planningRow), PATH.get(2)), 4, Set.of());
		assertTrue(owned.sameJourney(planning));
		assertEquals(1, groups(owned, direct(TABLET)).size());
	}

	@Test
	public void matchingCoordinatesAloneNeverGroupUnrelatedMethodsOrAnotherLanding()
	{
		RouteOption tablet = direct(TABLET);
		assertEquals(2, groups(direct(NEXUS), tablet).size());
		assertEquals(2, groups(direct(new TeleportMethod(TELEPORTATION_SPELL, "Varrock Teleport: GE", GE + 1)), tablet).size());
		assertEquals(2, groups(direct(new TeleportMethod(TELEPORTATION_SPELL, "Lumbridge Home Teleport", GE)),
			direct(new TeleportMethod(TELEPORTATION_ITEM, "Lumbridge tablet", GE))).size());
	}
}
