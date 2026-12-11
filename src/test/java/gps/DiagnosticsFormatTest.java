package gps;

import gps.transport.TransportType;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.*;
import net.runelite.api.Client;

/**
 * The diagnostics classes' pure formatting (issue text and debug JSON), out of the plugin class:
 * a packed point as "x, y, plane" or "(none)", a route's methods as "A + B" or "walk", a packed
 * point as a JSON object or null for undefined.
 */
public class DiagnosticsFormatTest
{
	private static RouteOption route(TeleportMethod... methods)
	{
		return new RouteOption(List.of(), List.of(methods), List.of(), List.of(), 10, 10, true, Set.of(), List.of(), 0);
	}

	@Test
	public void pointText()
	{
		assertEquals("(none)", IssueReport.pointText(WorldPointUtil.UNDEFINED));
		assertEquals("3200, 3201, 1", IssueReport.pointText(WorldPointUtil.packWorldPoint(3200, 3201, 1)));
	}

	@Test
	public void methodSummary()
	{
		assertEquals("walk", IssueReport.methodSummary(route()));
		TeleportMethod glory = new TeleportMethod(TransportType.TELEPORTATION_ITEM,
			"Amulet of glory: Al Kharid", WorldPointUtil.packWorldPoint(3087, 3496, 0));
		TeleportMethod fairy = new TeleportMethod(TransportType.FAIRY_RING,
			"BKR", WorldPointUtil.packWorldPoint(3469, 3431, 0));
		assertEquals(glory.routeLabel() + " + " + fairy.routeLabel(), IssueReport.methodSummary(route(glory, fairy)));
	}

	@Test
	public void assembledReportKeepsAccountContextAndLimitsTheRouteList()
	{
		ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
		RouteSession session = new RouteSession();
		session.begin(WorldPointUtil.UNDEFINED, Set.of(WorldPointUtil.packWorldPoint(3200, 3201, 1)));
		session.stream(List.of(route()));
		when(plugin.panelRoutes()).thenReturn(java.util.Collections.nCopies(13, route()));
		when(plugin.session()).thenReturn(session);
		when(plugin.getGpsConfig()).thenReturn(new ShortestPathConfig() { });
		when(plugin.getClient()).thenReturn(mock(Client.class));
		when(plugin.pohDetection()).thenReturn(new PohDetectionService(null, null, null, null, null, null, null, null));
		when(plugin.isBankContentsKnown()).thenReturn(true);
		when(plugin.isBankRestored()).thenReturn(true);
		TeleportMethod fairy = new TeleportMethod(TransportType.FAIRY_RING, "BKR", 1);
		when(plugin.teleportCatalog()).thenReturn(List.of(fairy));
		when(plugin.unavailableMethods()).thenReturn(Map.of(fairy, MethodAvailability.MISSING_ITEM));
		when(plugin.getUserExclusions()).thenReturn(Set.of(fairy));

		String body = new IssueReport(plugin).body();
		assertTrue(body, body.startsWith("*Auto-captured context — please keep:*\n- GPS "));
		assertTrue(body, body.contains("\n- Start: (none)\n- Target(s): 3200, 3201, 1\n"));
		assertTrue(body, body.contains("\n- Methods: 0 usable of 1 · 1 missing item\n- Excluded by user: " + fairy.routeLabel() + "\n"));
		assertTrue(body, body.contains("- Bank contents known: true (restored from previous session)\n- House scanned: false\n"));
		assertTrue(body, body.contains("- Routes (13):\n  0. 10 · walk\n"));
		assertTrue(body, body.contains("  11. 10 · walk\n  … 1 more\n\nFor a full reproduction,"));
	}

	@Test
	public void packedPointJson()
	{
		assertNull(DebugSnapshot.packedPointJson(WorldPointUtil.UNDEFINED));
		int packed = WorldPointUtil.packWorldPoint(3200, 3201, 1);
		Map<String, Object> json = DebugSnapshot.packedPointJson(packed);
		assertEquals(packed, json.get("packed"));
		assertEquals(3200, json.get("x"));
		assertEquals(3201, json.get("y"));
		assertEquals(1, json.get("plane"));
		assertEquals("key order is what the dashboard reads", List.of("packed", "x", "y", "plane"), List.copyOf(json.keySet()));
	}
}
