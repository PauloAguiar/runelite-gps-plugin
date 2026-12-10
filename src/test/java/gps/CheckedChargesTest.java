package gps;

import net.runelite.api.*;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.gameval.InventoryID;
import org.junit.Test;
import java.util.Map;
import static net.runelite.api.gameval.ItemID.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class CheckedChargesTest {
	private final CheckedCharges charges = new CheckedCharges();
	private final Client client = mock(Client.class);
	private final ItemContainer bag = mock(ItemContainer.class);

	private void carry(int... ids) {
		when(client.getItemContainer(InventoryID.INV)).thenReturn(bag);
		Item[] items = new Item[ids.length];
		for (int i = 0; i < ids.length; i++) items[i] = new Item(ids[i], 1);
		when(bag.getItems()).thenReturn(items);
	}

	private void say(ChatMessageType type, String text) {
		ChatMessage message = mock(ChatMessage.class);
		when(message.getType()).thenReturn(type);
		when(message.getMessage()).thenReturn(text);
		charges.message(client, message);
	}

	@Test public void checkedUniqueWhistleCanBeSpentTwiceThenEmpties() {
		int basic = HG_QUETZALWHISTLE_BASIC;
		carry(basic);
		String text = "Your quetzal whistle has 2 charges remaining.";
		say(ChatMessageType.GAMEMESSAGE, text);
		assertTrue(charges.counts().isEmpty());
		charges.operation(basic, "Check", 0);
		say(ChatMessageType.PUBLICCHAT, text);
		assertTrue(charges.counts().isEmpty());
		say(ChatMessageType.GAMEMESSAGE, text);
		assertEquals(Map.of(basic, 2), charges.counts());
		charges.whistleUsed();
		assertEquals(Map.of(basic, 1), charges.counts());
		charges.whistleUsed();
		charges.whistleUsed();
		assertEquals(Map.of(basic, 0), charges.counts());
		charges.reset();
		assertTrue(charges.counts().isEmpty());
	}

	@Test public void cannotBorrowAChargeFromAnotherCopyOrFromAnExpiredCheck() {
		int basic = HG_QUETZALWHISTLE_BASIC;
		carry(basic, HG_QUETZALWHISTLE_ENHANCED);
		charges.operation(basic, "Check", 0);
		say(ChatMessageType.GAMEMESSAGE, "Your quetzal whistle has 2 charges remaining.");
		assertTrue(charges.counts().isEmpty());
		carry(basic, basic);
		say(ChatMessageType.GAMEMESSAGE, "Your quetzal whistle has 2 charges remaining.");
		assertTrue(charges.counts().isEmpty());
		carry(basic);
		when(client.getTickCount()).thenReturn(8);
		say(ChatMessageType.GAMEMESSAGE, "Your quetzal whistle has 2 charges remaining.");
		assertTrue(charges.counts().isEmpty());
		charges.operation(basic, "Check", 8);
		charges.reset();
		say(ChatMessageType.GAMEMESSAGE, "Your quetzal whistle has 2 charges remaining.");
		assertTrue(charges.counts().isEmpty());
	}

	@Test public void unrelatedItemChangesPreserveTheOriginalSlotButMovingOrDuplicatingTheWhistleInvalidatesIt() {
		int basic = HG_QUETZALWHISTLE_BASIC;
		String text = "Your quetzal whistle has 2 charges remaining.";
		carry(basic, SHARK);
		charges.operation(basic, "Check", 0);
		say(ChatMessageType.GAMEMESSAGE, text);
		carry(basic);
		charges.itemsChanged(client);
		assertEquals(Map.of(basic, 2), charges.counts());
		carry(-1, basic);
		charges.itemsChanged(client);
		assertTrue(charges.counts().isEmpty());
		charges.operation(basic, "Check", 1);
		say(ChatMessageType.GAMEMESSAGE, text);
		carry(basic, basic);
		charges.itemsChanged(client);
		assertTrue(charges.counts().isEmpty());
	}

	@Test public void chronicleUsesTheGamesAbsoluteReports() {
		carry(CHRONICLE);
		charges.operation(CHRONICLE, "Check charges", 0);
		say(ChatMessageType.GAMEMESSAGE, "Your book has 3 charges left.");
		assertEquals(Map.of(CHRONICLE, 3), charges.counts());
		charges.operation(CHRONICLE, "Teleport", 0);
		assertTrue(charges.counts().isEmpty());
		say(ChatMessageType.GAMEMESSAGE, "Your book has run out of charges.");
		assertEquals(Map.of(CHRONICLE, 0), charges.counts());
	}
}
