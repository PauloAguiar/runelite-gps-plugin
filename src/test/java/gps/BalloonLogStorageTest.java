package gps;

import com.google.gson.Gson;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.ChatMessageType;
import net.runelite.client.config.ConfigManager;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The balloon storage crates have no varbits — the chat messages are the only source of truth for
 * the stored counts (same approach and message set as the dedicated tictac7x-balloon plugin). Each
 * game message form must resolve to the right config key and count.
 */
public class BalloonLogStorageTest
{
	@Test
	public void checkMessageSyncsEveryLogType()
	{
		Map<String, Integer> updates = BalloonLogStorage.parse(
			"This crate currently contains 12 logs, 3 oak logs, 0 willow logs, 5 yew logs and 2 magic logs.");
		assertEquals(Integer.valueOf(12), updates.get("balloonStoredLogs"));
		assertEquals(Integer.valueOf(3), updates.get("balloonStoredOakLogs"));
		assertEquals(Integer.valueOf(0), updates.get("balloonStoredWillowLogs"));
		assertEquals(Integer.valueOf(5), updates.get("balloonStoredYewLogs"));
		assertEquals(Integer.valueOf(2), updates.get("balloonStoredMagicLogs"));
		assertEquals(5, updates.size());
	}

	@Test
	public void storingLogsReportsTheNewTotal()
	{
		assertEquals(Map.of("balloonStoredWillowLogs", 7),
			BalloonLogStorage.parse("You put the Willow logs in the crate. You now have 7 stored."));
		assertEquals(Map.of("balloonStoredLogs", 4),
			BalloonLogStorage.parse("You put the Logs in the crate. You now have 4 stored."));
	}

	@Test
	public void flyingReportsTheRemainingCount()
	{
		assertEquals(Map.of("balloonStoredMagicLogs", 3),
			BalloonLogStorage.parse("You have 3 sets of Magic logs left in storage."));
		assertEquals(Map.of("balloonStoredOakLogs", 1),
			BalloonLogStorage.parse("You have one set of Oak logs left in storage."));
		assertEquals(Map.of("balloonStoredYewLogs", 0),
			BalloonLogStorage.parse("You used the last of your Yew logs."));
	}

	@Test
	public void aRefusedTripMeansTheStorageIsEmptyForThatType()
	{
		assertEquals(Map.of("balloonStoredWillowLogs", 0),
			BalloonLogStorage.parse("You need 1 willow logs to make this trip."));
	}

	@Test
	public void unrelatedAndUnknownTypeMessagesAreIgnored()
	{
		assertTrue(BalloonLogStorage.parse("You board the balloon and fly to Varrock.").isEmpty());
		assertTrue(BalloonLogStorage.parse(
			"You put the Redwood logs in the crate. You now have 2 stored.").isEmpty());
	}

	@Test
	public void arrivalHidesTheReminderWithoutGuessingCountsAndSurvivesRestart()
	{
		ConfigManager profiles = mock(ConfigManager.class);
		when(profiles.getRSProfileKey()).thenReturn("first");
		int station = WorldPointUtil.packWorldPoint(2478, 3456, 0);
		BalloonLogStorage logs = new BalloonLogStorage(profiles, new Gson(), Set.of(station));
		logs.restore();
		logs.visit(WorldPointUtil.packWorldPoint(2483, 3458, 1));
		logs.visit(WorldPointUtil.dxdy(station, 6, 0));
		assertFalse(logs.visited());
		logs.visit(WorldPointUtil.packWorldPoint(2483, 3458, 0)); // Grand Tree's east boarding tile.
		logs.visit(station);
		assertTrue(logs.visited());
		assertTrue(logs.items().isEmpty());
		String unknown = "[-1,-1,-1,-1,-1]";
		verify(profiles, times(1)).setRSProfileConfiguration("gps", "balloonLogSnapshot", unknown);
		when(profiles.getRSProfileConfiguration("gps", "balloonLogSnapshot")).thenReturn(unknown);
		logs = new BalloonLogStorage(profiles, new Gson(), Set.of(station));
		logs.restore();
		assertTrue(logs.visited());
		assertArrayEquals(new int[]{-1, -1, -1, -1, -1}, logs.counts());
	}

	@Test
	public void partialAndFullReportsAreAppliedToTheReportingCharacter()
	{
		ConfigManager profiles = mock(ConfigManager.class);
		BalloonLogStorage logs = new BalloonLogStorage(profiles, new Gson(), Set.of());
		String line = "You put the Willow logs in the crate. You now have 7 stored.";
		logs.track(ChatMessageType.PUBLICCHAT, line);
		verifyNoInteractions(profiles);
		when(profiles.getRSProfileKey()).thenReturn("first");
		logs.track(ChatMessageType.SPAM, line);
		assertTrue(logs.visited());
		assertArrayEquals(new int[]{-1, -1, 7, -1, -1}, logs.counts());
		assertEquals(Map.of(net.runelite.api.gameval.ItemID.WILLOW_LOGS, 7), logs.items());
		logs.track(ChatMessageType.MESBOX, "You used the last of your Willow logs.");
		assertArrayEquals(new int[]{-1, -1, 0, -1, -1}, logs.counts());
		logs.track(ChatMessageType.GAMEMESSAGE, "This crate currently contains 0 logs, 0 oak logs, 0 willow logs, 0 yew logs and 0 magic logs.");
		verify(profiles).setRSProfileConfiguration("gps", "balloonLogSnapshot", "[0,0,0,0,0]");
		assertTrue(logs.items().isEmpty());

		when(profiles.getRSProfileKey()).thenReturn("second");
		logs.restore();
		assertFalse(logs.visited());
		assertArrayEquals(new int[]{-1, -1, -1, -1, -1}, logs.counts());
	}

	@Test
	public void legacyBalancesRequireAnUnambiguousCharacterAndOnlyPositiveCountsAreKnown()
	{
		ConfigManager profiles = mock(ConfigManager.class);
		when(profiles.getRSProfileKey()).thenReturn("first");
		when(profiles.getConfiguration("gps", "balloonStorageSynced", Boolean.class)).thenReturn(true);
		var first = mock(net.runelite.client.config.RuneScapeProfile.class);
		when(first.getKey()).thenReturn("first");
		when(profiles.getRSProfiles()).thenReturn(List.of(first));
		when(profiles.getConfiguration("gps", "balloonStoredYewLogs", Integer.class)).thenReturn(2);
		BalloonLogStorage logs = new BalloonLogStorage(profiles, new Gson(), Set.of());
		logs.restore();
		assertTrue(logs.visited());
		assertArrayEquals(new int[]{-1, -1, -1, 2, -1}, logs.counts());

		when(profiles.getRSProfileKey()).thenReturn("second");
		when(profiles.getRSProfiles()).thenReturn(List.of(first, mock(net.runelite.client.config.RuneScapeProfile.class)));
		logs.restore();
		assertFalse(logs.visited());
		verify(profiles, times(1)).setRSProfileConfiguration("gps", "balloonLogSnapshot", "[-1,-1,-1,2,-1]");
	}
}
