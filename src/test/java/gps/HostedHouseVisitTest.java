package gps;

import java.util.Map;
import java.util.List;
import java.util.Set;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.InterfaceID;
import org.junit.Test;
import static org.junit.Assert.*;

public class HostedHouseVisitTest {
	private final HostedHouseVisit visit = new HostedHouseVisit();
	private final PohScanner.Detected ornate = PohScanner.detect(Set.of(ObjectID.POH_JEWELLERY_BOX_3, ObjectID.POH_NEXUS_PORTAL_1), Set.of());

	@Test public void cancellingAnOwnEntryCannotIdentifyTheNextHouse() {
		visit.clicked(-1, -1, -1, "Cast", "<col=00FF00>Teleport\u00a0to House</col>", 1, true, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 2);
		assertEquals(HostedHouseVisit.Kind.OWN, visit.kind());
		visit.leave();
		visit.expect(HostedHouseVisit.Kind.OWN, 5);
		visit.clicked(-1, -1, -1, "Walk here", "", 6, true, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 7);
		assertEquals(HostedHouseVisit.Kind.UNKNOWN, visit.kind());
	}

	@Test public void capeHomeActionsNeedTheInsideSettingAndAnIdentifiedCape() {
		int cape = ItemID.SKILLCAPE_CONSTRUCTION;
		assertCapeEntry(HostedHouseVisit.Kind.OWN, cape, "Tele to POH", "", true);
		assertCapeEntry(HostedHouseVisit.Kind.OWN, -1, "Tele to POH", "<col=ff9040>Construct. cape</col>", true);
		assertCapeEntry(HostedHouseVisit.Kind.OWN, ItemID.SKILLCAPE_MAX_WORN, "Home", "", true);
		assertCapeEntry(HostedHouseVisit.Kind.UNKNOWN, cape, "Tele to POH", "Construct. cape", false);
		assertCapeEntry(HostedHouseVisit.Kind.UNKNOWN, cape, "Rimmington", "Construct. cape", true);
		assertCapeEntry(HostedHouseVisit.Kind.UNKNOWN, -1, "Home", "Unrelated object", true);
	}

	private void assertCapeEntry(HostedHouseVisit.Kind expected, int item, String verb, String target, boolean insideDefault) {
		visit.clicked(-1, -1, item, verb, target, 1, insideDefault, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 2);
		assertEquals(verb + " " + target, expected, visit.kind());
		visit.leave();
	}

	@Test public void namedNetworkShortcutsConfirmOnlyTheirPersonalHouseDestination() {
		assertNetworkEntry(HostedHouseVisit.Kind.OWN, 29495, "Last-destination (DIQ)", "<col=ffff>Fairy ring</col>");
		assertNetworkEntry(HostedHouseVisit.Kind.OWN, 29560, "DIQ", "Fairy ring");
		assertNetworkEntry(HostedHouseVisit.Kind.OWN, 29229, "Ring-last-destination (DIQ)", "Spiritual Fairy Tree");
		assertNetworkEntry(HostedHouseVisit.Kind.OWN, 26261, "Your house", "<col=ffff>Spirit tree</col>");
		assertNetworkEntry(HostedHouseVisit.Kind.UNKNOWN, 29495, "Last-destination", "Fairy ring");
		assertNetworkEntry(HostedHouseVisit.Kind.UNKNOWN, 29495, "Last-destination (DIR)", "Fairy ring");
		assertNetworkEntry(HostedHouseVisit.Kind.UNKNOWN, 26261, "Last-destination", "Spirit tree");
		assertNetworkEntry(HostedHouseVisit.Kind.UNKNOWN, 26261, "Grand Exchange", "Spirit tree");
		assertNetworkEntry(HostedHouseVisit.Kind.UNKNOWN, 15478, "Your house", "Portal");
		assertNetworkEntry(HostedHouseVisit.Kind.UNKNOWN, 8355, "DIQ", "Spirit Tree");
		visit.clicked(InterfaceID.Inventory.ITEMS, 3, -1, "Your house", "Spirit tree", 5, false, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 6);
		assertEquals(HostedHouseVisit.Kind.UNKNOWN, visit.kind());
	}

	private void assertNetworkEntry(HostedHouseVisit.Kind expected, int id, String verb, String target) {
		visit.clicked(42, id, -1, verb, target, 2, false, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 4);
		assertEquals(verb + " " + target, expected, visit.kind());
		visit.leave();
	}

