package gps;

import net.runelite.api.Item;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * The cross-session bank snapshot (Travel options → Bank) is persisted as {@code id:quantity}
 * pairs in RSProfile-scoped config. These tests pin the format: a round trip preserves every
 * real item, slots that carry no information (empty slots, withdrawn placeholders) are dropped,
 * and malformed stored data decodes to null (treated as "nothing saved") instead of throwing.
 */
public class BankSnapshotPersistenceTest
{
	@Test
	public void roundTripPreservesItemsAndQuantities()
	{
		Item[] items = {
			new Item(995, 1234567), // coins
			new Item(2434, 12),     // prayer potion(4)
			new Item(19675, 1),     // arclight
		};

		Item[] decoded = BankSnapshotService.decode(BankSnapshotService.encode(items));

		assertArrayEquals(items, decoded);
	}

	@Test
	public void emptySlotsAndPlaceholdersAreDropped()
	{
		Item[] items = {
			new Item(-1, 0),     // empty slot
			new Item(995, 100),
			new Item(2434, 0),   // placeholder: item withdrawn, slot kept
			new Item(-1, 5),     // nonsense id
		};

		Item[] decoded = BankSnapshotService.decode(BankSnapshotService.encode(items));

		assertEquals(1, decoded.length);
		assertEquals(new Item(995, 100), decoded[0]);
	}

	@Test
	public void aConfirmedEmptyBankSurvivesRestartButAnUnknownBankDoesNot()
	{
		assertNull(BankSnapshotService.encode(null));
		assertArrayEquals(new Item[0], BankSnapshotService.decode(BankSnapshotService.encode(new Item[0])));
		assertArrayEquals(new Item[0], BankSnapshotService.decode(BankSnapshotService.encode(new Item[]{new Item(-1, 0), new Item(4151, 0)})));
	}

	@Test
	public void missingOrMalformedStoredDataDecodesToNull()
	{
		assertNull(BankSnapshotService.decode(null));
		assertNull(BankSnapshotService.decode(""));
		assertNull(BankSnapshotService.decode("garbage"));
		assertNull(BankSnapshotService.decode(","));
		assertNull(BankSnapshotService.decode("995:2,"));
		assertNull(BankSnapshotService.decode("995:-1"));
		assertNull(BankSnapshotService.decode("-1:20"));
		assertNull(BankSnapshotService.decode("995:100,2434")); // pair missing quantity
		assertNull(BankSnapshotService.decode("995:abc"));      // non-numeric quantity
		assertNull(BankSnapshotService.decode(":5"));           // pair missing id
	}
}
