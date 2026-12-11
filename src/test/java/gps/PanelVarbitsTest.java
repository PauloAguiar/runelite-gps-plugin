package gps;

import net.runelite.api.Client;
import org.junit.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNull;

/**
 * Plan step L25: the panel's cached varbits, out of the plugin class. The house varbit maps to
 * a location name (none without a house or for a value the game never sets), and the balloon unlock varbits
 * map to the log types that have a route: normal logs need the quest (2), the rest a first
 * flight (1), in the log-storage order normal, oak, willow, yew, magic.
 */
public class PanelVarbitsTest
{
	@Test
	public void houseLocationNames()
	{
		assertNull(PanelVarbits.houseLocationName(0));
		assertEquals("Rimmington", PanelVarbits.houseLocationName(1));
		assertEquals("Prifddinas", PanelVarbits.houseLocationName(9));
		assertEquals("Aldarin", PanelVarbits.houseLocationName(13));
		assertNull("the game skips 7 and 10-12", PanelVarbits.houseLocationName(7));
		assertNull(PanelVarbits.houseLocationName(10));
		assertNull(PanelVarbits.houseLocationName(14));
	}

	@Test
	public void warningsFollowEvidenceThresholdAndLiveUnlocks()
	{
		ShortestPathConfig config = mock(ShortestPathConfig.class);
		when(config.useHotAirBalloons()).thenReturn(true);
		when(config.balloonSmartMode()).thenReturn(true);
		when(config.balloonLogWarningThreshold()).thenReturn(2);
		var varbits = new PanelVarbits();
		Client client = mock(Client.class);
		int[] empty = new int[5];
		assertNull(varbits.balloonWarning(config, false, empty));
		assertNull(varbits.balloonWarning(config, true, empty));
		int[] unknown = {-1, -1, -1, -1, -1};
		assertNull("No balloon routes unlocked yet", varbits.balloonWarning(config, true, unknown));
		when(client.getVarbitValue(2868)).thenReturn(2);
		assertTrue(varbits.onTick(client));
		assertFalse(varbits.onTick(client));
		assertEquals("no logs", varbits.balloonWarning(config, true, empty));
		assertEquals("low logs", varbits.balloonWarning(config, true, new int[]{0, 0, 0, 0, 1}));
		assertEquals("check logs", varbits.balloonWarning(config, true, unknown));
		assertNull(varbits.balloonWarning(config, true, new int[]{2, 0, 0, 0, 1}));
		assertNull("Only locked routes are unmeasured", varbits.balloonWarning(config, true, new int[]{2, -1, -1, -1, -1}));
		when(client.getVarbitValue(2871)).thenReturn(1);
		assertTrue(varbits.onTick(client));
		assertEquals("check logs", varbits.balloonWarning(config, true, new int[]{2, -1, -1, -1, -1}));
		when(config.balloonLogWarningThreshold()).thenReturn(0);
		assertNull(varbits.balloonWarning(config, true, empty));
		assertNull(varbits.balloonWarning(config, true, unknown));
		when(config.balloonLogWarningThreshold()).thenReturn(2);
		when(config.balloonSmartMode()).thenReturn(false);
		assertNull(varbits.balloonWarning(config, true, new int[]{-1, -1, -1, -1, -1}));
	}

	@Test
	public void balloonRoutesUnlockByVarbit()
	{
		// Entrana, Taverley, Castle Wars, Grand Tree, Crafting Guild, Varrock.
		assertArrayEquals(new boolean[]{false, false, false, false, false},
			PanelVarbits.balloonRoutesUnlocked(new int[]{1, 1, 0, 0, 0, 0}));
		assertArrayEquals("Taverley at 2 unlocks normal logs; Crafting Guild and Varrock are oak and willow",
			new boolean[]{true, true, true, false, false},
			PanelVarbits.balloonRoutesUnlocked(new int[]{0, 2, 0, 0, 1, 1}));
		assertArrayEquals("Castle Wars is yew, Grand Tree is magic",
			new boolean[]{false, false, false, true, true},
			PanelVarbits.balloonRoutesUnlocked(new int[]{0, 0, 1, 1, 0, 0}));
	}
}