	@Test public void examinePreservesEvidenceButANewTravelActionOrLogoutReplacesIt() {
		visit.clicked(InterfaceID.Inventory.ITEMS, 3, ItemID.POH_TABLET_TELEPORTTOHOUSE, "Inside", "", 2, false, Map.of(), WorldPointUtil.UNDEFINED);
		visit.clicked(InterfaceID.Inventory.ITEMS, 10, 995, "Examine", "Coins", 3, false, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 4);
		assertEquals(HostedHouseVisit.Kind.OWN, visit.kind());
		visit.leave();
		visit.clicked(42, 29495, -1, "Last-destination (DIQ)", "Fairy ring", 5, false, Map.of(), WorldPointUtil.UNDEFINED);
		visit.clicked(InterfaceID.Inventory.ITEMS, 3, ItemID.POH_TABLET_TELEPORTTOHOUSE, "Group", "", 6, true, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 7);
		assertEquals(HostedHouseVisit.Kind.HOST, visit.kind());
		visit.leave();
		visit.clicked(42, 29495, -1, "DIQ", "Fairy ring", 8, false, Map.of(), WorldPointUtil.UNDEFINED);
		visit.reset();
		visit.locate(true, false, false, 9);
		assertEquals(HostedHouseVisit.Kind.UNKNOWN, visit.kind());
	}

	@Test public void unmappedPortalIdsAndWrongTownTargetsCannotConfirmOwnership() {
		int rim = WorldPointUtil.packWorldPoint(2953, 3224, 0);
		int tav = WorldPointUtil.packWorldPoint(2893, 3465, 0);
		var portals = Map.of(15478, rim);
		visit.clicked(-1, 123, -1, "Enter", "Portal", 1, true, portals, rim);
		visit.clicked(InterfaceID.CHATMENU << 16, -1, -1, "Continue", "Go to your house", 2, true, portals, rim);
		visit.locate(true, false, false, 3);
		assertEquals(HostedHouseVisit.Kind.UNKNOWN, visit.kind());
		visit.leave();
		visit.clicked(-1, 15478, -1, "Home", "Portal", 4, true, portals, tav);
		visit.locate(true, false, false, 5);
		assertEquals(HostedHouseVisit.Kind.UNKNOWN, visit.kind());
		visit.leave();
		visit.clicked(-1, 15478, -1, "Home", "Portal", 6, true, portals, rim);
		visit.locate(true, false, false, 7);
		assertEquals(HostedHouseVisit.Kind.OWN, visit.kind());
	}

	@Test public void physicalPortalBoardAndFriendDialogueRememberOnlyThisVisitsExit() {
		int rim = WorldPointUtil.packWorldPoint(2953, 3224, 0);
		int tav = WorldPointUtil.packWorldPoint(2893, 3465, 0);
		int unknown = WorldPointUtil.UNDEFINED;
		var portals = Map.of(15478, rim, 15477, tav);
		int board = InterfaceID.POH_BOARD << 16;
		visit.clicked(board, -1, -1, "Enter House", "", 1, true, portals, HostedHouse.BOARD);
		visit.locate(true, false, false, 2);
		assertEquals(rim, visit.entrance());
		visit.leave();
		assertEquals(unknown, visit.entrance());
		visit.clicked(-1, 15477, -1, "Enter", "Portal", 3, true, portals, tav);
		visit.clicked(InterfaceID.CHATMENU << 16, -1, -1, "Continue", "Go to a friend's house", 4, true, portals, tav);
		visit.locate(true, false, false, 5);
		assertEquals(tav, visit.entrance());
		visit.leave();
		visit.clicked(-1, 15477, -1, "Friend's house", "Portal", 6, true, portals, tav);
		visit.clicked(-1, -1, ItemID.POH_TABLET_TELEPORTTOHOUSE, "Group", "", 7, true, portals, tav);
		visit.locate(true, false, false, 8);
		assertTrue(visit.definiteGuest());
		assertEquals(unknown, visit.entrance());
		visit.leave();
		visit.clicked(-1, ObjectID.POH_BOARD_RIMMINGTON, -1, "Visit-last", "House Advertisement", 9, true, portals, rim);
		visit.locate(true, false, false, 99);
		assertEquals(unknown, visit.entrance());
		visit.leave();
		visit.clicked(board, -1, -1, "Enter House", "", 100, true, portals, unknown);
		visit.locate(true, false, false, 101);
		assertEquals(unknown, visit.entrance());
	}

