package gps;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.config.ConfigManager;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plan step L11: house-furniture detection, out of the plugin class. Inside-the-house evidence
 * comes from the template regions or from spawned furniture; a scan repeats per tick until it
 * finds something, capped at six attempts for a bare house; leaving the house or leaving
 * building mode re-arms it. An explicit stable scan reconciles the settings and protects the
 * confirmed snapshot from later visits.
 */
@RunWith(MockitoJUnitRunner.class)
public class PohDetectionServiceTest
{
	@Mock
	ConfigManager configManager;

	private static final String GROUP = "gps";

	/** A scene the test controls: whether it is a house, and which object ids it holds. */
	private static final class FakeScene extends PlayerOwnedHouse.HouseScene
	{
		FakeScene() { super(null, () -> false); }

		boolean house;
		boolean instance;
		boolean entranceLoaded = true;
		boolean roomsLoaded = true;
		boolean guestNexus;
		final Set<Integer> ids = new HashSet<>();
		int walks;

		@Override
		public boolean isHouse()
		{
			return house;
		}

		@Override public boolean roomsLoaded() { return roomsLoaded; }

		@Override public boolean guestNexus() { return guestNexus; }

		@Override
		public boolean isInstance()
		{
			return house || instance;
		}

		String chunks = "chunks";

		@Override
		public String describeChunks()
		{
			return chunks;
		}

		@Override
		public Set<Integer> objectIds()
		{
			walks++;
			Set<Integer> loaded = new HashSet<>(ids);
			if (entranceLoaded) loaded.add(ObjectID.POH_EXIT_PORTAL);
			return loaded;
		}
	}

	/** Declarations that record every raise; a raise takes effect, as the real config does. */
	private static final class FakeDeclarations implements PohDetectionService.Declarations
	{
		boolean fairyRing;
		boolean spiritTree;
		boolean obelisk;
		JewelleryBoxTier tier = JewelleryBoxTier.NONE;
		final List<String> raised = new ArrayList<>();
		final java.util.Map<String, Boolean> mounts = new java.util.HashMap<>();

		/** Records the raise and applies it, as the real config does for the next scan. */
		@Override
		public void set(String key, Object value)
		{
			if (key.startsWith("pohMount"))
			{
				mounts.put(key, (Boolean) value);
				return;
			}
			Object previous;
			switch (key)
			{
				case "usePohFairyRing":
					previous = fairyRing;
					fairyRing = (boolean) value;
					break;
				case "usePohSpiritTree":
					previous = spiritTree;
					spiritTree = (boolean) value;
					break;
				case "usePohObelisk":
					previous = obelisk;
					obelisk = (boolean) value;
					break;
				case "pohJewelleryBoxTier":
					previous = tier;
					tier = (JewelleryBoxTier) value;
					break;
				default:
					throw new IllegalArgumentException(key);
			}
			if (!value.equals(previous)) raised.add(key + "=" + value);
		}
	}

	private final FakeScene scene = new FakeScene();
	private final FakeDeclarations declarations = new FakeDeclarations();
	private boolean building;
	private boolean smartDetect = true;
	private final AtomicInteger changes = new AtomicInteger();
	private final java.util.Map<Integer, String> portalNames = java.util.Map.of(60790, "Trollheim Portal", 13616, "Lumbridge Portal");

	private PohDetectionService service()
	{
		return new PohDetectionService(() -> scene, () -> building, () -> smartDetect, declarations,
			configManager, GROUP, changes::incrementAndGet, () -> portalNames);
	}

	@Test
	public void firstIdentifiedOwnVisitSavesStableFurnitureAndKeepsPersonalEdits()
	{
		PohDetectionService service = service();
		scene.house = true;
		scene.ids.add(ObjectID.POH_FAIRY_RING);
		declarations.tier = JewelleryBoxTier.ORNATE;
		when(configManager.getRSProfileConfiguration(GROUP, "pohJewelleryBoxTier", JewelleryBoxTier.class)).thenReturn(JewelleryBoxTier.ORNATE);
		building = true;
		service.observeOwnVisit();
		assertFalse(service.isRescanPending());
		building = false;
		for (int tick = 0; tick < 3; tick++)
		{
			service.observeOwnVisit();
			assertFalse(service.isConfirmed());
			service.onTick();
		}
		assertTrue(service.isConfirmed());
		assertTrue(declarations.fairyRing);
		assertEquals(JewelleryBoxTier.ORNATE, declarations.tier);
		verify(configManager).setRSProfileConfiguration(GROUP, PohDetectionService.CONFIG_KEY_POH_FURNITURE, "NONE,fairyRing,confirmed");
		scene.ids.clear();
		service.onSceneLoading();
		service.observeOwnVisit();
		assertFalse(service.isRescanPending());
		assertTrue(service.requestRescan());
		for (int tick = 0; tick < 3; tick++) service.onTick();
		assertFalse(declarations.fairyRing);
		assertEquals(JewelleryBoxTier.NONE, declarations.tier);
	}

