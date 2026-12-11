package gps;

import java.awt.Font;
import java.util.ResourceBundle;
import java.util.regex.Pattern;
import javax.swing.JLabel;
import javax.swing.plaf.basic.BasicHTML;
import net.runelite.client.ui.FontManager;
import org.junit.Test;

import static org.junit.Assert.fail;

public class SidebarTextTest
{
	@Test
	public void sharedSidebarTextCanDisplayInTheBundledTooltipAndPanelFonts() throws Exception
	{
		var messages = ResourceBundle.getBundle("gps.sidebar");
		var placeholder = Pattern.compile("%[ds]");
		for (String face : new String[]{"runescape.ttf", "runescape_small.ttf"})
		{
			Font font;
			try (var stream = FontManager.class.getResourceAsStream(face))
			{
				font = Font.createFont(Font.TRUETYPE_FONT, stream);
			}
			for (String key : messages.keySet())
			{
				String template = messages.getString(key);
				Object[] samples = placeholder.matcher(template).results()
					.map(match -> "%s".equals(match.group()) ? "Varrock teleport" : 3).toArray();
				String text = PanelWidgets.sidebarText(key, samples);
				if (text.contains("<"))
				{
					if (!BasicHTML.isHTMLString(text)) text = "<html>" + text + "</html>";
					var doc = BasicHTML.createHTMLView(new JLabel(), text).getDocument();
					text = doc.getText(0, doc.getLength());
				}
				int missing = font.canDisplayUpTo(text);
				if (missing >= 0) fail(String.format("%s cannot display U+%04X in %s", face, text.codePointAt(missing), key));
			}
		}
	}
}
