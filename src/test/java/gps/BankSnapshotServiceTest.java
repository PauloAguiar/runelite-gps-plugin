package gps;

import gps.pathfinder.PathfinderConfig;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.config.ConfigManager;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plan step L16: the bank knowledge and its cross-session snapshot, out of the plugin class.
 * The first sight of the live bank is reported once; a save is staged with the profile key of
 * the moment and written once (bank close, logout, shutdown), a confirmed empty bank surviving
 * restart; a restore fills in only when nothing was seen live and the setting is on;
 * logout forgets; turning the setting off drops the stored snapshot and, when this session's
 * knowledge came from it, the knowledge too.
 */
@RunWith(MockitoJUnitRunner.class)
public class BankSnapshotServiceTest
{
	private static final String GROUP = "gps";
	private static final String PROFILE = "rsprofile.abc";

	@Mock
	ConfigManager configManager;
	@Mock
	PathfinderConfig pathfinderConfig;
	@Mock
	ItemContainer bank;

	private boolean rememberBank = true;

	@Before
	public void characterIsAvailable()
	{
		lenient().when(configManager.getRSProfileKey()).thenReturn(PROFILE);
	}

	@Test
	public void aBankWarningWaitsForTheCharacterThenOnlyAppearsForAnUnconfirmedBank()
	{
		BankSnapshotService service = service();
		when(configManager.getRSProfileKey()).thenReturn(null, PROFILE);
		service.restore();
		assertFalse(service.needsSync());
		when(configManager.getRSProfileConfiguration(GROUP, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT)).thenReturn("broken");
		service.restore();
		assertTrue(service.needsSync());
		when(bank.getItems()).thenReturn(ITEMS);
		service.bankOpened(bank, false);
		assertTrue(service.needsSync());
		when(configManager.getRSProfileConfiguration(GROUP, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT)).thenReturn("995:12");
		service.restore();
		assertFalse(service.needsSync());
		assertTrue(service.isRestored());
		service.forget();
		assertFalse(service.needsSync());
		when(configManager.getRSProfileKey()).thenReturn("rsprofile.second");
		when(configManager.getRSProfileConfiguration(GROUP, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT)).thenReturn(null);
		service.restore();
		assertTrue(service.needsSync());
	}

	@Test
	public void onlyTheFullBankAfterThePinCanConfirmContents()
	{
		Client client = mock(Client.class);
		Widget bankWindow = mock(Widget.class);
		Widget keypad = mock(Widget.class);
		assertFalse(BankSnapshotService.isOpen(client));
		when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(bankWindow);
		when(client.getWidget(InterfaceID.BankpinKeypad.UNIVERSE)).thenReturn(keypad);
		assertFalse(BankSnapshotService.isOpen(client));
		when(keypad.isHidden()).thenReturn(true);
		assertTrue(BankSnapshotService.isOpen(client));
		when(bankWindow.isHidden()).thenReturn(true);
		assertFalse(BankSnapshotService.isOpen(client));
	}

	private BankSnapshotService service()
	{
		return new BankSnapshotService(configManager, GROUP, () -> rememberBank, pathfinderConfig);
	}

	private static final Item[] ITEMS = {new Item(995, 100), new Item(2434, 3)};

	@Test
	public void anEmptyContainerUpdateAfterClosingDoesNotReplaceKnownContents()
	{
		when(bank.getItems()).thenReturn(new Item[0]);
		BankSnapshotService service = service();
		assertFalse(service.bankOpened(bank, false));
		assertFalse(service.isKnown());
		assertTrue(service.bankOpened(bank, true));
		assertTrue(service.isKnown());
	}