	@Test
	public void automaticScanRequiresOwnershipAndStopsAfterAnIncompleteVisit()
	{
		PohDetectionService service = service();
		scene.house = true;
		smartDetect = false;
		service.observeOwnVisit();
		assertFalse(service.isRescanPending());
		smartDetect = true;
		service.observeOwnVisit();
		service.onTick();
		smartDetect = false;
		scene.guestNexus = true;
		service.onTick();
		assertFalse(service.isRescanPending());
		assertFalse(service.isConfirmed());
		service.onSceneLoading();
		smartDetect = true;
		scene.guestNexus = false;
		scene.roomsLoaded = false;
		for (int tick = 0; tick < PohDetectionService.MAX_RESCAN_TICKS; tick++)
		{
			service.observeOwnVisit();
			service.onTick();
		}
		service.observeOwnVisit();
		assertFalse(service.isRescanPending());
		assertFalse(service.isConfirmed());
		assertTrue(declarations.raised.isEmpty());
		service.onSceneLoading();
		service.observeOwnVisit();
		assertTrue(service.isRescanPending());
	}

	@Test
	public void verifiedReturnAndBuildingModeExitUpdateChangedFurnitureOnly()
	{
		PohDetectionService service = service();
		scene.house = true;
		scene.ids.add(ObjectID.POH_JEWELLERY_BOX_1);
		for (int tick = 0; tick < 3; tick++) {
			service.observeOwnVisit();
			service.onTick();
		}
		assertEquals(JewelleryBoxTier.BASIC, declarations.tier);
		service.onSceneLoading();
		for (int tick = 0; tick < 7; tick++) {
			service.observeOwnVisit();
			service.onTick();
		}
		assertEquals("Three tile walks per visit", 6, scene.walks);
		assertEquals("An unchanged house does not regenerate routes", 1, changes.get());
		verify(configManager).setRSProfileConfiguration(GROUP, PohDetectionService.CONFIG_KEY_POH_FURNITURE, "BASIC,confirmed");

		// The player manually enabled the fairy ring. The box tier still follows the previous observation.
		declarations.fairyRing = true;
		when(configManager.getRSProfileConfiguration(GROUP, "pohJewelleryBoxTier", JewelleryBoxTier.class)).thenReturn(JewelleryBoxTier.BASIC);
		building = true;
		service.observeOwnVisit();
		service.onTick();
		scene.ids.clear();
		scene.ids.addAll(Set.of(ObjectID.POH_JEWELLERY_BOX_3, ObjectID.POH_NEXUS_PORTAL_1));
		building = false;
		for (int tick = 0; tick < 3; tick++) {
			service.observeOwnVisit();
			service.onTick();
		}
		assertEquals(JewelleryBoxTier.ORNATE, declarations.tier);
		assertTrue(declarations.fairyRing);
		assertTrue(service.hasNexus());
		assertEquals(2, changes.get());

		// The player selected a lower tier. Removing the box updates the snapshot but preserves their setting.
		declarations.tier = JewelleryBoxTier.FANCY;
		when(configManager.getRSProfileConfiguration(GROUP, "pohJewelleryBoxTier", JewelleryBoxTier.class)).thenReturn(JewelleryBoxTier.FANCY);
		service.onSceneLoading();
		scene.ids.clear();
		for (int tick = 0; tick < 3; tick++) {
			service.observeOwnVisit();
			service.onTick();
		}
		assertEquals(JewelleryBoxTier.FANCY, declarations.tier);
		assertFalse(service.hasNexus());
		assertEquals(JewelleryBoxTier.NONE, service.detected().jewelleryBox);
	}

