package gps;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.ui.ColorScheme;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Panel series P2: the configuration sections' header chips, out of the panel class. The
 * seconds chip reads in the route cards' sign convention (a preference of +15 s ranks as if
 * 15 s cheaper, shown as a green minus); the balloon and spirit-tree chips summarise the
 * section state in a word. The sections' controls are built from the config items they bind
 * (label = the item's name, tooltip = its description), so the keys they name must exist.
 */
public class ConfigSectionsViewTest
{
	@Test
	public void theBiasChipUsesTheCardsSignConvention()
	{
		assertEquals("neutral", ConfigSectionsView.biasChip(0));
		assertEquals("−15s", ConfigSectionsView.biasChip(15));
		assertEquals("+15s", ConfigSectionsView.biasChip(-15));
		assertEquals(ColorScheme.LIGHT_GRAY_COLOR, ConfigSectionsView.biasColor(0));
		assertEquals(ColorScheme.PROGRESS_COMPLETE_COLOR, ConfigSectionsView.biasColor(15));
		assertEquals(ColorScheme.PROGRESS_INPROGRESS_COLOR, ConfigSectionsView.biasColor(-15));
	}

	@Test
	public void theBalloonChipSaysOffOnOrLowLogs()
	{
		assertEquals("off", ConfigSectionsView.balloonState(false, true));
		assertEquals("on", ConfigSectionsView.balloonState(true, false));
		assertEquals("low logs", ConfigSectionsView.balloonState(true, true));
	}

	@Test
	public void theSpiritTreeChipSaysAllOnNoneOrTheCount()
	{
		assertEquals("all", ConfigSectionsView.spiritTreeState(false, true, 3));
		assertEquals("on", ConfigSectionsView.spiritTreeState(true, false, 0));
		assertEquals("none", ConfigSectionsView.spiritTreeState(true, true, 0));
		assertEquals("2 planted", ConfigSectionsView.spiritTreeState(true, true, 2));
	}

	@Test
	public void everyKeyTheSectionsBindIsAHiddenConfigItemWithLabelAndTooltip() throws Exception
	{
		// The sections name their items by key string, so a typo would only surface when a player
		// expands the section: scan the source for every bound key and resolve each one.
		String source = new String(Files.readAllBytes(Paths.get("src/main/java/gps/ConfigSectionsView.java")),
			StandardCharsets.UTF_8);
		Matcher keys = Pattern.compile("(?:toggle|spinner|item)\\(\"(\\w+)\"").matcher(source);
		Set<String> bound = new TreeSet<>();
		while (keys.find())
		{
			bound.add(keys.group(1));
		}
		assertTrue("the sections bind " + bound.size() + " keys; expected the house, bank, balloon, sailing and tree items",
			bound.size() >= 20);
		for (String key : bound)
		{
			ConfigItem item = TestConfigKeys.item(key);
			assertNotNull(key + " is not a config item", item);
			assertEquals(key, item.keyName());
			assertTrue(key + " shows in the panel, so it stays hidden from RuneLite's config panel", item.hidden());
			assertFalse(key + " needs a name: it is the checkbox label", item.name().isEmpty());
			assertFalse(key + " needs a description: it is the tooltip", item.description().isEmpty());
		}
	}

	@Test
	public void theConfigNamesAreThePanelLabels()
	{
		assertEquals("Use my house for routes", TestConfigKeys.item("usePoh").name());
		assertEquals("Warn below", TestConfigKeys.item("balloonLogWarningThreshold").name());
		assertEquals("Keep sailing while at the helm", TestConfigKeys.item("sailingKeepSailing").name());
	}

	@Test
	public void savedHousesOfferTheRescanActionWithoutTheInactivePreviewToggle() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getGpsConfig()).thenReturn(mock(ShortestPathConfig.class));
			when(plugin.configItem(anyString())).thenAnswer(call -> TestConfigKeys.item(call.getArgument(0)));
			Runnable refresh = () -> { };
			ConfigSectionsView view = new ConfigSectionsView(plugin, refresh, refresh);
			Component header = view.sections().get(0).getComponent(0);
			header.dispatchEvent(new MouseEvent(header, MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, 1, false));
			String preview = TestConfigKeys.item("pohSmartDetect").name();
			assertTrue(button(view.sections().get(0), preview) instanceof JCheckBox);

			when(plugin.hasConfirmedHouse()).thenReturn(true);
			when(plugin.isPohScanned()).thenReturn(true);
			JPanel saved = view.sections().get(0);
			assertNull("A confirmed house has no passive preview", button(saved, preview));
			AbstractButton rescan = button(saved, "Rescan my house");
			assertTrue(rescan instanceof JButton);
			rescan.doClick(0);
			verify(plugin).rescanPoh();
		});
	}

	private static AbstractButton button(Container parent, String text)
	{
		for (Component child : parent.getComponents())
		{
			if (child instanceof AbstractButton)
			{
				AbstractButton control = (AbstractButton) child;
				if (control.getText() != null && control.getText().contains(text)) return control;
			}
			if (child instanceof Container)
			{
				AbstractButton found = button((Container) child, text);
				if (found != null) return found;
			}
		}
		return null;
	}

}
