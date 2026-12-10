package gps;

import gps.transport.parser.TsvParser;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.StructComposition;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class PohNexusTest
{
	@Test
	public void everySlotInTheSharedTableMatchesTheGameInMenuOrder() throws ReflectiveOperationException
	{
		List<String[]> slots = TsvParser.resourceRows("/poh/nexus-slots.tsv");
		assertEquals(45, slots.size());
		for (int i = 0; i < slots.size(); i++)
		{
			String[] row = slots.get(i);
			String name = "POH_NEXUS_TELE_" + (i + 1);
			assertEquals(i + 1, Integer.parseInt(row[0]));
			assertEquals(VarbitID.class.getField(name).getInt(null), Integer.parseInt(row[1]));
			assertEquals(VarbitID.class.getField(name + "_TEMP").getInt(null), Integer.parseInt(row[2]));
		}
	}

	@Test
	public void readsVisibleBonusRowsInGameOrderWithoutCountingHiddenOrEmptyChoices()
	{
		Client client = mock(Client.class);
		Widget group = mock(Widget.class);
		Widget ge = mock(Widget.class);
		Widget seers = mock(Widget.class);
		Widget hidden = mock(Widget.class);
		when(client.getWidget(InterfaceID.TelenexusTeleport.EXTRAS)).thenReturn(group);
		when(group.getDynamicChildren()).thenReturn(new Widget[]{ge, null, hidden, seers});
		when(ge.getText()).thenReturn("<col=ffffff>7</col> :  Grand Exchange");
		when(hidden.isHidden()).thenReturn(true);
		when(hidden.getText()).thenReturn("Yanille");
		when(seers.getText()).thenReturn("Seers' Village");
		assertEquals(List.of("Grand Exchange", "Seers' Village"),
			PohNexus.visibleEntries(client, InterfaceID.TelenexusTeleport.EXTRAS));
		when(group.isHidden()).thenReturn(true);
		assertTrue(PohNexus.visibleEntries(client, InterfaceID.TelenexusTeleport.EXTRAS).isEmpty());
	}

	@Test
	public void onlyAVisibleMenuWithDifferentSlotsCanIdentifyAGuestHouse()
	{
		Client client = mock(Client.class);
		Widget menu = mock(Widget.class);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_TELE_45)).thenReturn(11);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_TELE_45_TEMP)).thenReturn(2);
		assertFalse(PohNexus.differentOpenMenu(client));
		when(client.getWidget(InterfaceID.TelenexusTeleport.UNIVERSE)).thenReturn(menu);
		when(menu.isHidden()).thenReturn(true);
		assertFalse(PohNexus.differentOpenMenu(client));
		when(menu.isHidden()).thenReturn(false);
		assertTrue(PohNexus.differentOpenMenu(client));
		when(client.getVarbitValue(VarbitID.POH_NEXUS_TELE_45_TEMP)).thenReturn(11);
		assertFalse(PohNexus.differentOpenMenu(client));
	}

	@Test
	public void theHousePanelUsesPersonalSlotsInMenuOrderAndIgnoresTheVisitedMenu()
	{
		Client client = mock(Client.class);
		EnumComposition destinations = mock(EnumComposition.class);
		StructComposition kourend = mock(StructComposition.class);
		StructComposition lumbridge = mock(StructComposition.class);
		when(client.getEnum(1377)).thenReturn(destinations);
		when(destinations.getIntValue(11)).thenReturn(463);
		when(client.getStructComposition(463)).thenReturn(kourend);
		when(kourend.getStringValue(660)).thenReturn("Kourend Castle");
		when(destinations.getIntValue(2)).thenReturn(452);
		when(client.getStructComposition(452)).thenReturn(lumbridge);
		when(lumbridge.getStringValue(660)).thenReturn("Lumbridge");
		when(client.getVarbitValue(VarbitID.POH_NEXUS_TELE_1)).thenReturn(11);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_TELE_45)).thenReturn(2);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_TELE_1_TEMP)).thenReturn(34);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_LEFT_CLICK)).thenReturn(34);
		PohNexus nexus = new PohNexus(client);
		assertEquals(List.of("Kourend Castle", "Lumbridge"), nexus.destinations);
		assertNull(nexus.shortcut);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_LEFT_CLICK)).thenReturn(2);
		assertEquals("Lumbridge", new PohNexus(client).shortcut);
	}

	@Test
	public void aDiaryShortcutUsesTheAlternateNameAndRequiresItsInstalledParent()
	{
		Client client = mock(Client.class);
		EnumComposition entries = mock(EnumComposition.class);
		StructComposition camelot = mock(StructComposition.class);
		StructComposition seers = mock(StructComposition.class);
		when(client.getEnum(1377)).thenReturn(entries);
		when(entries.getIntValue(4)).thenReturn(454);
		when(entries.getIntValue(154)).thenReturn(455);
		when(client.getStructComposition(454)).thenReturn(camelot);
		when(client.getStructComposition(455)).thenReturn(seers);
		when(camelot.getIntValue(679)).thenReturn(455);
		when(camelot.getStringValue(660)).thenReturn("Camelot");
		when(seers.getStringValue(660)).thenReturn("Seers' Village");
		when(client.getVarbitValue(VarbitID.POH_NEXUS_LEFT_CLICK)).thenReturn(154);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_TELE_1_TEMP)).thenReturn(4);
		assertNull(new PohNexus(client).shortcut);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_TELE_45)).thenReturn(4);
		PohNexus nexus = new PohNexus(client);
		assertEquals(List.of("Camelot"), nexus.destinations);
		assertEquals("Seers' Village", nexus.shortcut);
		when(client.getVarbitValue(VarbitID.POH_NEXUS_LEFT_CLICK)).thenReturn(0);
		assertNull(new PohNexus(client).shortcut);
	}
}
