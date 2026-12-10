package gps;

import java.awt.Component;
import java.awt.Container;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.BadLocationException;
import javax.swing.text.View;
import org.junit.Test;

import static gps.transport.parser.TsvParser.resourceRows;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Panel series P5: the status banner's decision table, out of the panel class. Nothing while
 * calculating or while a route reaches; every route stopping short says why (unlocks you lack,
 * or no known route); nothing found for a target hints at a broader mode unless already in All;
 * an empty list after arrival says arrived (or already there); otherwise no destination is set.
 */
public class NoticesViewTest
{
	@Test
	public void everyNoticeCanDisplayItsTitleInstructionsAndAction() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			for (String[] row : resourceRows("/notice-text.tsv"))
			{
				String key = row[0];
				assertReadable(key, NoticesView.warning(key, row.length > 3 ? () -> { } : null));
			}
		});
	}

	private static void assertReadable(String key, Container parent)
	{
		for (Component child : parent.getComponents())
		{
			String text = null;
			if (child instanceof JLabel) text = ((JLabel) child).getText();
			if (child instanceof AbstractButton) text = ((AbstractButton) child).getText();
			if (text != null && !text.isEmpty())
			{
				// Swing decodes HTML entities before painting. Check what the player sees, including bold text.
				View view = (View) ((JComponent) child).getClientProperty(BasicHTML.propertyKey);
				if (view != null)
				{
					try
					{
						text = view.getDocument().getText(0, view.getDocument().getLength());
					}
					catch (BadLocationException e)
					{
						throw new AssertionError(e);
					}
				}
				int missing = child.getFont().canDisplayUpTo(text);
				if (missing >= 0)
				{
					throw new AssertionError(String.format("%s: %s cannot draw U+%04X in %s",
						key, child.getFont().getFontName(), text.codePointAt(missing), text));
				}
			}
			if (child instanceof Container) assertReadable(key, (Container) child);
		}
	}

	@Test
	public void nothingWhileCalculatingOrWhenARouteReaches()
	{
		assertNull(NoticesView.status(true, false, false, false, true, false, false, false));
		assertNull(NoticesView.status(false, true, false, false, true, false, false, false));
	}

	@Test
	public void everyRouteStoppingShortSaysWhy()
	{
		NoticesView.Status unlocks = NoticesView.status(false, true, true, true, true, false, false, false);
		assertEquals(NoticesView.Kind.WARNING, unlocks.kind);
		assertTrue(unlocks.text.startsWith("<b>Not reachable with what you have.</b>"));
		NoticesView.Status unknown = NoticesView.status(false, true, true, false, true, false, false, false);
		assertTrue(unknown.text.startsWith("<b>No known route to this destination.</b>"));
	}

	@Test
	public void nothingFoundPointsToTheGearDisclosureUnlessAlreadyExploringMissingItems()
	{
		NoticesView.Status owned = NoticesView.status(false, false, false, false, true, false, false, false);
		assertEquals(NoticesView.Kind.WARNING, owned.kind);
		assertTrue(owned.text.contains("If I brought different gear"));
		NoticesView.Status all = NoticesView.status(false, false, false, false, true, false, false, true);
		assertFalse(all.text.contains("If I brought different gear"));
	}

	@Test
	public void arrivalAndNoDestination()
	{
		NoticesView.Status arrived = NoticesView.status(false, false, false, false, false, true, false, false);
		assertEquals(NoticesView.Kind.OK, arrived.kind);
		assertEquals("Arrived at your destination.", arrived.text);
		assertEquals("You're already at your destination.",
			NoticesView.status(false, false, false, false, false, true, true, false).text);
		NoticesView.Status none = NoticesView.status(false, false, false, false, false, false, false, false);
		assertEquals(NoticesView.Kind.INFO, none.kind);
		assertTrue(none.text.startsWith("<b>No destination set.</b>"));
	}
}
