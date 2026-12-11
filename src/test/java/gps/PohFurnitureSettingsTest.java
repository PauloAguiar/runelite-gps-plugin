package gps;

import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.client.config.ConfigManager;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class PohFurnitureSettingsTest
{
	@Test
	public void automaticModeRequiresCharacterEvidenceBeforeAdvertisingLegacyDefaults()
	{
		ShortestPathConfig config = mock(ShortestPathConfig.class);
		when(config.pohSmartDetect()).thenReturn(true);
		when(config.usePohObelisk()).thenReturn(true);
		when(config.pohMountGlory()).thenReturn(true);
		when(config.pohJewelleryBoxTier()).thenReturn(JewelleryBoxTier.ORNATE);
		PohFurnitureSettings furniture = new PohFurnitureSettings(config, mock(ConfigManager.class));
		assertFalse(furniture.obelisk());
		assertFalse(furniture.mounted(PohMount.GLORY));
		assertEquals(JewelleryBoxTier.NONE, furniture.jewelleryBoxTier());
	}

	@Test
	public void characterChoicesShadowLegacySettingsOnlyForTheCharacterWhoSetThem()
	{
		ShortestPathConfig old = mock(ShortestPathConfig.class);
		when(old.pohMountGlory()).thenReturn(true);
		when(old.pohJewelleryBoxTier()).thenReturn(JewelleryBoxTier.ORNATE);
		ConfigManager profiles = mock(ConfigManager.class);
		AtomicReference<Map<String, Object>> current = new AtomicReference<>(new HashMap<>());
		when(profiles.getRSProfileConfiguration(eq("gps"), anyString(), any(Type.class)))
			.thenAnswer(call -> current.get().get(call.getArgument(1)));
		doAnswer(call -> current.get().put(call.getArgument(1), call.getArgument(2)))
			.when(profiles).setRSProfileConfiguration(eq("gps"), anyString(), any());
		PohFurnitureSettings settings = new PohFurnitureSettings(old, profiles);
		Map<String, Object> first = current.get();
		settings.set("pohMountGlory", false);
		settings.set("pohJewelleryBoxTier", JewelleryBoxTier.BASIC);
		assertFalse(settings.mounted(PohMount.GLORY));
		current.set(new HashMap<>());
		assertTrue(settings.mounted(PohMount.GLORY));
		assertEquals(JewelleryBoxTier.ORNATE, settings.jewelleryBoxTier());
		settings.set("pohMountDigsite", true);
		current.set(first);
		assertFalse(settings.mounted(PohMount.DIGSITE));
		assertEquals(JewelleryBoxTier.BASIC, settings.jewelleryBoxTier());
	}
}
