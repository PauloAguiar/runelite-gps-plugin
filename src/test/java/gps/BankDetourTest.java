package gps;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The destination a nearest-bank trip replaced (a player suggestion): resumed once the bank trip
 * completes, only when the bank click replaced an active destination, and forgotten by any other
 * change of destination, so a resume never surprises.
 */
public class BankDetourTest
{
	private static final Set<Integer> VARROCK = Set.of(WorldPointUtil.packWorldPoint(3213, 3424, 0));
	private static final Set<Integer> BANKS = Set.of(
		WorldPointUtil.packWorldPoint(3185, 3436, 0), WorldPointUtil.packWorldPoint(3253, 3420, 0));

	@Test
	public void nearestBankUsesTheReachedBoothAndNamesItsOnwardStop()
	{
		assertEquals("Al Kharid Bank", Destinations.bankName(WorldPointUtil.packWorldPoint(3269, 3161, 0)));
		assertEquals("Bank near Grand Exchange", Destinations.bankName(WorldPointUtil.packWorldPoint(3162, 3489, 0)));
		assertEquals("Al Kharid Bank, then Varrock", BankDetour.headerLine("nearest bank", "Al Kharid Bank",
			BankDetour.Route.of(VARROCK, "search", "Varrock", WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED), false));
	}

	@Test
	public void aBankTripResumesTheDestinationItReplaced()
	{
		BankDetour detour = new BankDetour();
		detour.begin(detour.replacing(BankDetour.Route.of(VARROCK, "map pin", null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED)));
		assertTrue(detour.isActive());

		BankDetour.Route resumed = detour.complete();
		assertNotNull(resumed);
		assertEquals(VARROCK, resumed.targets);
		assertEquals("map pin", resumed.source);
		assertFalse(detour.isActive());
		assertNull("a completed trip resumes once", detour.complete());
	}

	@Test
	public void aBankTripWithNothingActiveResumesNothing()
	{
		assertNull("no destination, no route", BankDetour.Route.of(Set.of(), null, null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED));
		BankDetour detour = new BankDetour();
		detour.begin(detour.replacing(null));
		assertTrue(detour.isActive());
		assertNull(detour.complete());
	}

	@Test
	public void anyOtherDestinationChangeForgetsTheRoute()
	{
		BankDetour detour = new BankDetour();
		detour.begin(detour.replacing(BankDetour.Route.of(VARROCK, "search", null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED)));
		// A new pin, a clear, another plugin's target: the trip was replaced, not completed.
		detour.cancel();
		assertFalse(detour.isActive());
		assertNull(detour.complete());
	}

	@Test
	public void aSecondBankClickKeepsTheOriginalRoute()
	{
		BankDetour detour = new BankDetour();
		detour.begin(detour.replacing(BankDetour.Route.of(VARROCK, "map pin", null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED)));

		// "And back" pressed during the one-way trip: what it replaces is the bank trip itself,
		// so the route kept is still the original. The plugin's target setter forgets the trip
		// between the two calls, exactly as here.
		BankDetour.Route kept = detour.replacing(BankDetour.Route.of(BANKS, "nearest bank", null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED));
		detour.cancel();
		detour.begin(kept);
		assertEquals(VARROCK, detour.complete().targets);
	}

	@Test
	public void aRouteCopiesItsTargetsAndKeepsItsShape()
	{
		Set<Integer> live = new HashSet<>(VARROCK);
		int pin = WorldPointUtil.packWorldPoint(3212, 3423, 0);
		BankDetour.Route route = BankDetour.Route.of(live, "search", null, pin - 1, false, pin);
		live.clear();
		assertEquals(VARROCK, route.targets);
		assertEquals(pin - 1, route.returnTile);
		assertEquals(pin, route.marker);
	}

	@Test
	public void pendingIsTheRouteThatWillResume()
	{
		BankDetour detour = new BankDetour();
		assertNull(detour.pending());
		detour.begin(detour.replacing(BankDetour.Route.of(VARROCK, "map pin", null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED)));
		assertEquals(VARROCK, detour.pending().targets);
		detour.cancel();
		assertNull(detour.pending());
		detour.begin(detour.replacing(null));
		assertNull("a trip with nothing to resume is not a detour", detour.pending());
	}

	@Test
	public void theHeaderLineSaysWhatResumesDuringATrip()
	{
		BankDetour.Route pin = BankDetour.Route.of(VARROCK, "map pin", null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED);
		assertEquals("Destination set by map pin", BankDetour.headerLine("map pin", null, null, false));
		assertEquals("Bank stop, then the route set by map pin", BankDetour.headerLine("nearest bank", null, pin, false));
		assertEquals("Bank and back, then the route set by map pin",
			BankDetour.headerLine("nearest bank (and back)", null, pin, true));
		assertEquals("Bank stop, then your route",
			BankDetour.headerLine("nearest bank", null, BankDetour.Route.of(VARROCK, null, null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED), false));
		assertEquals("a trip that resumes nothing reads as an ordinary destination",
			"Destination set by nearest bank", BankDetour.headerLine("nearest bank", null, null, false));
		assertNull(BankDetour.headerLine(null, null, null, false));
	}

	@Test
	public void aBankClickAddsAStopWhenARouteWouldResume()
	{
		BankDetour detour = new BankDetour();
		assertFalse("nothing set: a plain trip to the bank", detour.wouldResume(false));
		assertTrue("a route under way resumes after the bank", detour.wouldResume(true));
		detour.begin(detour.replacing(BankDetour.Route.of(VARROCK, "map pin", null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED)));
		assertTrue("during a trip that saved a route, another bank click still adds a stop", detour.wouldResume(true));
		detour.cancel();
		detour.begin(detour.replacing(null));
		assertFalse("a trip that replaced nothing: the bank trip itself is the destination", detour.wouldResume(true));
	}
}
