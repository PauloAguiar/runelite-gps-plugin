package gps;

import gps.transport.TransportType;
import gps.transport.TransportLoader;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.config.ConfigManager;
import org.junit.Test;
import static gps.WorldPointUtil.packWorldPoint;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class FossilTravelTest {
	private final Client client = mock(Client.class);
	private final Player player = mock(Player.class);
	private final WorldView view = mock(WorldView.class);
	private final ConfigManager profiles = mock(ConfigManager.class);
	private final FossilTravel evidence = new FossilTravel(client, profiles);
	private final Map<String, Integer> saved = new HashMap<>();
	private String profile = "Alice";
	private int tick = 5;

	public FossilTravelTest() {
		when(client.getLocalPlayer()).thenReturn(player);
		when(player.getWorldView()).thenReturn(view);
		when(view.getId()).thenReturn(WorldView.TOPLEVEL);
		when(client.getWorldView(WorldView.TOPLEVEL)).thenReturn(view);
		when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS));
		when(client.getTickCount()).thenAnswer(c -> tick);
		when(profiles.getRSProfileKey()).thenAnswer(c -> profile);
		when(profiles.getRSProfileConfiguration("gps", "discoveredMushtrees", Integer.class)).thenAnswer(c -> saved.get(profile));
		doAnswer(c -> saved.put(profile, c.getArgument(2))).when(profiles).setRSProfileConfiguration(eq("gps"), eq("discoveredMushtrees"), anyInt());
		stand(3200, 3200, 0);
	}

	private void stand(int x, int y, int plane) {
		int regionX = x & ~63, regionY = y & ~63;
		when(view.getBaseX()).thenReturn(regionX);
		when(view.getBaseY()).thenReturn(regionY);
		when(view.getPlane()).thenReturn(plane);
		when(player.getLocalLocation()).thenReturn(new LocalPoint((x - regionX) * 128 + 64,
			(y - regionY) * 128 + 64, WorldView.TOPLEVEL));
	}

	@Test
	public void eachTreeIsDiscoveredIndependentlyAndRestoredForItsCharacter() {
		assertEquals(0, evidence.observe());
		evidence.mushtreeMenu();
		assertEquals(0, evidence.observe());
		stand(3765, 3879, 1);
		evidence.mushtreeMenu();
		assertEquals(1, evidence.observe());
		stand(3760, 3758, 0);
		assertEquals(3, evidence.observe());
		stand(3676, 3755, 0);
		evidence.mushtreeMenu();
		assertEquals(7, evidence.observe());
		tick += 10;
		stand(3676, 3871, 0);
		assertEquals(7, evidence.observe());
		evidence.mushtreeMenu();
		assertEquals(15, evidence.observe());
		profile = "Bob";
		evidence.reset();
		evidence.restore();
		assertEquals(0, evidence.observe());
		profile = "Alice";
		evidence.reset();
		evidence.restore();
		assertEquals(15, evidence.observe());
		when(client.getWorldType()).thenReturn(EnumSet.noneOf(WorldType.class));
		assertEquals(0, evidence.observe());
	}

	@Test
	public void pendantNeedsARealTripAndCanBeUnbound() {
		var click = mock(MenuOptionClicked.class);
		when(click.getItemId()).thenReturn(net.runelite.api.gameval.ItemID.NECKLACE_OF_DIGSITE_1);
		when(click.getMenuOption()).thenReturn("Rub");
		evidence.menu(click);
		stand(3763, 3869, 1);
		assertEquals(0, evidence.observe());
		evidence.pendantMessage("You have not yet unlocked that destination.");
		assertEquals(0, evidence.observe());
		tick += 20;
		assertEquals(0, evidence.observe());
		stand(3200, 3200, 0);
		evidence.menu(click);
		evidence.pendantMessage("Your Digsite Pendant crumbles to dust.");
		stand(3763, 3869, 1);
		assertEquals(16, evidence.observe());
		when(click.getMenuAction()).thenReturn(MenuAction.WIDGET_TARGET_ON_GAME_OBJECT);
		when(click.getId()).thenReturn(ObjectID.FOSSIL_LAB_NECKLACE_ENCHANTER);
		evidence.menu(click);
		assertEquals(0, evidence.observe());
		var text = mock(Widget.class);
		when(text.getText()).thenReturn("The necklace glows brightly. It seems to<br>bind its magic to this place.");
		when(client.getWidget(InterfaceID.Objectbox.TEXT)).thenReturn(text);
		assertEquals(16, evidence.observe());
		evidence.reset();
		stand(3200, 3200, 0);
		assertEquals(0, evidence.observe());
	}

	@Test
	public void onlyTheAffectedResourceEdgesRequireTheseUnlocks() {
		Set<Integer> treeBits = new java.util.HashSet<>();
		Set<String> pendantSources = new java.util.HashSet<>();
		for (var edges : TransportLoader.loadAllFromResources().values()) for (var edge : edges) {
			int bit = FossilTravel.required(edge);
			if (edge.getType() == TransportType.MAGIC_MUSHTREE) treeBits.add(bit);
			else if (bit != 0) {
				assertEquals(packWorldPoint(3763, 3869, 1), edge.getDestination());
				assertEquals(16, bit);
				pendantSources.add(HostedHouse.isRoute(edge) ? "host" : edge.getType() == TransportType.TELEPORTATION_ITEM ? "carried" : "own");
			}
		}
		assertEquals(Set.of(1, 2, 4, 8), treeBits);
		assertEquals(Set.of("carried", "own", "host"), pendantSources);
	}
}