	@Test
	public void confirmedFurnitureSharesCategoryIconsWithoutLosingIndividualNames()
	{
		PohDetectionService service = service();
		when(configManager.getRSProfileConfiguration(GROUP, PohDetectionService.CONFIG_KEY_POH_FURNITURE))
			.thenReturn("ORNATE,fairyRing,spiritTree,obelisk,mount:GLORY,mount:DIGSITE,portal:13616,portal:60790,nexus,confirmed");
		assertTrue(service.furnitureGroups().isEmpty());
		service.restore();
		var groups = service.furnitureGroups();
		assertEquals(List.of("jewellery_box", "fairy_ring", "spirit_tree", "obelisk", "mounted_glory", "portal_chamber"),
			List.copyOf(groups.keySet()));
		assertEquals(List.of("Ornate jewellery box"), groups.get("jewellery_box"));
		assertEquals(List.of("Mounted amulet of glory", "Mounted digsite pendant"), groups.get("mounted_glory"));
		assertEquals(List.of("Lumbridge Portal", "Trollheim Portal", "Portal nexus"), groups.get("portal_chamber"));
		service.reset();
		assertTrue(service.furnitureGroups().isEmpty());
	}

	@Test
	public void panelReportsExplicitChoicesBeforeScanningAndDifferencesAfterwards() throws ReflectiveOperationException
	{
		PohDetectionService service = service();
		when(configManager.getRSProfileConfiguration(GROUP, PohDetectionService.CONFIG_KEY_POH_FURNITURE))
			.thenReturn("BASIC,fairyRing,nexus,confirmed", "BASIC,fairyRing,nexus");
		Map<String, Object> choices = new HashMap<>();
		choices.put("pohJewelleryBoxTier", JewelleryBoxTier.BASIC);
		choices.put("usePohFairyRing", true);
		ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
		var configField = ShortestPathPlugin.class.getDeclaredField("configManager");
		configField.setAccessible(true);
		configField.set(plugin, configManager);
		when(configManager.getRSProfileKey()).thenReturn("rsprofile.test");
		when(plugin.houseFurnitureEdits()).thenCallRealMethod();
		when(plugin.hasConfirmedHouse()).thenAnswer(call -> service.isConfirmed());
		when(plugin.pohDetection()).thenReturn(service);
		when(plugin.configValue(anyString(), any())).thenAnswer(call -> choices.getOrDefault(call.getArgument(0), false));
		when(plugin.configItem(anyString())).thenAnswer(call -> TestConfigKeys.item(call.getArgument(0)));
		assertTrue(plugin.houseFurnitureEdits().isEmpty());
		when(configManager.getRSProfileConfigurationKeys(GROUP, "rsprofile.test", ""))
			.thenReturn(List.of("pohMountXerics", "bankSnapshot", "usePohMountedItems"));
		assertEquals(List.of("Xeric's talisman"), plugin.houseFurnitureEdits());
		service.restore();
		assertTrue(plugin.houseFurnitureEdits().isEmpty());
		choices.put("usePohMountedItems", false);
		choices.put("useTeleportationPortalsPoh", false);
		assertTrue(plugin.houseFurnitureEdits().isEmpty());
		choices.put("usePohFairyRing", false);
		choices.put("pohJewelleryBoxTier", JewelleryBoxTier.ORNATE);
		choices.put("pohMountXerics", true);
		assertEquals(List.of("Fairy ring", "Jewellery box", "Xeric's talisman"), plugin.houseFurnitureEdits());
		choices.put("usePohFairyRing", true);
		assertEquals(List.of("Jewellery box", "Xeric's talisman"), plugin.houseFurnitureEdits());
		service.reset();
		service.restore();
		assertEquals("Preview observations do not override explicit keys", List.of("Xeric's talisman"), plugin.houseFurnitureEdits());
		when(configManager.getRSProfileKey()).thenReturn(null);
		assertTrue("A logged out player has no character edits", plugin.houseFurnitureEdits().isEmpty());
	}

