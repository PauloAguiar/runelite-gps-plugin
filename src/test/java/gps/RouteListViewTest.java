package gps;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.*;

/**
 * Panel series P4: the route list's text rules, out of the panel class. A duration reads as
 * seconds under a minute and minutes plus seconds above; the busy note switches to "longer
 * routes" once the found routes span more than three times the cheapest (so the good ones are
 * in); an empty list is never in that state.
 */
public class RouteListViewTest
{
	private static RouteOption costing(int cost)
	{
		return new RouteOption(List.of(), List.of(), List.of(), List.of(), cost, cost, true, Set.of(), List.of(), 0);
	}

	@Test
	public void durationsReadAsSecondsThenMinutes()
	{
		assertEquals("0s", RouteDirections.formatDuration(0));
		assertEquals("59s", RouteDirections.formatDuration(59));
		assertEquals("1m 0s", RouteDirections.formatDuration(60));
		assertEquals("2m 5s", RouteDirections.formatDuration(125));
	}

	@Test
	public void onlyThePreparedEstimateSaysOncePackedEvenWhenItIsSelected() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			RouteOption actual = costing(16);
			actual.markUsableNow();
			RouteOption prepared = costing(10);
			prepared.markOncePacked();
			RouteListView view = new RouteListView(plugin, (parent, method) -> { });
			view.show(List.of(actual, prepared), prepared, false, true, Map.of());
			List<String> labels = new ArrayList<>();
			collectLabels(view, labels);
			assertTrue(labels.contains("Usable now"));
			assertTrue(labels.contains("5s"));
			assertTrue(labels.contains("3s once packed"));
			assertFalse(labels.contains("3s"));
		});
	}

	@Test
	public void prospectiveHostIsConditionalEvenWhenItIsFirstOrALaterAlternative() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_WITH_BANK);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
			var entry = new TeleportMethod(gps.transport.TransportType.TELEPORTATION_PORTAL, HostedHouse.ENTER, HostedHouse.LANDING);
			var house = new RouteOption(List.of(), List.of(entry), List.of(), List.of(), 10, 10, true, Set.of(), List.of(0), 0);
			assertTrue(house.needsHost());
			var direct = costing(20);
			direct.markUsableNow();
			assertSame(direct, RouteOption.fastestUsable(List.of(house, direct), r -> true));
			for (List<RouteOption> routes : List.of(List.of(house, direct), List.of(direct, house))) {
				var view = new RouteListView(plugin, (parent, method) -> { });
				view.show(routes, house, false, true, Map.of());
				List<String> labels = new ArrayList<>();
				collectLabels(view, labels);
				assertTrue(labels.contains("Needs host"));
				assertEquals(routes.get(0) == direct, labels.contains("Usable now"));
			}
		});
	}

	private static void collectLabels(Container container, List<String> labels)
	{
		for (Component child : container.getComponents())
		{
			if (child instanceof JLabel) labels.add(((JLabel) child).getText());
			if (child instanceof Container) collectLabels((Container) child, labels);
		}
	}

	@Test
	public void theBusyNoteSaysLongerRoutesOnceTheSpreadPassesTheMultiple()
	{
		assertFalse(RouteListView.searchingLongerRoutes(List.of()));
		assertFalse(RouteListView.searchingLongerRoutes(List.of(costing(100))));
		assertFalse("three times exactly is not past the multiple",
			RouteListView.searchingLongerRoutes(List.of(costing(100), costing(300))));
		assertTrue(RouteListView.searchingLongerRoutes(List.of(costing(100), costing(200), costing(301))));
	}
}
