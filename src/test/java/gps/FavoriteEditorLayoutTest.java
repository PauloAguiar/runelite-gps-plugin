package gps;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class FavoriteEditorLayoutTest
{
	@Test
	public void validationFitsAt225Pixels() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> exerciseEditor(225));
	}

	@Test
	public void validationFitsAt242Pixels() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> exerciseEditor(242));
	}

	private static void exerciseEditor(int width)
	{
		ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
		when(plugin.getGpsConfig()).thenReturn(new ShortestPathConfig() { });
		when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
		when(plugin.getLastKnownPlayerLocation()).thenReturn(WorldPointUtil.UNDEFINED);
		ShortestPathPanel panel = new ShortestPathPanel(plugin);
		panel.setSize(width, 760);
		layoutPanel(panel);

		IconActionLabel heart = find(panel, IconActionLabel.class, c -> PanelWidgets.sidebarText("favoritePosition").equals(c.getToolTipText()));
		JButton save = find(panel, JButton.class, c -> "Save".equals(c.getText()));
		JTextField name = find(panel, JTextField.class, c -> PanelWidgets.sidebarText("favoriteName").equals(c.getToolTipText()));
		JTextField position = find(panel, JTextField.class, c -> PanelWidgets.sidebarText("coordinates").equals(c.getToolTipText()));
		open(heart);
		layoutPanel(panel);
		List<String> clipped = new ArrayList<>();
		save.doClick(0);
		checkMessage(panel, "missingName", clipped);
		name.setText("My bank");
		save.doClick(0);
		checkMessage(panel, "missingPosition", clipped);
		position.setText("invalid");
		position.postActionEvent();
		JLabel error = checkMessage(panel, "invalidPosition", clipped);
		verify(plugin, never()).tryAddFavoriteDestination(anyString(), anyInt());

		position.setText("3221 3218");
		save.doClick(0);
		checkMessage(panel, "favoriteLimit", clipped, ChoiceStore.FAVORITES_LIMIT);
		assertEquals("My bank", name.getText());
		assertEquals("3221 3218", position.getText());

		name.setText("Existing bank");
		int tile = WorldPointUtil.packWorldPoint(3221, 3218, 0);
		when(plugin.tryAddFavoriteDestination("Existing bank", tile)).thenReturn(true);
		name.postActionEvent();
		verify(plugin).tryAddFavoriteDestination("Existing bank", tile);
		open(heart);
		assertEquals("", name.getText());
		assertFalse("A new favourite starts without the previous error", error.isVisible());
		assertTrue("Clipped at " + width + "px: " + clipped, clipped.isEmpty());
	}

	private static JLabel checkMessage(ShortestPathPanel panel, String key, List<String> clipped, Object... values)
	{
		layoutPanel(panel);
		String message = PanelWidgets.sidebarText(key, values);
		JLabel label = find(panel, JLabel.class, c -> c.isVisible() && c.getText() != null && c.getText().contains(message));
		Rectangle visible = label.getVisibleRect();
		if (label.getPreferredSize().width > visible.width || label.getPreferredSize().height > visible.height)
			clipped.add(key + " needs " + label.getPreferredSize() + ", visible " + visible);
		return label;
	}

	private static void open(IconActionLabel heart)
	{
		heart.dispatchEvent(new MouseEvent(heart, MouseEvent.MOUSE_PRESSED, 0, 0, 1, 1, 1, false, MouseEvent.BUTTON1));
	}

	private static void layoutPanel(Container panel)
	{
		// The test panel has no window peer to deliver Swing's deferred validation pass.
		descendants(panel).forEach(Component::invalidate);
		layout(panel);
	}

	private static void layout(Container parent)
	{
		parent.doLayout();
		for (Component child : parent.getComponents())
			if (child instanceof Container) layout((Container) child);
	}

	private static Stream<Component> descendants(Component component)
	{
		if (!(component instanceof Container)) return Stream.of(component);
		return Stream.concat(Stream.of(component), Arrays.stream(((Container) component).getComponents()).flatMap(FavoriteEditorLayoutTest::descendants));
	}

	private static <T extends JComponent> T find(Container root, Class<T> type, Predicate<T> matches)
	{
		return descendants(root).filter(type::isInstance).map(type::cast).filter(matches).findFirst().orElseThrow(AssertionError::new);
	}
}
