package gps;

import gps.pathfinder.PathfinderConfig;
import java.util.List;
import net.runelite.api.ScriptEvent;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.client.config.ConfigManager;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class SpiritTreeSyncTest
{
	private static final String GROUP = "gps";
	private static final String KEY = "plantedSpiritTrees";
	private static final String TITLE = "Spirit Tree Locations";
	private static final String GREY = "<col=5f5f5f>";
	// The menu used at the Grand Exchange. The game adds the numbering when it draws each row.
	private static final String MENU = "Tree Gnome Village|Gnome Stronghold|Battlefield of Khazard|Grand Exchange|"
		+ "Feldip Hills|Prifddinas|" + GREY + "Port Sarim|" + GREY + "Etceteria|" + GREY + "Brimhaven|"
		+ GREY + "Hosidius|" + GREY + "Farming Guild|Your house (Rimmington)|Poison Waste|" + GREY + "Laguna Aurorae|Cancel";

	private final ConfigManager config = mock(ConfigManager.class);
	private final PathfinderConfig pathfinder = mock(PathfinderConfig.class);
	private final Runnable changed = mock(Runnable.class);
	private final SpiritTreeSync trees = new SpiritTreeSync(config, GROUP, pathfinder, changed);

	private void fire(int script, Object... args)
	{
		ScriptEvent source = mock(ScriptEvent.class);
		when(source.getArguments()).thenReturn(args);
		ScriptPreFired event = new ScriptPreFired(script);
		event.setScriptEvent(source);
		trees.scriptPreFired(event);
	}

	@Test
	public void bothMenusTrackPlantingAndRemovalWithoutRewritingAnUnchangedSet()
	{
		String grown = MENU.replace(GREY + "Brimhaven", "Brimhaven").replace(GREY + "Port Sarim", "Port Sarim");
		fire(217, 217, TITLE, grown, 1);
		assertTrue(trees.isParsedLive());
		assertEquals(List.of("Port Sarim", "Brimhaven"), trees.planted());
		verify(config).setRSProfileConfiguration(GROUP, KEY, "Port Sarim,Brimhaven");

		fire(9142, 9142, TITLE, grown, 0, 0, 0, 0);
		verify(changed).run();
		verifyNoMoreInteractions(config);

		fire(9142, 9142, TITLE, MENU, 0, 0, 0, 0);
		assertTrue(trees.isSynced());
		assertTrue(trees.planted().isEmpty());
		verify(config).setRSProfileConfiguration(GROUP, KEY, "none");
		verify(changed, times(2)).run();

		trees.reset();
		when(config.getRSProfileConfiguration(GROUP, KEY)).thenReturn("none");
		trees.restore();
		assertTrue(trees.isSynced());
		assertFalse(trees.isParsedLive());
		assertTrue(trees.planted().isEmpty());
	}

	@Test
	public void unusableAndUnrelatedMenusPreserveTheLastGoodSnapshot()
	{
		when(config.getRSProfileConfiguration(GROUP, KEY)).thenReturn("Tree Gnome Village,Brimhaven,Cancel");
		trees.restore();
		fire(217, 217, "Some other menu", MENU, 1);
		fire(9142, 9142, TITLE, MENU.replace(GREY + "Hosidius|", ""), 1);
		fire(217, 217, TITLE, "Tree Gnome Village|Grand Exchange|Cancel", 1);
		fire(217, 217, TITLE, MENU + "|Brimhaven", 1);
		fire(999, 999, TITLE, MENU, 1);
		trees.scriptPreFired(new ScriptPreFired(217));
		assertEquals(List.of("Brimhaven"), trees.planted());
		assertFalse(trees.isParsedLive());
		verify(config).getRSProfileConfiguration(GROUP, KEY);
		verifyNoMoreInteractions(config, changed);
	}

	@Test
	public void aValidUnchangedLiveMenuConfirmsAnExistingCharactersSnapshot()
	{
		when(config.getRSProfileConfiguration(GROUP, KEY)).thenReturn(
			"Your house (Rimmington),Grand Exchange,Cancel,Battlefield of Khazard,Tree Gnome Village,Gnome Stronghold,Prifddinas,Feldip Hills,Poison Waste");
		trees.restore();
		assertTrue(trees.isSynced());
		assertFalse(trees.isParsedLive());
		fire(9142, 9142, TITLE, MENU, 1, 0, 0, 0);
		assertTrue(trees.isParsedLive());
		assertTrue(trees.planted().isEmpty());
		verify(config).getRSProfileConfiguration(GROUP, KEY);
		verifyNoMoreInteractions(config, changed);
	}

	@Test
	public void emptyOrUnrecognizedLegacySavesNeedARealMenu()
	{
		when(config.getRSProfileConfiguration(GROUP, KEY)).thenReturn("", "Extraneous option,Cancel");
		trees.restore();
		assertFalse(trees.isSynced());
		trees.restore();
		assertFalse(trees.isSynced());
	}
}
