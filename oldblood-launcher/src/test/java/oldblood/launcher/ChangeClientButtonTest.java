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

	@Test
	public void aRememberedCustomClientIsAnnouncedWithABigChangeClient() throws Exception
	{
		ClientChoice.remember(Launcher.SETTINGS, ClientChoice.CUSTOM);
		Launcher.changer.newStart();
		try
		{
			JPanel panel = Launcher.progressPanel();
			int small = Launcher.change.getPreferredSize().height;
			java.awt.Font before = Launcher.change.getFont();
			Launcher.customWait(true);
			assertEquals("Starting the Custom Client...", Launcher.label.getText());
			assertEquals("Change client", Launcher.change.getText());
			assertTrue(Launcher.change.isVisible() && Launcher.change.isEnabled());
			assertTrue("a real button now", Launcher.change.isBorderPainted() && Launcher.change.isContentAreaFilled());
			assertTrue(Launcher.change.getFont().isBold() && Launcher.change.getFont().getSize() > before.getSize());
			assertTrue("bigger than the small entry", Launcher.change.getPreferredSize().height >= small + 10);
			save(panel, "progress-custom-wait");
			int width = panel.getPreferredSize().width;
			int middle = Launcher.change.getX() + Launcher.change.getWidth() / 2;
			assertTrue("in the middle, not tucked in the corner: " + middle + " of " + width, Math.abs(middle - (width - 28) / 2) <= 2);

			Launcher.change.doClick(0);
			assertNull("the remembered Custom client is forgotten at once", ClientChoice.remembered(Launcher.SETTINGS));
			assertTrue(Launcher.changer.take());
			assertEquals("You will be asked in a moment", Launcher.change.getText());

			// and back to the small entry for the Standard client's download
			panel = Launcher.progressPanel();
			Launcher.customWait(true);
			Launcher.customWait(false);
			assertFalse(Launcher.change.isBorderPainted() || Launcher.change.isContentAreaFilled());
			assertEquals(small, Launcher.change.getPreferredSize().height);
		}
		finally
		{
			ClientChoice.remember(Launcher.SETTINGS, null);
			Launcher.changer.take();
		}
	}
}