	@Test
	public void aMissingRoomOrKnownGuestNexusCannotEraseConfirmedFurniture()
	{
		scene.house = true;
		scene.ids.add(13523);
		PohDetectionService service = service();
		service.requestRescan();
		for (int i = 0; i < 3; i++) service.onTick();
		scene.ids.clear();
		scene.roomsLoaded = false;
		service.requestRescan();
		for (int i = 0; i < 15; i++) service.onTick();
		assertEquals(Boolean.TRUE, declarations.mounts.get("pohMountGlory"));
		scene.roomsLoaded = true;
		scene.guestNexus = true;
		assertFalse(service.requestRescan());
		assertEquals(List.of("Mounted amulet of glory"), service.detectedNames());
	}

	@Test
	public void restoredFurnitureSurvivesAnUnidentifiedHouse()
	{
		when(configManager.getRSProfileConfiguration(GROUP, PohDetectionService.CONFIG_KEY_POH_FURNITURE))
			.thenReturn("BASIC,mount:GLORY,confirmed", "NONE");
		PohDetectionService service = service();
		service.restore();
		scene.house = true;
		scene.ids.addAll(Set.of(33420, ObjectID.POH_WILDERNESS_OBELISK));
		service.furnitureSpawned(33420);
		service.onTick();
		assertTrue(service.isConfirmed());
		assertEquals(List.of("Basic jewellery box", "Mounted amulet of glory"), service.detectedNames());
		assertFalse(declarations.obelisk);
		service.reset();
		service.restore();
		assertFalse(service.isConfirmed());
		assertTrue(service.detectedNames().isEmpty());
	}

	@Test
	public void replacementWaitsForTheEntranceAndStableMountsAndReconcilesAllFour()
	{
		scene.house = true;
		scene.entranceLoaded = false;
		declarations.mounts.put("pohMountDigsite", true);
		PohDetectionService service = service();
		assertTrue(service.requestRescan());
		for (int i = 0; i < 3; i++) service.onTick();
		assertTrue(service.isRescanPending());
		assertEquals(Boolean.TRUE, declarations.mounts.get("pohMountDigsite"));
		scene.entranceLoaded = true;
		scene.ids.add(33419);
		service.onTick();
		service.onTick();
		scene.ids.add(31983);
		service.onTick();
		assertTrue(service.isRescanPending());
		service.onTick();
		service.onTick();
		assertEquals(java.util.Map.of("pohMountGlory", false, "pohMountXerics", true,
			"pohMountDigsite", false, "pohMountMythical", true), declarations.mounts);
		assertEquals(List.of("Mounted Xeric's talisman", "Mounted mythical cape"), service.detectedNames());
		scene.ids.clear();
		assertTrue(service.requestRescan());
		for (int i = 0; i < 3; i++) service.onTick();
		assertFalse(declarations.mounts.containsValue(true));
	}

	@Test
	public void anUnloadedOrInterruptedRescanKeepsThePreviousHouse()
	{
		scene.house = true;
		scene.entranceLoaded = false;
		declarations.obelisk = true;
		PohDetectionService service = service();
		service.requestRescan();
		for (int i = 0; i < 20; i++) service.onTick();
		assertFalse(service.isRescanPending());
		assertTrue(declarations.obelisk);
		scene.entranceLoaded = true;
		service.requestRescan();
		service.onTick();
		building = true;
		service.onTick();
		assertFalse(service.isRescanPending());
		building = false;
		service.onTick();
		assertTrue(declarations.obelisk);
	}

	@Test
	public void theScanRecognisesBothCapeLocationsAndEveryAmuletMenuVariant()
	{
		int[][] forms = {{13523}, {33411, 33412, 33413, 33414, 33415, 33419},
			{33416, 33417, 33418, 33420}, {31983, 31986}};
		String[] labels = {"Mounted amulet of glory", "Mounted Xeric's talisman",
			"Mounted digsite pendant", "Mounted mythical cape"};
		scene.house = true;
		for (int family = 0; family < forms.length; family++)
		{
			for (int id : forms[family])
			{
				scene.ids.clear();
				scene.ids.add(id);
				PohDetectionService service = service();
				service.onTick();
				assertEquals("object " + id, List.of(labels[family]), service.detectedNames());
				assertTrue(String.valueOf(id), PohScanner.isRecognised(id, Set.of()));
				assertTrue(service.detected().equals(PohScanner.decode(PohScanner.encode(service.detected()))));
			}
		}
		for (int id : new int[]{33352, 33353, 13524, 26713})
		{
			assertFalse("space or cosmetic trophy " + id, PohScanner.isRecognised(id, Set.of()));
		}
	}

