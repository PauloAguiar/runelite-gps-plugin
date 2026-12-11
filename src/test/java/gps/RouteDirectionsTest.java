package gps;

import net.runelite.api.Client;
import org.junit.Assert;
import org.junit.Test;
import gps.transport.TransportType;
import gps.transport.Transport;
import gps.pathfinder.PathStep;
import gps.pathfinder.PathfinderConfig;
import java.util.List;
import java.util.Set;
import static org.mockito.Mockito.*;

public class RouteDirectionsTest
{
	private static String fairy(String displayInfo)
	{
		return RouteDirections.methodText(new TeleportMethod(TransportType.FAIRY_RING, displayInfo, 0));
	}

	@Test
	public void fairyRingCodesAreCompacted()
	{
		Assert.assertEquals("🍄 Fairy ring to AIQ", fairy("A I Q"));
	}

	@Test
	public void chainedFairyRingHopsBecomeAnArrowSequence()
	{
		Assert.assertEquals("🍄 Fairy ring to AIR → DLR → DJQ → AJS",
			fairy("A I R - D L R - D J Q - A J S"));
	}

	@Test
	public void namedFairyRingDestinationsAreTitleCased()
	{
		Assert.assertEquals("🍄 Fairy ring to Zanaris", fairy("ZANARIS"));
	}

	@Test
	public void methodGuidanceFollowsOnlyTheActualTransportOnEachLeg()
	{
		var plugin = mock(ShortestPathPlugin.class);
		when(plugin.getPathfinderConfig()).thenReturn(mock(PathfinderConfig.class));
		int start = WorldPointUtil.packWorldPoint(2368, 3486, 0);
		int end = WorldPointUtil.packWorldPoint(2357, 3641, 0);
		var north = new Transport.TransportBuilder().type(TransportType.BOAT).origin(start).destination(end)
			.displayInfo("Piscatoris Fishing Colony").note("Wear the activated ring and charm Kathy.").build();
		var south = new Transport.TransportBuilder().type(TransportType.BOAT).origin(end).destination(start)
			.displayInfo("West of Gnome Stronghold").build();
		var route = new RouteOption(List.of(new PathStep(start, false, 0), new PathStep(end, false, 10, false, north),
			new PathStep(start, false, 20, false, south)), List.of(north.method(), south.method()), List.of(1, 2),
			List.of(10, 10), 20, 20, true, Set.of(), List.of(0, 0), 0);
		var steps = RouteDirections.build(plugin, route);
		Assert.assertEquals(List.of(north.getNote()), steps.get(0).getDetails());
		Assert.assertTrue(steps.get(1).getDetails().isEmpty());
	}

	@Test
	public void anExistingSpellbookSwapCalloutIsShownOnlyOnce()
	{
		var plugin = mock(ShortestPathPlugin.class);
		when(plugin.getClient()).thenReturn(mock(Client.class));
		when(plugin.getPathfinderConfig()).thenReturn(mock(PathfinderConfig.class));
		var spell = new Transport.TransportBuilder().type(TransportType.TELEPORTATION_SPELL).destination(3200)
			.displayInfo("Varrock Teleport").note("Spellbook Swap first").build();
		var route = new RouteOption(List.of(new PathStep(1000, false, 0), new PathStep(3200, false, 10, false, spell)),
			List.of(spell.method()), List.of(1), List.of(10), 10, 10, true, Set.of(), List.of(0), 0);
		Assert.assertEquals(List.of(spell.getNote()), RouteDirections.build(plugin, route).get(0).getDetails());
	}

	@Test
	public void otherMethodsKeepUseWording()
	{
		Assert.assertEquals("Use Varrock Teleport",
			RouteDirections.methodText(new TeleportMethod(
				TransportType.TELEPORTATION_SPELL, "Varrock Teleport", 0)));
	}
}