	@Test
	public void cachedItemsCanBeUsedBeforeTheFullBankWithoutConfirmingOrSavingThem()
	{
		when(bank.getItems()).thenReturn(ITEMS);
		BankSnapshotService service = service();
		service.bankOpened(bank, false);
		assertFalse(service.isKnown());
		verify(pathfinderConfig).setBankSnapshot(ITEMS);
		service.persist();
		verify(configManager, never()).getRSProfileKey();

		when(configManager.getRSProfileConfiguration(GROUP, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT)).thenReturn("4151:1");
		service.restore();
		assertTrue(service.isRestored());
		Item[] partial = {new Item(995, 1)};
		when(bank.getItems()).thenReturn(partial);
		assertFalse(service.bankOpened(bank, false));
		verify(pathfinderConfig, never()).setBankSnapshot(partial);
		assertTrue(service.isRestored());

		assertFalse(service.bankOpened(null, true));
		assertTrue(service.isRestored());
		assertTrue(service.bankOpened(bank, true));
		assertFalse(service.isRestored());
		assertTrue(service.isKnown());
	}

	@Test
	public void closingTheBankCannotReplaceTheConfirmedCopyWithAPartialOrEmptyContainer()
	{
		when(bank.getItems()).thenReturn(ITEMS);
		BankSnapshotService service = service();
		assertTrue(service.bankOpened(bank, true));
		Item[] partial = {new Item(995, 1)};
		when(bank.getItems()).thenReturn(partial, new Item[0]);
		assertFalse(service.bankOpened(bank, false));
		assertFalse(service.bankOpened(bank, false));
		verify(pathfinderConfig, never()).setBankSnapshot(partial);
		assertTrue(service.isKnown());
		assertFalse(service.isRestored());
	}

	@Test
	public void theFirstSightIsReportedOnceAndTheStagedSaveWritesOnce()
	{
		when(bank.getItems()).thenReturn(ITEMS);
		when(configManager.getRSProfileKey()).thenReturn(PROFILE);
		when(pathfinderConfig.getBankSnapshot()).thenReturn(ITEMS);
		BankSnapshotService service = service();

		assertTrue(service.bankOpened(bank, true));
		assertTrue(service.isKnown());
		assertFalse(service.isRestored());
		verify(pathfinderConfig).setBankSnapshot(ITEMS);
		assertFalse("a deposit is not a first sight", service.bankOpened(bank, true));

		service.persist();
		verify(configManager).setConfiguration(GROUP, PROFILE, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT, "995:100,2434:3");
		service.persist();
		verify(configManager).setConfiguration(eq(GROUP), eq(PROFILE), eq(BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT), anyString());
	}

	@Test
	public void eachFullOpeningReadsAgainEvenIfTheBankChangedAtADepositBox()
	{
		BankSnapshotService service = service();
		rememberBank = false;
		when(bank.getItems()).thenReturn(ITEMS);
		assertTrue(service.needsOpenRead());
		assertTrue(service.bankOpened(bank, true));
		assertFalse(service.needsOpenRead());
		service.bankClosed();
		when(pathfinderConfig.getBankSnapshot()).thenReturn(ITEMS);
		Item[] updated = {new Item(995, 101)};
		when(bank.getItems()).thenReturn(updated);
		assertFalse(service.bankOpened(bank, false));
		assertTrue("The deposit box or PIN screen cannot confirm a full bank", service.needsOpenRead());
		assertTrue("Opening after an outside deposit refreshes routes", service.bankOpened(bank, true));
		verify(pathfinderConfig).setBankSnapshot(updated);
		assertFalse(service.needsOpenRead());
		service.bankClosed();
		when(pathfinderConfig.getBankSnapshot()).thenReturn(updated);
		assertTrue(service.needsOpenRead());
		assertFalse("An unchanged reopening needs no extra route search", service.bankOpened(bank, true));
		assertFalse(service.needsOpenRead());
	}

	@Test
	public void anEmptyBankIsRememberedForTheCharacter()
	{
		when(bank.getItems()).thenReturn(new Item[]{new Item(-1, 0)});
		when(configManager.getRSProfileKey()).thenReturn(PROFILE);
		when(pathfinderConfig.getBankSnapshot()).thenReturn(new Item[]{new Item(-1, 0)});
		BankSnapshotService service = service();
		service.bankOpened(bank, true);
		service.persist();
		verify(configManager).setConfiguration(GROUP, PROFILE, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT, "empty");
		service.forget();
		when(configManager.getRSProfileConfiguration(GROUP, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT)).thenReturn("empty");
		service.restore();
		assertTrue(service.isKnown());
		assertTrue(service.isRestored());
		verify(pathfinderConfig).setBankSnapshot(new Item[0]);
	}