	@Test
	public void aConfirmedHouseAndLaterManualChoicesSurviveAGuestVisit()
	{
		PohDetectionService service = service();
		scene.house = true;
		scene.ids.add(33408);
		assertTrue(service.requestRescan());
		for (int i = 0; i < 3; i++) service.onTick();
		assertEquals(Boolean.FALSE, declarations.mounts.get("pohMountDigsite"));
		declarations.set("pohMountDigsite", true);
		assertTrue(service.isConfirmedHere());
		scene.house = false;
		service.onSceneLoading();
		assertFalse(service.isConfirmedHere());
		service.onTick();
		scene.house = true;
		scene.ids.addAll(Set.of(13523, ObjectID.POH_WILDERNESS_OBELISK));
		service.furnitureSpawned(ObjectID.POH_WILDERNESS_OBELISK);
		service.onTick();
		assertFalse(declarations.obelisk);
		assertEquals(Boolean.TRUE, declarations.mounts.get("pohMountDigsite"));
		assertEquals(Boolean.FALSE, declarations.mounts.get("pohMountGlory"));
		assertEquals(List.of("Portal nexus"), service.detectedNames());
	}

	@Test
	public void openingTheNexusAndEditingPersonalSlotsRefreshRoutesOnceWithoutReplacingFurniture()
	{
		PohDetectionService service = service();
		smartDetect = false;
		scene.house = true;
		declarations.obelisk = true;
		service.widgetLoaded(InterfaceID.BANKMAIN);
		service.varpChanged(VarPlayerID.POH_NEXUS_TELEPORT1_TEMP);
		service.onTick();
		assertEquals(0, changes.get());
		service.widgetLoaded(InterfaceID.TELENEXUS_TELEPORT);
		service.onTick();
		assertEquals(1, changes.get());
		service.widgetLoaded(InterfaceID.TELENEXUS);
		service.varpChanged(VarPlayerID.POH_NEXUS_TELEPORT);
		service.varpChanged(VarPlayerID.POH_NEXUS_TELEPORT9);
		service.onTick();
		service.onTick();
		assertEquals(2, changes.get());
		service.varpChanged(VarPlayerID.POH_NEXUS_TELEPORT1);
		service.onTick();
		assertEquals(3, changes.get());
		service.widgetLoaded(InterfaceID.TELENEXUS_TELEPORT);
		service.reset();
		service.onTick();
		assertEquals(3, changes.get());
		assertEquals(0, scene.walks);
		assertTrue(declarations.obelisk);
		assertFalse(service.isScanned());
	}

	@Test
	public void anIncompleteReturnVisitCannotErasePreviouslySeenPortalsOrNexus()
	{
		PohDetectionService service = service();
		scene.house = true;
		scene.ids.addAll(Set.of(60790, 33408));
		service.onTick();
		scene.house = false;
		service.onSceneLoading();
		service.onTick();
		scene.house = true;
		scene.ids.clear();
		scene.ids.add(13616);
		service.onTick();
		assertEquals(Set.of(60790, 13616), service.builtPortals());
		assertTrue(service.hasNexus());
		assertTrue(service.requestRescan());
		for (int i = 0; i < PohDetectionService.RESCAN_STABLE_TICKS; i++) service.onTick();
		assertEquals(Set.of(13616), service.builtPortals());
		assertFalse(service.hasNexus());
	}

	@Test
	public void explicitRescanClearsStaleFurnitureOnlyAfterStableHouseTicks()
	{
		scene.house = true;
		declarations.obelisk = true;
		declarations.tier = JewelleryBoxTier.ORNATE;
		scene.ids.add(ObjectID.POH_FAIRY_RING);
		PohDetectionService service = service();
		assertTrue(service.requestRescan());
		service.onTick();
		service.onSceneLoading(); // A rebuild can be a move to another house. Ask again there.
		assertFalse(service.isRescanPending());
		assertTrue(service.requestRescan());
		service.onTick();
		service.onTick();
		assertTrue(service.isRescanPending());
		assertTrue(declarations.obelisk);
		service.onTick();
		assertFalse(service.isRescanPending());
		assertEquals(List.of("Fairy ring"), service.detectedNames());
		assertEquals(List.of("usePohFairyRing=true", "usePohObelisk=false", "pohJewelleryBoxTier=None"), declarations.raised);
	}

