package gps;

import gps.transport.TransportType;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID.*;
import net.runelite.api.widgets.Widget;
import org.junit.Test;
import static gps.transport.TransportType.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class NetworkMenuRowsTest {
	private final Client client = mock(Client.class);

	private Widget row(String text) {
		Widget row = mock(Widget.class);
		when(row.getText()).thenReturn(text);
		return row;
	}

	private Widget group(int id, Widget... rows) {
		Widget group = mock(Widget.class);
		when(client.getWidget(id)).thenReturn(group);
		when(group.getDynamicChildren()).thenReturn(rows);
		return group;
	}

	private Widget target(TransportType type, String label) {
		return NetworkMenuRows.find(client, new TeleportMethod(type, label, 0));
	}

	@Test public void nexusDistinguishesBonusFromMainAndRejectsAChamberPortal() {
		Widget camelot = row("<col=ffffff>1</col> :  Camelot");
		Widget kourend = row("<col=ffffff>2</col> :  Kourend Castle");
		Widget seers = row("Seers' Village");
		group(TelenexusTeleport.TEXT1, camelot, kourend);
		Widget extras = group(TelenexusTeleport.EXTRAS, seers);
		assertSame(seers, target(TELEPORTATION_PORTAL_POH, "Portal Nexus: Seers' Village"));
		assertSame(seers, target(TELEPORTATION_PORTAL_POH, "Host's Portal Nexus: Seers' Village"));
		assertSame(kourend, target(TELEPORTATION_PORTAL_POH, "Portal Nexus: Kourend"));
		assertNull(target(TELEPORTATION_PORTAL_POH, "Camelot Portal"));
		when(extras.isHidden()).thenReturn(true);
		assertNull(target(TELEPORTATION_PORTAL_POH, "Portal Nexus: Seers' Village"));
		group(TelenexusTeleport.EXTRAS, row("Camelot"));
		assertNull(target(TELEPORTATION_PORTAL_POH, "Portal Nexus: Camelot"));
	}

	@Test public void spiritTreeRequiresTheCorrectMenuAndAnEnabledExactDestinationInEitherLayout() {
		for (int[] layout : new int[][] {
			{Menu.LJ_LAYER2, Menu.LJ_LAYER1}, {MenuNew.TITLE, MenuNew.TEXT}
		}) {
			reset(client);
			Widget house = row("<col=735a28>C</col>: Your house (Rimmington)");
			group(layout[1], house, row("<col=735a28>7</col>: <col=5f5f5f>Port Sarim"));
			group(layout[0], row("Choose a destination"));
			assertNull(target(SPIRIT_TREE, "C: Your house"));
			group(layout[0], row("Spirit Tree Locations"));
			assertSame(house, target(SPIRIT_TREE, "C: Your house"));
			assertTrue(NetworkMenuRows.ownTreeSelected(client, layout[1], house));
			assertFalse(NetworkMenuRows.ownTreeSelected(client, layout[0], house));
			assertNull(target(SPIRIT_TREE, "7: Port Sarim"));
			assertNull(target(SPIRIT_TREE, "C: House"));
			when(house.isHidden()).thenReturn(true);
			assertFalse(NetworkMenuRows.ownTreeSelected(client, layout[1], house));
			assertNull(target(SPIRIT_TREE, "C: Your house"));
		}
	}

	@Test public void boxRejectsUnavailableAndMountedChoicesAndUsesItsOwnNames() {
		Widget monastery = row("<col=ccccff>C:</col> Monastery");
		Widget edgeville = row("<col=ccccff>O:</col> Edgeville");
		group(PohJewelleryBox.COMBAT, monastery);
		group(PohJewelleryBox.GLORY, edgeville);
		group(PohJewelleryBox.GAMING, row("<col=ccccff>8:</col> <str>Tears of Guthix</str>"));
		assertSame(monastery, target(TELEPORTATION_BOX, "C: Edgeville Monastery"));
		assertSame(edgeville, target(TELEPORTATION_BOX, "O: Edgeville"));
		assertSame(edgeville, target(TELEPORTATION_BOX, "Host's O: Edgeville"));
		assertNull(target(TELEPORTATION_BOX, "8: Chasm of Tears"));
		assertNull(NetworkMenuRows.find(client, new TeleportMethod(TELEPORTATION_BOX,
			"Edgeville", 0, false, "Edgeville Amulet of Glory 13523")));
	}
}
