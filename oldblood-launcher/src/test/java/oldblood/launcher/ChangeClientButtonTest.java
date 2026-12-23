package oldblood.launcher;

import java.io.File;
import javax.imageio.ImageIO;
import javax.swing.JPanel;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * "Change client" as it sits in the launcher's window, without a window: there when a choice is
 * remembered, and what a press does and says. Pictures in build/chooser. The launcher's folder is
 * build/test-home here (oldblood.home, see build.gradle.kts), never the real one.
 */
public class ChangeClientButtonTest
{
	private static void save(JPanel panel, String name) throws Exception
	{
		File dir = new File(System.getProperty("oldblood.chooser.pictures", "build/chooser"));
		dir.mkdirs();
		ImageIO.write(ChooserPanel.picture(panel), "png", new File(dir, name + ".png"));
	}

	@Test
	public void staysWhileARememberedChoiceIsFollowedAndAPressAsksNowOrNextTime() throws Exception
	{
		assertTrue("the test folder, not the player's", Launcher.SETTINGS.getPath().contains("test-home"));

		ClientChoice.remember(Launcher.SETTINGS, null);
		Launcher.progressPanel();
		assertFalse("nothing remembered: nothing to change", Launcher.change.isVisible());

		// a remembered Standard client, before its start has begun
		ClientChoice.remember(Launcher.SETTINGS, ClientChoice.STANDARD);
		JPanel panel = Launcher.progressPanel();
		Launcher.label.setText("Downloading the game... 40%");
		assertTrue(Launcher.change.isVisible());
		assertTrue(Launcher.change.isEnabled());
		assertEquals("Change client", Launcher.change.getText());
		save(panel, "progress-change-client");

		Launcher.change.doClick(0);
		assertNull("forgotten at once", ClientChoice.remembered(Launcher.SETTINGS));
		assertEquals("You will be asked in a moment", Launcher.change.getText());
		assertTrue(Launcher.changer.asked());
		assertFalse("the game does not start: the box comes first", Launcher.changer.beginStart());
		assertTrue(Launcher.changer.take());

		// remembered again, and this time the game is starting already
		ClientChoice.remember(Launcher.SETTINGS, ClientChoice.STANDARD);
		panel = Launcher.progressPanel();
		Launcher.label.setText("Starting OldBlood...");
		assertTrue(Launcher.changer.beginStart());
		assertTrue("still there while the game is coming up", Launcher.change.isVisible() && Launcher.change.isEnabled());
		Launcher.change.doClick(0);
		assertNull(ClientChoice.remembered(Launcher.SETTINGS));
		assertEquals("You will be asked next time", Launcher.change.getText());
		assertFalse(Launcher.changer.asked());
		save(panel, "progress-next-time");
	}
}
