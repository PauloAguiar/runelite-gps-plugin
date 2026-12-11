package gps;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

/** Tests the distinction between physical ETA and the score used to rank routes. */
public class RouteEtaTest
{
	private static RouteOption route(int totalCost, int rawCost, boolean viaBank)
	{
		TeleportMethod method = new TeleportMethod(
			gps.transport.TransportType.TELEPORTATION_ITEM, "Test", 1);
		return new RouteOption(java.util.List.of(), java.util.List.of(method), java.util.List.of(),
			java.util.List.of(), totalCost, rawCost, true,
			viaBank ? java.util.Set.of(method) : java.util.Set.of(), java.util.List.of(), 0);
	}

	@Test
	public void elapsedTimeDoesNotChangeWithRankingPreferences()
	{
		assertEquals(26, route(114, 84, true).etaSeconds());
		assertEquals(26, route(0, 84, true).etaSeconds());
		assertEquals(32, route(104, 104, false).etaSeconds());
	}

}
