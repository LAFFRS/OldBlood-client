package oldblood.launcher;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** The choosing box without a screen: what its buttons answer, and pictures of it in build/chooser to look at. */
public class ChooserPanelTest
{
	private final List<ClientChoice.Answer> answers = new ArrayList<>();

	private static void save(ChooserPanel panel, String name) throws Exception
	{
		BufferedImage image = panel.picture();
		assertTrue("as wide as the banner", image.getWidth() >= 440 && image.getWidth() < 520);
		assertTrue("a small box", image.getHeight() > 300 && image.getHeight() < 520);
		File dir = new File(System.getProperty("oldblood.chooser.pictures", "build/chooser"));
		dir.mkdirs();
		ImageIO.write(image, "png", new File(dir, name + ".png"));
	}

	@Test
	public void buttonsAnswerWithTheTick() throws Exception
	{
		ChooserPanel panel = new ChooserPanel(answers::add);
		panel.offer(null, null, false);
		assertEquals("Standard Client", panel.standard.getText());
		assertEquals("Custom Client (Alpha Release)", panel.custom.getText());
		assertEquals("Remember my choice", panel.remember.getText());
		assertTrue(panel.custom.isEnabled());
		assertFalse(panel.remember.isSelected());
		assertFalse(panel.message.isVisible());
		save(panel, "chooser");

		panel.standard.doClick(0);
		panel.remember.setSelected(true);
		panel.custom.doClick(0);
		assertEquals(2, answers.size());
		assertFalse(answers.get(0).custom);
		assertFalse(answers.get(0).remember);
		assertTrue(answers.get(1).custom);
		assertTrue(answers.get(1).remember);
	}

	@Test
	public void notWindowsGreysTheCustomButton() throws Exception
	{
		ChooserPanel panel = new ChooserPanel(answers::add);
		panel.offer(null, CustomClient.WINDOWS_ONLY, false);
		assertFalse(panel.custom.isEnabled());
		assertTrue(panel.standard.isEnabled());
		assertTrue(panel.customLine.getText().contains("Windows only."));
		panel.custom.doClick(0);
		assertTrue("a greyed button answers nothing", answers.isEmpty());
		save(panel, "chooser-not-windows");
	}

	@Test
	public void aFailureIsOneLineAndStandardStaysOnOffer() throws Exception
	{
		ChooserPanel panel = new ChooserPanel(answers::add);
		assertFalse(panel.busy());
		panel.working("Getting the Custom Client ready...");
		assertTrue("closing the window now stops the fetch and quits", panel.busy());
		assertFalse(panel.standard.isEnabled());
		assertFalse(panel.custom.isEnabled());
		save(panel, "chooser-working");

		panel.offer(CustomClient.NO_DOWNLOAD, null, true);
		assertFalse("closing the window now is the box's X: the launcher quits", panel.busy());
		assertTrue(panel.standard.isEnabled());
		assertTrue(panel.remember.isSelected());
		assertTrue(panel.message.isVisible());
		assertTrue(panel.message.getText().contains("could not be downloaded"));
		save(panel, "chooser-failed");
	}
}