	@Test
	public void rescanRequiresHouseAndDoesNotUseOldSpawnEvidence()
	{
		PohDetectionService service = service();
		assertFalse(service.requestRescan());
		scene.house = true;
		declarations.spiritTree = true;
		service.furnitureSpawned(ObjectID.POH_SPIRIT_TREE);
		assertTrue(service.requestRescan());
		for (int i = 0; i < PohDetectionService.RESCAN_STABLE_TICKS; i++) service.onTick();
		assertEquals(List.of("usePohSpiritTree=false"), declarations.raised);
		assertTrue(service.detectedNames().isEmpty());
		for (int i = 0; i < PohDetectionService.MAX_ATTEMPTS + 1; i++) service.onTick();
		assertEquals("ordinary detection must not revive old spawn evidence", List.of("usePohSpiritTree=false"), declarations.raised);
	}

	@Test
	public void rescanWaitsForMatchingPortalAndNexusObservations()
	{
		scene.house = true;
		PohDetectionService service = service();
		assertTrue(service.requestRescan());
		scene.ids.add(60790);
		service.onTick();
		scene.ids.add(33408);
		service.onTick();
		service.onTick();
		assertTrue(service.isRescanPending());
		service.onTick();
		assertEquals(Set.of(60790), service.builtPortals());
		assertTrue(service.hasNexus());
	}

	/**
	 * The not-a-house chunk dump fires once per scene rebuild inside an instance, and a large
	 * instanced area rebuilds the scene every few dozen tiles (field log 2026-10-08, the same list
	 * on every rebuild): it is logged again only when the summary differs from the last one logged.
	 */
	@Test
	public void aScanListsTheBuiltPortalsByNameAndKeepsThem()
	{
		scene.house = true;
		scene.ids.addAll(java.util.List.of(60790, 33408));
		PohDetectionService service = service();
		service.onTick();
		assertTrue(service.isScanned());
		assertEquals(java.util.Set.of(60790), service.builtPortals());
		assertTrue(service.hasNexus());
		assertEquals(java.util.List.of("Trollheim Portal", "Portal nexus"), service.detectedNames());
		assertEquals(1, changes.get());
	}

	@Test
	public void theNotAHouseChunkDumpRepeatsOnlyWhenTheChunksDiffer()
	{
		ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(PohDetectionService.class);
		ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> lines = new ch.qos.logback.core.read.ListAppender<>();
		lines.start();
		logger.addAppender(lines);
		logger.setLevel(ch.qos.logback.classic.Level.DEBUG);
		try
		{
			PohDetectionService service = service();
			scene.instance = true;
			scene.chunks = "9 template chunks, x 3496..3512, y 4336..4432, planes 0";
			service.onTick();
			service.onTick();
			service.onSceneLoading();
			service.onTick();
			service.onSceneLoading();
			scene.chunks = "12 template chunks, x 3496..3520, y 4336..4432, planes 0";
			service.onTick();
			List<String> dumps = new ArrayList<>();
			for (ch.qos.logback.classic.spi.ILoggingEvent event : lines.list)
			{
				if (event.getFormattedMessage().contains("not judged a house"))
				{
					dumps.add(event.getFormattedMessage());
				}
			}
			assertEquals("once for the first scene, not for the rebuild with the same chunks, once more when they differ", 2, dumps.size());
			assertTrue(dumps.get(1), dumps.get(1).contains("x 3496..3520"));
		}
		finally
		{
			logger.detachAppender(lines);
			logger.setLevel(null);
		}
	}

	@Test
	public void outsideAHouseNothingIsScanned()
	{
		PohDetectionService service = service();
		scene.ids.add(ObjectID.POH_FAIRY_RING);
		service.onTick();
		service.onTick();
		assertFalse(service.isScanned());
		assertEquals(0, scene.walks);
		verify(configManager, never()).setRSProfileConfiguration(GROUP, PohDetectionService.CONFIG_KEY_POH_FURNITURE, "x");
	}

