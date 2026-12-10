package gps;

import gps.RouteIcons.Glyph;

import com.google.common.collect.ImmutableListMultimap;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.event.ActionEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.ui.ColorScheme;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Panel series P2: the configuration sections' header chips, out of the panel class. The
 * seconds chip reads in the route cards' sign convention (a preference of +15 s ranks as if
 * 15 s cheaper, shown as a green minus); the balloon and spirit-tree chips summarise the
 * section state in a word. The sections' controls are built from the config items they bind
 * (label = the item's name, tooltip = its description), so the keys they name must exist.
 */
public class ConfigSectionsViewTest
{
	@Test
	public void theBiasChipUsesTheCardsSignConvention()
	{
		assertEquals("neutral", ConfigSectionsView.biasChip(0));
		assertEquals("−15s", ConfigSectionsView.biasChip(15));
		assertEquals("+15s", ConfigSectionsView.biasChip(-15));
		assertEquals(ColorScheme.LIGHT_GRAY_COLOR, ConfigSectionsView.biasColor(0));
		assertEquals(ColorScheme.PROGRESS_COMPLETE_COLOR, ConfigSectionsView.biasColor(15));
		assertEquals(ColorScheme.PROGRESS_INPROGRESS_COLOR, ConfigSectionsView.biasColor(-15));
	}

	@Test
	public void theSpiritTreeChipSaysAllOnNoneOrTheCount()
	{
		assertEquals("all", ConfigSectionsView.spiritTreeState(false, true, 3));
		assertEquals("on", ConfigSectionsView.spiritTreeState(true, false, 0));
		assertEquals("none", ConfigSectionsView.spiritTreeState(true, true, 0));
		assertEquals("2 planted", ConfigSectionsView.spiritTreeState(true, true, 2));
	}

	@Test
	public void everyKeyTheSectionsBindIsAHiddenConfigItemWithLabelAndTooltip() throws Exception
	{
		// The sections name their items by key string, so a typo would only surface when a player
		// expands the section: scan the source for every bound key and resolve each one.
		String source = new String(Files.readAllBytes(Paths.get("src/main/java/gps/ConfigSectionsView.java")),
			StandardCharsets.UTF_8);
		Matcher keys = Pattern.compile("(?:toggle|spinner|item)\\(\"(\\w+)\"").matcher(source);
		Set<String> bound = new TreeSet<>();
		while (keys.find())
		{
			bound.add(keys.group(1));
		}
		for (PohMount mount : PohMount.values()) bound.add(mount.key);
		assertTrue("the sections bind " + bound.size() + " keys; expected the house, bank, balloon, sailing and tree items",
			bound.size() >= 20);
		for (String key : bound)
		{
			ConfigItem item = TestConfigKeys.item(key);
			assertNotNull(key + " is not a config item", item);
			assertEquals(key, item.keyName());
			assertTrue(key + " shows in the panel, so it stays hidden from RuneLite's config panel", item.hidden());
			assertFalse(key + " needs a name: it is the checkbox label", item.name().isEmpty());
			assertFalse(key + " needs a description: it is the tooltip", item.description().isEmpty());
		}
	}

	@Test
	public void theConfigNamesAreThePanelLabels()
	{
		assertEquals("Use my house for routes", TestConfigKeys.item("usePoh").name());
		assertEquals("Warn below", TestConfigKeys.item("balloonLogWarningThreshold").name());
		assertEquals("Keep sailing while at the helm", TestConfigKeys.item("sailingKeepSailing").name());
	}

	@Test
	public void firstScanAndRescanRemainReachableWhileManualSettingsStayFolded() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			ShortestPathPlugin plugin = housePlugin();
			ConfigSectionsView view = openedHouse(plugin);
			JPanel house = view.sections().get(0);
			String preview = TestConfigKeys.item("pohSmartDetect").name();
			assertNotNull(label(house, "Rimmington"));
			assertNull(button(house, preview));
			assertNull(button(house, "Ornate"));
			JLabel tierHeader = label(house, "Jewellery box");
			assertNotNull(tierHeader.getIcon());
			assertNotNull(label(tierHeader.getParent(), "Unknown"));
			assertNotNull(label(house, "House not scanned yet"));
			assertNotNull(label(house, "exit portal"));
			assertNull(label(house, "Portal nexus"));
			AbstractButton scan = button(house, "Scan my house");
			assertEquals(Glyph.HOUSE.icon, scan.getIcon());
			scan.doClick(0);
			verify(plugin).rescanPoh();

			when(plugin.isPohRescanPending()).thenReturn(true);
			AbstractButton pending = button(view.sections().get(0), "Scanning house");
			assertNotNull(pending);
			assertFalse("An in-progress scan cannot be requested twice", pending.isEnabled());
			pending.doClick(0);
			verify(plugin).rescanPoh();
			when(plugin.isPohRescanPending()).thenReturn(false);

			press(label(house, "Route settings").getParent());
			assertNotNull(button(view.sections().get(0), preview));
			when(plugin.hasConfirmedHouse()).thenReturn(true);
			when(plugin.isPohScanned()).thenReturn(true);
			house = view.sections().get(0);
			assertNotNull("Automatic rescans can be toggled after the first confirmation", button(house, preview));
			AbstractButton repeat = button(house, "Scan my house");
			assertTrue(repeat instanceof JButton);
			assertEquals(Glyph.HOUSE.icon, repeat.getIcon());
			press(label(house, "Jewellery box").getParent());
			ShortestPathConfig houseOff = mock(ShortestPathConfig.class);
			when(plugin.getGpsConfig()).thenReturn(houseOff);
			house = view.sections().get(0);
			assertFalse(button(house, TestConfigKeys.item("useTeleportationPortalsPoh").name()).isEnabled());
			assertTrue(button(house, "None").isSelected());
			for (JewelleryBoxTier value : JewelleryBoxTier.values()) assertFalse(button(house, value.toString()).isEnabled());
			assertFalse("Disabling house routes also disables scanning", button(house, "Scan my house").isEnabled());
			assertFalse(label(house, "Rimmington").isEnabled());
			assertTrue(button(house, "Use my house for routes").isEnabled());
			press(label(house, "Jewellery box").getParent());
			button(house, "Scan my house").doClick(0);
			verify(plugin).rescanPoh();
			when(plugin.getGpsConfig()).thenReturn(new ShortestPathConfig() { });
			house = view.sections().get(0);
			assertTrue("Disabled section clicks preserve its open state", button(house, "None").isSelected());
			assertTrue(button(house, "Scan my house").isEnabled());
		});
	}

	@Test
	public void jewelleryRowSeparatesObservedTiersFromChoicesForThisCharacter() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			ShortestPathPlugin plugin = housePlugin();
			String key = "pohJewelleryBoxTier";
			when(plugin.configValue(key, JewelleryBoxTier.class)).thenReturn(JewelleryBoxTier.ORNATE);
			ConfigSectionsView view = openedHouse(plugin);
			Container heading = label(view.sections().get(0), "Jewellery box").getParent();
			assertNotNull("A profile default is not a confirmed tier", label(heading, "Unknown"));
			press(heading);
			JPanel house = view.sections().get(0);
			for (JewelleryBoxTier tier : JewelleryBoxTier.values()) assertFalse(button(house, tier.toString()).isSelected());
			button(house, "None").doClick(0);
			verify(plugin).setPanelConfig(key, JewelleryBoxTier.NONE);

			var profiles = mock(ConfigManager.class);
			when(profiles.getRSProfileConfiguration(eq("gps"), anyString())).thenReturn("FANCY");
			var service = new PohDetectionService(null, null, null, null, profiles, "gps", null, Map::of);
			service.restore();
			when(plugin.pohDetection()).thenReturn(service);
			house = view.sections().get(0);
			assertNotNull(label(label(house, "Jewellery box").getParent(), "Seen<br>Fancy"));
			assertFalse(button(house, "Fancy").isSelected());

			when(plugin.houseFurnitureEdits()).thenReturn(List.of("Jewellery box"));
			when(plugin.configValue(key, JewelleryBoxTier.class)).thenReturn(JewelleryBoxTier.NONE);
			house = view.sections().get(0);
			assertNotNull(label(label(house, "Jewellery box").getParent(), "None"));
			assertTrue(button(house, "None").isSelected());
		});
	}

	@Test
	public void mountedTeleportControlsAndJewelleryBoxHandleANarrowSidebar() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			ShortestPathPlugin plugin = housePlugin();
			when(plugin.hasConfirmedHouse()).thenReturn(true);
			when(plugin.configValue("pohJewelleryBoxTier", JewelleryBoxTier.class)).thenReturn(JewelleryBoxTier.ORNATE);
			ConfigSectionsView view = openedHouse(plugin);
			JPanel house = view.sections().get(0);
			String glory = TestConfigKeys.item(PohMount.GLORY.key).name();
			assertNull(button(house, glory));
			press(label(house, "Route settings").getParent());
			house = view.sections().get(0);
			assertNull(button(house, "Ornate"));
			Container jewellery = label(house, "Jewellery box").getParent();
			assertNotNull(label(jewellery, "Ornate"));
			press(jewellery);
			house = view.sections().get(0);
			Container mounts = label(house, "Mounted teleports").getParent();
			assertNotNull(label(mounts, "0/4"));
			assertNull(button(house, glory));
			AbstractButton ornate = button(house, "Ornate");
			assertTrue(ornate.isSelected());
			verify(plugin, never()).setPanelConfig(eq("pohJewelleryBoxTier"), any());
			Container tiers = ornate.getParent();
			tiers.setSize(177, tiers.getPreferredSize().height);
			tiers.doLayout();
			for (JewelleryBoxTier value : JewelleryBoxTier.values())
			{
				AbstractButton choice = button(tiers, value.toString());
				assertTrue(choice instanceof JToggleButton);
				int available = choice.getWidth() - choice.getInsets().left - choice.getInsets().right;
				assertTrue(value + " only fits " + available + " pixels",
					available >= choice.getFontMetrics(choice.getFont()).stringWidth(choice.getText()));
				assertTrue(choice.isFocusable() && choice.isFocusPainted());
				assertTrue(choice.getAccessibleContext().getAccessibleName().contains(value.toString()));
				for (String key : List.of("pressed SPACE", "released SPACE"))
				{
					var action = choice.getActionMap().get(choice.getInputMap().get(KeyStroke.getKeyStroke(key)));
					assertNotNull(key, action);
					action.actionPerformed(new ActionEvent(choice, ActionEvent.ACTION_PERFORMED, key));
				}
				verify(plugin).setPanelConfig("pohJewelleryBoxTier", value);
				for (Component component : tiers.getComponents())
				{
					assertEquals(component == choice, ((AbstractButton) component).isSelected());
				}
			}
			press(mounts);
			house = view.sections().get(0);
			for (PohMount mount : PohMount.values())
			{
				AbstractButton toggle = button(house, TestConfigKeys.item(mount.key).name());
				assertTrue(mount.key, toggle instanceof JCheckBox && toggle.isEnabled());
				toggle.doClick(0);
				verify(plugin).setPanelConfig(mount.key, true);
			}
			when(plugin.configValue(PohMount.GLORY.key, Boolean.class)).thenReturn(true);
			house = view.sections().get(0);
			assertNotNull(label(label(house, "Mounted teleports").getParent(), "1/4"));
			view.collapse();
			press(view.sections().get(0).getComponent(0));
			assertNull(button(view.sections().get(0), glory));
			press(label(view.sections().get(0), "Route settings").getParent());
			assertNull("Reopening the panel resets nested disclosure state", button(view.sections().get(0), glory));
		});
	}

	private static ShortestPathPlugin housePlugin()
	{
		ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
		when(plugin.getGpsConfig()).thenReturn(new ShortestPathConfig() { });
		when(plugin.getHouseLocationName()).thenReturn("Rimmington");
		when(plugin.configValue("pohJewelleryBoxTier", JewelleryBoxTier.class)).thenReturn(JewelleryBoxTier.NONE);
		when(plugin.nexusDestinations()).thenReturn(null);
		when(plugin.detectedFurnitureGroups()).thenReturn(ImmutableListMultimap.of());
		when(plugin.configItem(anyString())).thenAnswer(call -> TestConfigKeys.item(call.getArgument(0)));
		return plugin;
	}

	private static ConfigSectionsView openedHouse(ShortestPathPlugin plugin)
	{
		ConfigSectionsView view = new ConfigSectionsView(plugin, () -> { }, () -> { });
		press(view.sections().get(0).getComponent(0));
		return view;
	}

	@Test
	public void aVisitShowsOnlyTheRelevantScanAndProtectsPersonalSettings() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var plugin = housePlugin();
			var visit = new HostedHouseVisit();
			when(plugin.hostedHouseVisit()).thenReturn(visit);
			var view = openedHouse(plugin);
			assertNotNull(button(view.sections().get(0), "Scan my house"));
			visit.locate(true, false, false, 10);
			var pending = view.sections().get(0);
			assertNull(button(pending, "Scan my house"));
			assertNotNull(button(pending, "Host house"));
			visit.locate(true, true, false, 11);
			var guest = view.sections().get(0);
			assertNull(button(guest, "Scan my house"));
			assertNull(label(guest, "Rimmington"));
			button(guest, "Scan host house").doClick(0);
			verify(plugin).scanVisit(HostedHouseVisit.Kind.HOST, visit.generation());
			verify(plugin, never()).rescanPoh();
			visit.leave();
			assertNotNull(button(view.sections().get(0), "Scan my house"));
		});
	}

	@Test
	public void guestIdentificationWorksWithPersonalHouseRoutesOff() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var plugin = housePlugin();
			when(plugin.getGpsConfig()).thenReturn(mock(ShortestPathConfig.class));
			var visit = new HostedHouseVisit();
			when(plugin.hostedHouseVisit()).thenReturn(visit);
			var view = openedHouse(plugin);

			visit.locate(true, false, false, 4);
			var unknown = view.sections().get(0);
			assertFalse(button(unknown, "My house").isEnabled());
			assertTrue(button(unknown, "Host house").isEnabled());
			button(unknown, "Host house").doClick(0);
			verify(plugin).scanVisit(HostedHouseVisit.Kind.HOST, visit.generation());

			visit.choose(HostedHouseVisit.Kind.OWN);
			var personal = view.sections().get(0);
			assertFalse(button(personal, "Scan my house").isEnabled());
			assertTrue(button(personal, "Scan as a host visit").isEnabled());
			button(personal, "Scan as a host visit").doClick(0);
			verify(plugin).scanVisit(HostedHouseVisit.Kind.HOST, visit.generation());
		});
	}

	@Test
	public void guestScanAndNexusReflectOnlyTheCurrentVisitEvenWhenRoutingIsRestricted() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var plugin = housePlugin();
			var visit = new HostedHouseVisit();
			when(plugin.hostedHouseVisit()).thenReturn(visit);
			visit.locate(true, true, false, 4);
			visit.startScan();
			var furniture = new PohScanner.Detected(false, false, false, JewelleryBoxTier.BASIC, Set.of(2532), true, Set.of(PohMount.GLORY));
			for (int tick = 0; tick < PohDetectionService.RESCAN_STABLE_TICKS; tick++) visit.sample(furniture);
			when(plugin.detectedFurnitureGroups(furniture)).thenReturn(ImmutableListMultimap.of(
				"jewellery_box", "Basic jewellery box", "mounted_glory", "Mounted amulet of glory",
				"portal_chamber", "Varrock Portal", "portal_chamber", "Portal nexus"));
			when(plugin.nexusDestinations()).thenReturn(List.of("Personal destination"));
			var view = openedHouse(plugin);
			var guest = view.sections().get(0);
			assertNotNull(label(guest, "Guest routing unavailable here"));
			assertNull(button(guest, "Use this host for routes"));
			assertTrue(button(guest, "Scan host house").isEnabled());
			assertNull(button(guest, "Scan as my house"));
			assertNull(label(guest, "Personal destination"));
			assertNotNull(label(guest, "Open the host's nexus"));
			press(label(guest, "Host furniture").getParent());
			guest = view.sections().get(0);
			assertNotNull(label(guest, "Basic jewellery box"));
			assertNotNull(label(guest, "Mounted amulet of glory"));
			assertNotNull(label(guest, "Varrock Portal"));

			visit.currentEligible(true);
			visit.useThisHost(false);
			visit.menu(Set.of(12, 13), List.of());
			guest = view.sections().get(0);
			assertFalse(button(guest, "Use this host for routes").isSelected());
			button(guest, "Use this host for routes").doClick(0);
			verify(plugin).useCurrentHost(true, visit.generation());
			assertTrue(button(guest, "Scan host house").isEnabled());
			press(find(guest, JLabel.class, item -> "Portal nexus".equals(item.getText())).getParent());
			guest = view.sections().get(0);
			assertNotNull(label(guest, "2 installed"));
			assertNotNull(label(guest, "Open the host's nexus"));
			assertNull(label(guest, "No destinations installed."));
			visit.menu(Set.of(12, 13), List.of("Kourend Castle", "Falador"));
			assertNotNull(label(view.sections().get(0), "Kourend Castle, Falador"));
			visit.menu(Set.of(), List.of());
			assertNotNull(label(view.sections().get(0), "No destinations installed."));
		});
	}

	@Test
	public void houseListsStartClosedAndKeepInstalledAndMenuDestinationsSeparate() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			ShortestPathPlugin plugin = housePlugin();
			when(plugin.hasConfirmedHouse()).thenReturn(true);
			when(plugin.isPohScanned()).thenReturn(true);
			var furnitureIcons = ImmutableListMultimap.of("jewellery_box", "Ornate jewellery box", "portal_chamber", "Kharyrll Portal");
			when(plugin.detectedFurnitureGroups()).thenReturn(furnitureIcons);
			List<String> installed = List.of("Kourend Castle", "Lumbridge", "Marim", "Ape Atoll Dungeon", "Annakarl",
				"Varrock", "Falador", "Camelot", "Ardougne", "Arceuus Library", "Draynor Manor", "Waterbirth Island");
			when(plugin.nexusDestinations()).thenReturn(installed);
			when(plugin.nexusShortcut()).thenReturn("Falador");
			when(plugin.nexusMenuExtras()).thenReturn(List.of("Grand Exchange", "Seers' Village"));
			ConfigSectionsView view = openedHouse(plugin);
			JPanel house = view.sections().get(0);
			house.setSize(212, house.getPreferredSize().height);
			layoutTree(house);
			var useHouse = button(house, "Use my house for routes");
			int location = SwingUtilities.convertPoint(label(house, "Rimmington"), 0, 0, house).y;
			assertTrue(SwingUtilities.convertPoint(useHouse, 0, 0, house).y < location);
			int previous = SwingUtilities.convertPoint(button(house, "Scan my house"), 0, 0, house).y;
			assertTrue(location < previous);
			for (String title : List.of("Jewellery box", "Route settings", "Portal nexus", "Last house scan"))
			{
				JLabel heading = label(house, title);
				int y = SwingUtilities.convertPoint(heading, 0, 0, house).y;
				assertTrue(title + " must follow the previous house section", y > previous);
				previous = y;
			}
			assertNull("The default panel hides the full furniture list", label(house, "Kharyrll Portal"));
			assertNull(label(house, "Lumbridge"));
			assertNotNull("Show the actual shortcut with the list closed", label(house, "One-click: Falador"));
			assertNull(label(house, "Grand Exchange"));
			Container furniture = label(house, "Last house scan").getParent();
			assertNotNull(label(furniture, "2 found"));
			for (String name : furnitureIcons.values())
			{
				JLabel sprite = find(house, JLabel.class, l -> name.equals(l.getToolTipText()));
				assertNotNull(sprite);
				assertNotNull(sprite.getIcon());
				assertEquals(name, sprite.getAccessibleContext().getAccessibleName());
			}
			press(furniture);
			house = view.sections().get(0);
			assertNotNull(label(house, "Ornate jewellery box"));
			assertNotNull(label(house, "Kharyrll Portal"));
			assertNull(label(house, "Lumbridge"));
			Container nexus = label(house, "Portal nexus").getParent();
			assertNotNull("Only installed slots count", label(nexus, "12 installed"));
			press(nexus);
			house = view.sections().get(0);
			JLabel names = label(house, String.join(", ", installed));
			assertNotNull(names);
			assertTrue("The sidebar must reserve multiple lines for the whole list",
				names.getPreferredSize().height > 2 * names.getFontMetrics(names.getFont()).getHeight());
			assertNotNull(label(house, "Also in the open menu<br>Grand Exchange, Seers' Village"));
			press(label(house, "Last house scan").getParent());
			when(plugin.nexusMenuExtras()).thenReturn(List.of());
			house = view.sections().get(0);
			assertNull(label(house, "Kharyrll Portal"));
			assertNotNull(label(house, "Lumbridge"));
			assertNull(label(house, "Grand Exchange"));
			when(plugin.houseRescanMessage()).thenReturn("The house did not finish loading.");
			press(label(house, "Portal nexus").getParent());
			house = view.sections().get(0);
			assertNull(label(house, "Lumbridge"));
			assertNotNull("Scan feedback stays visible when both lists are closed", label(house, "did not finish loading"));
			when(plugin.getGpsConfig()).thenReturn(new ShortestPathConfig() {
				@Override public boolean useTeleportationPortalsPoh() { return false; }
			});
			house = view.sections().get(0);
			assertFalse(label(house, "Portal nexus").isEnabled());
			assertTrue(label(house, "Last house scan").isEnabled());
			assertTrue(button(house, "Scan my house").isEnabled());
		});
	}

	@Test
	public void routeSettingsNameManualEditsWithoutRepeatingScanInstructions() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			ShortestPathPlugin plugin = housePlugin();
			when(plugin.hasConfirmedHouse()).thenReturn(true);
			ConfigSectionsView view = openedHouse(plugin);
			assertNull(label(view.sections().get(0), "Edited"));
			when(plugin.houseFurnitureEdits()).thenReturn(List.of("Jewellery box", "Digsite pendant"));
			JPanel house = view.sections().get(0);
			Container settings = label(house, "Route settings").getParent();
			assertNotNull(label(settings, "Edited"));
			assertNull(label(house, "Digsite pendant"));
			press(settings);
			house = view.sections().get(0);
			assertNotNull(label(house, "Edited: Digsite pendant"));
			assertNull(label(house, "Jewellery box, Digsite pendant"));
			when(plugin.houseFurnitureEdits()).thenReturn(List.of("Jewellery box"));
			assertNull(label(label(view.sections().get(0), "Route settings").getParent(), "Edited"));
			assertNull(label(house, "replaces"));
		});
	}

	@Test
	public void expandedTravelOptionsScrollWithinAShortSidebarAndLeaveRoomForRoutes() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getGpsConfig()).thenReturn(mock(ShortestPathConfig.class));
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_INVENTORY);
			when(plugin.configItem(anyString())).thenAnswer(call -> TestConfigKeys.item(call.getArgument(0)));
			ShortestPathPanel panel = new ShortestPathPanel(plugin);
			panel.setSize(242, 400);
			RouteOption walk = new RouteOption(List.of(), List.of(), List.of(), List.of(), 20, 20, true, Set.of(), List.of(), 20);
			panel.displayRoutes(Collections.nCopies(8, walk), List.of(), Map.of(), Set.of(), false, true);
			press(label(panel, "Player-owned house").getParent());
			press(label(panel, "Wilderness").getParent());
			press(label(panel, "Planted spirit trees").getParent());
			layoutTree(panel);
			JLabel trees = label(panel, "Planted spirit trees");
			JScrollPane options = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, trees);
			assertNotNull("Expanded options need a scrolling viewport", options);
			int searchY = SwingUtilities.convertPoint(label(panel, "Go to a place"), 0, 0, panel).y;
			int routeY = SwingUtilities.convertPoint(label(panel, "Routes (8)"), 0, 0, panel).y;
			int optionsY = SwingUtilities.convertPoint(options, 0, 0, panel).y;
			assertTrue("Destination search and routes precede settings", searchY < routeY && routeY < optionsY);
			assertTrue(options.getVerticalScrollBar().isVisible());
			assertFalse("Section changes must trigger layout of the sibling route list", options.isValidateRoot());
			assertFalse(options.getHorizontalScrollBar().isVisible());
			assertEquals(options.getViewport().getWidth(), options.getViewport().getView().getWidth());
			options.dispatchEvent(new MouseWheelEvent(options, MouseEvent.MOUSE_WHEEL, 0, 0, 10, 10, 0, false,
				MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 1));
			assertTrue("The wheel scrolls the options", options.getVerticalScrollBar().getValue() > 0);
			trees.scrollRectToVisible(new Rectangle(trees.getSize()));
			assertEquals(trees.getHeight(), trees.getVisibleRect().height);
			JLabel search = label(panel, "Go to a place");
			search.scrollRectToVisible(new Rectangle(search.getSize()));
			assertEquals(search.getHeight(), search.getVisibleRect().height);
			RouteListView routes = find(panel, RouteListView.class, view -> true);
			assertTrue("The route cards remain visible", find(routes, JScrollPane.class, pane -> true).getHeight() > 0);
			assertEquals(100, panel.getMinimumSize().height);
			int shortHeight = options.getHeight();
			panel.setSize(220, 680);
			layoutTree(panel);
			assertTrue("The pane grows with the window", options.getHeight() > shortHeight);
			press(label(panel, "Travel options").getParent());
			layoutTree(panel);
			assertFalse("Collapsed controls fit without a scrollbar", options.getVerticalScrollBar().isVisible());
		});
	}

	@Test
	public void firstRunWarningsUseTheEmptyRouteSpaceAndGiveItBackWhenResultsArrive() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getGpsConfig()).thenReturn(new ShortestPathConfig() { });
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.configItem(anyString())).thenAnswer(call -> TestConfigKeys.item(call.getArgument(0)));
			when(plugin.needsBankSync()).thenReturn(true);
			when(plugin.getHouseLocationName()).thenReturn("Rimmington");
		when(plugin.configValue("pohJewelleryBoxTier", JewelleryBoxTier.class)).thenReturn(JewelleryBoxTier.NONE);
			var panel = new ShortestPathPanel(plugin);
			List<String> actions = List.of("Route to a bank", "Route to my house portal",
				"Route to the GE spirit tree", "Route to a balloon station");
			panel.setSize(242, 1050);
			layoutTree(panel);
			assertTravelOptionsAtBottom(panel);
			for (String action : actions)
			{
				AbstractButton target = button(panel, action);
				assertNotNull(action, target);
				assertTrue(action + " fits without scrolling", target.getHeight() > 0
					&& target.getVisibleRect().height == target.getHeight());
			}

			panel.setSize(242, 420);
			layoutTree(panel);
			AbstractButton lastWarning = button(panel, "Route to a balloon station");
			JScrollPane warnings = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, lastWarning);
			assertTrue("An actually short panel can scroll the warnings", warnings.getVerticalScrollBar().isVisible());
			lastWarning.scrollRectToVisible(new Rectangle(lastWarning.getSize()));
			assertEquals(lastWarning.getHeight(), lastWarning.getVisibleRect().height);
			RouteListView routes = find(panel, RouteListView.class, view -> true);
			assertTrue("An empty results area must not crowd out warnings", routes == null || !routes.isVisible() || routes.getHeight() <= 2);

			var walk = new RouteOption(List.of(), List.of(), List.of(), List.of(), 20, 20, true, Set.of(), List.of(), 20);
			panel.displayRoutes(Collections.nCopies(8, walk), List.of(), Map.of(), Set.of(), false, true);
			layoutTree(panel);
			JLabel heading = label(panel, "Routes (8)");
			assertNotNull(heading);
			assertTrue("A search restores the route list", heading.getHeight() > 0 && heading.getVisibleRect().height == heading.getHeight());
			assertTravelOptionsAtBottom(panel);
			press(find(panel, JLabel.class, item -> "Travel options".equals(item.getText())).getParent());
			layoutTree(panel);
			assertNull(label(panel, "Player-owned house"));
			panel.displayRoutes(List.of(), List.of(), Map.of(), Set.of(), false, false);
			panel.setSize(242, 1050);
			layoutTree(panel);
			assertTravelOptionsAtBottom(panel);
			assertNull("Clearing a target keeps Travel options collapsed", label(panel, "Player-owned house"));
			lastWarning = button(panel, "Route to a balloon station");
			assertEquals("Clearing the destination returns space to warnings",
				lastWarning.getHeight(), lastWarning.getVisibleRect().height);
		});
	}

	private static void assertTravelOptionsAtBottom(ShortestPathPanel panel)
	{
		TravelOptionsView options = find(panel, TravelOptionsView.class, view -> true);
		JScrollPane pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, options);
		int bottom = panel.getHeight() - panel.getInsets().bottom;
		assertEquals("The settings viewport stays at the bottom of the sidebar", bottom,
			SwingUtilities.convertPoint(pane, 0, pane.getHeight(), panel).y);
		if (!pane.getVerticalScrollBar().isVisible())
		{
			assertEquals("No blank space below settings when they fit", bottom,
				SwingUtilities.convertPoint(options, 0, options.getHeight(), panel).y);
		}
	}

	@Test
	public void fiveLogStacksFitAboveTheNextSectionAtNarrowWidths() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			ShortestPathConfig config = mock(ShortestPathConfig.class);
			when(plugin.getGpsConfig()).thenReturn(config);
			when(config.useHotAirBalloons()).thenReturn(true);
			when(config.balloonSmartMode()).thenReturn(true);
			when(plugin.visitedBalloonStation()).thenReturn(true);
			when(plugin.balloonWarning()).thenReturn("low logs");
			when(plugin.configItem(anyString())).thenAnswer(call -> TestConfigKeys.item(call.getArgument(0)));
			when(plugin.getBalloonStoredCounts()).thenReturn(new int[]{0, 1, 2, 3, 4});
			var images = mock(ItemManager.class);
			when(plugin.getItemManager()).thenReturn(images);
			var sprite = new AsyncBufferedImage(null, 36, 32, BufferedImage.TYPE_INT_ARGB);
			when(images.getImage(anyInt(), anyInt(),
				eq(true))).thenReturn(sprite);
			ConfigSectionsView view = new ConfigSectionsView(plugin, () -> { }, () -> { });
			press(view.sections().get(4).getComponent(0));
			JPanel panel = view.sections().get(4);
			assertSame(RouteIcons.Glyph.BANNER_WARNING.icon, label(panel, "Hot air balloons").getIcon());
			assertNotNull(label(panel, "low logs"));
			button(panel, "Route to a balloon station").doClick(0);
			verify(plugin).routeToBalloon();
			for (int width : new int[]{170, 200, 225})
			{
				panel.setSize(width, panel.getPreferredSize().height);
				layoutTree(panel);
				for (String type : BalloonLogStorage.TYPE_NAMES)
				{
					JLabel stack = find(panel, JLabel.class, item -> item.getToolTipText() != null
						&& item.getToolTipText().endsWith(" " + type + " logs in storage"));
						assertNotNull(type, stack);
					assertTrue(type + " fully visible at " + width, stack.getVisibleRect().width >= 36
						&& stack.getVisibleRect().height >= 32);
				}
			}
			when(plugin.balloonWarning()).thenReturn(null);
			when(plugin.getBalloonStoredCounts()).thenReturn(new int[5]);
			JPanel quiet = view.sections().get(4);
			assertNotSame(RouteIcons.Glyph.BANNER_WARNING.icon, label(quiet, "Hot air balloons").getIcon());
			assertTrue(button(quiet, "Route to a balloon station").isEnabled());
		});
	}

	@Test
	public void reopeningRemembersTheMainHeadingAndClosesNestedSections() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getGpsConfig()).thenReturn(mock(ShortestPathConfig.class));
			when(plugin.configItem(anyString())).thenAnswer(call -> TestConfigKeys.item(call.getArgument(0)));
			var preferences = new HashMap<String, Boolean>();
			when(plugin.balloonWarning()).thenReturn("low logs");
			when(plugin.configValue("travelOptionsCollapsed", Boolean.class))
				.thenAnswer(call -> preferences.get("travelOptionsCollapsed"));
			doAnswer(call -> preferences.put(call.getArgument(0), call.getArgument(1)))
				.when(plugin).setPanelConfig(eq("travelOptionsCollapsed"), anyBoolean());
			ShortestPathPanel panel = new ShortestPathPanel(plugin);
			panel.onActivate();
			assertNotNull(label(panel, "Player-owned house"));
			press(label(panel, "Player-owned house").getParent());
			assertNotNull(button(panel, "Scan my house"));
			panel.onDeactivate();
			panel.onActivate();
			assertNull(button(panel, "Scan my house"));
			press(label(panel, "Travel options").getParent());
			assertNull(label(panel, "Player-owned house"));
			assertNull(label(panel, "Travel options").getIcon());
			ShortestPathPanel restarted = new ShortestPathPanel(plugin);
			restarted.onActivate();
			assertNull(label(restarted, "Player-owned house"));
			assertNull(label(restarted, "Travel options").getIcon());
			press(label(restarted, "Travel options").getParent());
			assertSame(RouteIcons.Glyph.BANNER_WARNING.icon, label(restarted, "Hot air balloons").getIcon());
			assertNotNull(label(new ShortestPathPanel(plugin), "Player-owned house"));
		});
	}

	private static void layoutTree(Container parent)
	{
		parent.doLayout();
		for (Component child : parent.getComponents())
			if (child instanceof Container) layoutTree((Container) child);
	}

	private static void press(Component header)
	{
		header.dispatchEvent(new MouseEvent(header, MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, 1, false));
	}

	private static JLabel label(Container parent, String text)
	{
		return find(parent, JLabel.class, item -> item.getText() != null && item.getText().contains(text));
	}

	private static AbstractButton button(Container parent, String text)
	{
		return find(parent, AbstractButton.class, item -> item.getText() != null && item.getText().contains(text));
	}

	private static <T extends Component> T find(Container parent, Class<T> type, Predicate<T> matches)
	{
		for (Component child : parent.getComponents())
		{
			if (type.isInstance(child) && matches.test(type.cast(child))) return type.cast(child);
			if (child instanceof Container)
			{
				T found = find((Container) child, type, matches);
				if (found != null) return found;
			}
		}
		return null;
	}

	@Test
	public void travelChildrenFollowTheirMastersWithoutLosingSavedChoices() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var plugin = housePlugin();
			var cfg = mock(ShortestPathConfig.class);
			when(plugin.getGpsConfig()).thenReturn(cfg);
			when(plugin.configValue("sailingKeepSailing", Boolean.class)).thenReturn(true);
			when(plugin.getBoatBanner()).thenReturn(Collections.singletonList(new String[]{"My boat", "Port Sarim"}));
			var view = new ConfigSectionsView(plugin, () -> { }, () -> { });
			for (int i = 3; i < 7; i++) press(view.sections().get(i).getComponent(0));
			for (boolean on : List.of(false, true))
			{
				when(cfg.useHotAirBalloons()).thenReturn(on);
				when(cfg.useSailing()).thenReturn(on);
				when(cfg.useSpiritTrees()).thenReturn(on);
				for (boolean smart : List.of(false, true))
				{
					when(cfg.spiritTreeSmartMode()).thenReturn(smart);
					when(cfg.balloonSmartMode()).thenReturn(smart);
					when(plugin.isSpiritTreeSynced()).thenReturn(false);
					var all = view.sections();
					JPanel balloons = all.get(4), sailing = all.get(5), trees = all.get(6);
					assertTrue(button(balloons, "Use balloon routes").isEnabled());
					assertTrue(button(sailing, "Use sailing routes").isEnabled());
					assertTrue(button(trees, "Use spirit trees").isEnabled());
					assertEquals(on, button(balloons, "Smart Log storage").isEnabled());
					assertEquals(on, button(trees, "Smart tracking").isEnabled());
					assertEquals(on && smart, button(trees, "Route to the GE spirit tree").isEnabled());
					assertEquals(on && smart, button(balloons, "Route to a balloon station").isEnabled());
					assertEquals(on && smart, label(balloons, "Warn below").isEnabled());
					assertEquals(on && smart, find(balloons, javax.swing.JSpinner.class, x -> true).isEnabled());
					assertTrue(find(all.get(3), javax.swing.JSpinner.class, x -> true).isEnabled());
					var keep = button(sailing, "Keep sailing");
					assertTrue(keep.isSelected());
					assertEquals(on, keep.isEnabled());
					assertEquals(on, button(sailing, "Teleports may abandon").isEnabled());
					assertEquals(on, button(sailing, "Assume Summon Boat").isEnabled());
					assertEquals(on, label(sailing, "Port Sarim").isEnabled());
					if (!on) keep.doClick(0);
					if (!on || !smart)
					{
						button(trees, "Route to the GE spirit tree").doClick(0);
						button(balloons, "Route to a balloon station").doClick(0);
					}
					when(plugin.isSpiritTreeSynced()).thenReturn(true);
					when(plugin.getAvailablePlantedSpiritTrees()).thenReturn(List.of("Etceteria"));
					assertEquals(on && smart, label(view.sections().get(6), "Etceteria").isEnabled());
				}
			}
			verify(plugin, never()).routeToSpiritTree();
			verify(plugin, never()).routeToBalloon();
			verify(plugin, never()).setPanelConfig(anyString(), any());
		});
	}

}
