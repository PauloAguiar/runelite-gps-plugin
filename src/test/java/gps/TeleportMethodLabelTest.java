package gps;

import gps.pathfinder.PathStep;
import gps.transport.Transport;
import gps.transport.TransportType;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.*;

/**
 * Issue #19: the mounted Xeric's talisman shares the jewellery-box transport TYPE, and labels
 * were per type — a Xeric's route read "Jewellery box to 2: Glade". Mounted items now name
 * their furniture; the box itself is unchanged; identity (exclusions) ignores the mount.
 */
public class TeleportMethodLabelTest
{
	private static Transport box(String objectInfo, String displayInfo)
	{
		return new Transport.TransportBuilder()
			.origin(WorldPointUtil.packWorldPoint(1886, 5760, 0))
			.destination(WorldPointUtil.packWorldPoint(1752, 3566, 0))
			.type(TransportType.TELEPORTATION_BOX)
			.objectInfo(objectInfo)
			.displayInfo(displayInfo)
			.build();
	}

	@Test
	public void mountedXericsNamesItsFurniture()
	{
		TeleportMethod xerics = TeleportMethod.fromTransport(box("Glade Xeric's Talisman 33412", "2: Glade"));
		assertEquals("Xeric's talisman to 2: Glade", xerics.routeLabel());
		assertEquals("Xeric's talisman: 2: Glade", xerics.label());
	}

	@Test
	public void jewelleryBoxStaysJewelleryBox()
	{
		TeleportMethod box = TeleportMethod.fromTransport(box("Teleport-menu Jewellery Box 29156", "Edgeville"));
		assertEquals("Jewellery box to Edgeville", box.routeLabel());
		assertEquals("Edgeville", box.label());
	}

	@Test
	public void charterNamesItself()
	{
		Transport charter = new Transport.TransportBuilder()
			.origin(WorldPointUtil.packWorldPoint(1743, 3136, 0))
			.destination(WorldPointUtil.packWorldPoint(3038, 3192, 0))
			.type(TransportType.CHARTER_SHIP)
			.objectInfo("Charter Trader Crewmember 1330")
			.displayInfo("Port Sarim")
			.build();
		TeleportMethod method = TeleportMethod.fromTransport(charter);
		assertEquals("Charter: Port Sarim", method.label());
		assertEquals("Charter ship to Port Sarim", method.routeLabel());
	}

	@Test
	public void sailingCardsAndTooltipsNameBothPortsWhileDirectionsKeepTheSeparateSteps()
	{
		String data = "Sailing: Wintumber Island → Lledrith Island";
		var method = new TeleportMethod(TransportType.SAILING, data, 2);
		String displayed = "Sailing: Wintumber Island to Lledrith Island";
		assertEquals(displayed, method.routeLabel());
		assertTrue(PanelWidgets.methodTooltip(method, 0).contains(displayed));
		assertEquals(data, method.getDisplayInfo());

		var path = List.of(new PathStep(1, false, 0), new PathStep(2, false, 644));
		var route = new RouteOption(path, List.of(method), List.of(1), List.of(322), 644, 644, true, Set.of(), List.of(0), 0);
		var plugin = mock(ShortestPathPlugin.class);
		when(plugin.routeReachesTarget(route)).thenReturn(true);
		var steps = RouteDirections.build(plugin, route);
		assertEquals("⛵ Embark at Wintumber Island", steps.get(0).getText());
		assertEquals("Sail to Lledrith Island", steps.get(1).getText());
	}

	@Test
	public void mountIsMetadataNotIdentity()
	{
		TeleportMethod a = TeleportMethod.fromTransport(box("Glade Xeric's Talisman 33412", "2: Glade"));
		TeleportMethod b = new TeleportMethod(TransportType.TELEPORTATION_BOX, "2: Glade",
			WorldPointUtil.packWorldPoint(1752, 3566, 0));
		assertTrue("a persisted exclusion built without object info must still match", a.equals(b));
		assertEquals(a.hashCode(), b.hashCode());
	}
}