	@Test
	public void nothingIsStagedWhenTheSettingIsOff()
	{
		rememberBank = false;
		when(bank.getItems()).thenReturn(ITEMS);
		BankSnapshotService service = service();
		service.bankOpened(bank, true);
		service.persist();
		verify(configManager, never()).setConfiguration(anyString(), anyString(), anyString(), any());
		verify(configManager, never()).getRSProfileKey();
	}

	@Test
	public void restoreFillsInOnlyBeforeTheLiveBankAndTheLiveBankSupersedesIt()
	{
		when(configManager.getRSProfileConfiguration(GROUP, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT)).thenReturn("995:100");
		BankSnapshotService service = service();
		service.restore();
		assertTrue(service.isKnown());
		assertTrue(service.isRestored());
		verify(pathfinderConfig).setBankSnapshot(new Item[]{new Item(995, 100)});

		when(bank.getItems()).thenReturn(ITEMS);
		when(configManager.getRSProfileKey()).thenReturn(PROFILE);
		assertTrue("the first live bank replaces restored contents and refreshes routes", service.bankOpened(bank, true));
		assertFalse(service.isRestored());

		service.restore();
		verify(configManager).getRSProfileConfiguration(GROUP, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT);
	}

	@Test
	public void restoreIsSkippedWhenTheSettingIsOff()
	{
		rememberBank = false;
		BankSnapshotService service = service();
		service.restore();
		assertFalse(service.isKnown());
		assertTrue(service.needsSync());
		verify(configManager, never()).getRSProfileConfiguration(anyString(), anyString());
	}

	@Test
	public void logoutPersistsThenForgets()
	{
		when(bank.getItems()).thenReturn(ITEMS);
		when(configManager.getRSProfileKey()).thenReturn(PROFILE);
		when(pathfinderConfig.getBankSnapshot()).thenReturn(ITEMS);
		BankSnapshotService service = service();
		service.bankOpened(bank, true);
		service.forget();
		verify(configManager).setConfiguration(GROUP, PROFILE, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT, "995:100,2434:3");
		verify(pathfinderConfig).clearBank();
		assertFalse(service.isKnown());
		assertFalse(service.isRestored());
	}

	@Test
	public void turningTheSettingOffDropsTheStoredSnapshotAndRestoredKnowledge()
	{
		when(configManager.getRSProfileConfiguration(GROUP, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT)).thenReturn("995:100");
		BankSnapshotService service = service();
		service.restore();
		assertTrue("the knowledge came from the snapshot: dropped with it", service.forgetStored());
		verify(configManager).unsetRSProfileConfiguration(GROUP, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT);
		verify(pathfinderConfig).clearBank();
		assertFalse(service.isKnown());

		when(bank.getItems()).thenReturn(ITEMS);
		when(configManager.getRSProfileKey()).thenReturn(PROFILE);
		service.bankOpened(bank, true);
		assertFalse("live knowledge stays", service.forgetStored());
		assertTrue(service.isKnown());
	}

	@Test
	public void turningTheSettingOnSavesALiveBankAtOnce()
	{
		when(bank.getItems()).thenReturn(ITEMS);
		when(configManager.getRSProfileKey()).thenReturn(PROFILE);
		when(pathfinderConfig.getBankSnapshot()).thenReturn(ITEMS);
		rememberBank = false;
		BankSnapshotService service = service();
		service.bankOpened(bank, true);
		rememberBank = true;
		service.rememberNow(true);
		verify(configManager).setConfiguration(GROUP, PROFILE, BankSnapshotService.CONFIG_KEY_BANK_SNAPSHOT, "995:100,2434:3");
	}
}