	@Test
	public void aFirstVisitPreviewsFurnitureWithoutChangingOwnership()
	{
		PohDetectionService service = service();
		scene.house = true;
		scene.ids.add(ObjectID.POH_FAIRY_RING);
		scene.ids.add(ObjectID.POH_JEWELLERY_BOX_2);
		declarations.tier = JewelleryBoxTier.BASIC;

		service.onTick();
		assertTrue(service.isScanned());
		assertEquals(List.of("Fancy jewellery box", "Fairy ring"), service.detectedNames());
		assertTrue(declarations.raised.isEmpty());
		assertEquals(JewelleryBoxTier.BASIC, declarations.tier);
		verify(configManager, never()).setRSProfileConfiguration(org.mockito.ArgumentMatchers.eq(GROUP),
			org.mockito.ArgumentMatchers.eq(PohDetectionService.CONFIG_KEY_POH_FURNITURE), org.mockito.ArgumentMatchers.anyString());
		assertEquals(1, changes.get());

		service.onTick();
		service.onTick();
		assertEquals("found this visit: no rescans", 1, scene.walks);
	}

	@Test
	public void aBareHouseIsScannedSixTimesThenLeftAlone()
	{
		PohDetectionService service = service();
		scene.house = true;
		for (int i = 0; i < 10; i++)
		{
			service.onTick();
		}
		assertEquals(PohDetectionService.MAX_ATTEMPTS, scene.walks);
		assertTrue("scanned, with nothing", service.isScanned());
		assertTrue(service.detectedNames().isEmpty());
		assertEquals("the panel refreshed once for the empty preview", 1, changes.get());
	}

	@Test
	public void spawnedFurnitureIsInsideEvidenceAndJoinsTheScan()
	{
		PohDetectionService service = service();
		service.furnitureSpawned(ObjectID.POH_SPIRIT_TREE);
		service.furnitureSpawned(4151); // not furniture
		service.onTick();
		assertTrue("the scene was not judged a house, the spawn was proof enough", service.isScanned());
		assertEquals(List.of("Spirit tree"), service.detectedNames());
		assertTrue(declarations.raised.isEmpty());
	}

	@Test
	public void leavingBuildingModeReArmsThePreviewWithoutSavingIt()
	{
		PohDetectionService service = service();
		scene.house = true;
		scene.ids.add(ObjectID.POH_FAIRY_RING);
		service.onTick();
		assertEquals(1, scene.walks);

		// Building: the furniture is unchanged, and the scan does not re-run by itself.
		building = true;
		service.onTick();
		assertEquals(1, scene.walks);
		// Built a spirit tree, left building mode: one more scan, the new piece raised.
		scene.ids.add(ObjectID.POH_SPIRIT_TREE);
		building = false;
		service.onTick();
		assertEquals(2, scene.walks);
		assertTrue(declarations.raised.isEmpty());
		verify(configManager, never()).setRSProfileConfiguration(org.mockito.ArgumentMatchers.eq(GROUP),
			org.mockito.ArgumentMatchers.eq(PohDetectionService.CONFIG_KEY_POH_FURNITURE), org.mockito.ArgumentMatchers.anyString());

		// Out of the house and back in: a fresh visit scans again; nothing changed, so no persist.
		scene.house = false;
		service.onTick();
		scene.house = true;
		service.onTick();
		assertEquals(3, scene.walks);
		verify(configManager, never()).setRSProfileConfiguration(org.mockito.ArgumentMatchers.eq(GROUP),
			org.mockito.ArgumentMatchers.eq(PohDetectionService.CONFIG_KEY_POH_FURNITURE), org.mockito.ArgumentMatchers.anyString());
	}

	@Test
	public void smartDetectOffMeansNoScan()
	{
		PohDetectionService service = service();
		scene.house = true;
		scene.ids.add(ObjectID.POH_FAIRY_RING);
		smartDetect = false;
		service.onTick();
		assertFalse(service.isScanned());
		assertEquals(0, scene.walks);
	}

	@Test
	public void restoreReadsTheSnapshotOnlyWhenNothingWasScannedAndResetForgets()
	{
		when(configManager.getRSProfileConfiguration(GROUP, PohDetectionService.CONFIG_KEY_POH_FURNITURE))
			.thenReturn("ORNATE,obelisk");
		PohDetectionService service = service();
		service.restore();
		assertTrue(service.isScanned());
		assertEquals(List.of("Ornate jewellery box", "Obelisk"), service.detectedNames());

		service.reset();
		assertFalse(service.isScanned());
		assertTrue(service.detectedNames().isEmpty());
	}
}