	@Test public void aSecondHostStartsEmptyEvenOnTheSameWorld() {
		visit.enable(true);
		visit.expect(HostedHouseVisit.Kind.HOST, 5);
		visit.locate(true, false, false, 8);
		assertEquals(HostedHouseVisit.Kind.HOST, visit.kind());
		visit.startScan();
		visit.sample(ornate);
		visit.sample(null);
		visit.sample(ornate);
		visit.sample(ornate);
		assertNull(visit.furniture());
		visit.sample(ornate);
		assertEquals(ornate, visit.furniture());
		visit.menu(Set.of(5, 10), List.of("Varrock", "Falador"));
		assertEquals(Set.of(5, 10), visit.slots());
		visit.locate(false, false, false, 10);
		assertNull(visit.furniture());
		assertTrue(visit.slots().isEmpty());
		assertTrue(visit.names().isEmpty());
		assertTrue(visit.enabled());
		visit.expect(HostedHouseVisit.Kind.HOST, 12);
		visit.locate(true, false, false, 14);
		assertNull(visit.furniture());
		visit.reset();
		assertFalse(visit.enabled());
		assertEquals(HostedHouseVisit.Kind.OUTSIDE, visit.kind());
	}

	@Test public void sidebarActionsCannotSupplyExtraSceneSamplesInOneTick() {
		visit.locate(true, true, false, 8);
		visit.startScan();
		for (int tick = 9; tick < 12; tick++) {
			assertTrue(visit.sampleDue(tick));
			visit.sample(ornate);
			assertFalse(visit.sampleDue(tick));
		}
		assertEquals(ornate, visit.furniture());
	}

	@Test public void boardAndPortalActionsOnlyClassifyTheVisitTheyActuallyPrecede() {
		visit.clicked(InterfaceID.POH_BOARD << 16, -1, -1, "Enter House", "", 10, true, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 12);
		assertTrue(visit.definiteGuest());
		visit.leave();
		visit.clicked(-1, -1, ItemID.POH_TABLET_TELEPORTTOHOUSE, "Inside", "", 14, false, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 15);
		assertEquals(HostedHouseVisit.Kind.OWN, visit.kind());
		visit.leave();
		visit.clicked(-1, ObjectID.POH_BOARD_RIMMINGTON, -1, "Visit-last", "House Advertisement", 18, true, Map.of(), WorldPointUtil.UNDEFINED);
		visit.clicked(-1, -1, ItemID.POH_TABLET_TELEPORTTOHOUSE, "Outside", "", 19, true, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 20);
		assertEquals(HostedHouseVisit.Kind.UNKNOWN, visit.kind());
		visit.leave();
		visit.clicked(-1, -1, ItemID.POH_TABLET_TELEPORTTOHOUSE, "Group", "", 25, true, Map.of(), WorldPointUtil.UNDEFINED);
		visit.locate(true, false, false, 26);
		assertEquals(HostedHouseVisit.Kind.HOST, visit.kind());
	}

	@Test public void aKnownEmptyGuestMenuIsDifferentFromAnUnopenedMenu() {
		visit.locate(true, true, false, 4);
		visit.startScan();
		for (int i = 0; i < 3; i++) visit.sample(ornate);
		assertFalse(visit.nexusRead());
		visit.menu(Set.of(), List.of());
		assertTrue(visit.nexusRead());
		visit.useThisHost(false);
		visit.leave();
		assertFalse(visit.nexusRead());
		assertTrue(visit.useThisHost());
		visit.menu(Set.of(10), List.of("Falador"));
		assertTrue(visit.slots().isEmpty());
	}

	@Test public void aGuestCanOpenTheNexusBeforeTheArrivalScanFinishes() {
		visit.locate(true, true, false, 1);
		visit.startScan();
		visit.menu(Set.of(5), List.of("Varrock"));
		for (int tick = 0; tick < 3; tick++) visit.sample(ornate);
		assertTrue(visit.nexusRead());
		assertEquals(Set.of(5), visit.slots());
		visit.leave();
		visit.locate(true, true, false, 5);
		visit.startScan();
		visit.menu(Set.of(5), List.of("Varrock"));
		var bare = PohScanner.detect(Set.of(), Set.of());
		for (int tick = 0; tick < 3; tick++) visit.sample(bare);
		assertFalse(visit.nexusRead());
		assertTrue(visit.slots().isEmpty());
	}

	@Test public void aClosedMenuOrAnExpiredBoardClickNeverProvesOwnership() {
		visit.enable(true);
		visit.expect(HostedHouseVisit.Kind.HOST, 10);
		visit.locate(true, false, false, 80);
		assertEquals(HostedHouseVisit.Kind.UNKNOWN, visit.kind());
		visit.choose(HostedHouseVisit.Kind.OWN);
		visit.locate(true, true, false, 81);
		assertEquals(HostedHouseVisit.Kind.HOST, visit.kind());
		visit.choose(HostedHouseVisit.Kind.OWN);
		assertEquals(HostedHouseVisit.Kind.HOST, visit.kind());
		visit.locate(false, false, false, 82);
		visit.expect(HostedHouseVisit.Kind.OWN, 85);
		visit.locate(true, false, false, 88);
		assertEquals(HostedHouseVisit.Kind.OWN, visit.kind());
	}
}
