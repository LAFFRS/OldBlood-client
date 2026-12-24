package net.runelite.client.plugins.oldblood;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class OldBloodLoginMovieTest
{
	private static final int W = 120;
	private static final int H = 80;
	private static final RoundRectangle2D BOX = new RoundRectangle2D.Float(40, 30, 40, 30, 4, 4);
	private static final Rectangle MUSIC = new Rectangle(105, 65, 10, 10);

	private static byte[] picture(Color color, String format, int w, int h) throws IOException
	{
		BufferedImage image = new BufferedImage(w, h, format.equals("png") ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		g.setColor(color);
		g.fillRect(0, 0, w, h);
		g.dispose();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, format, out);
		return out.toByteArray();
	}

	private static byte[] pack(byte[]... pictures) throws IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		DataOutputStream data = new DataOutputStream(out);
		data.writeInt(pictures.length);
		for (byte[] picture : pictures)
		{
			data.writeInt(picture.length);
			data.write(picture);
		}
		return out.toByteArray();
	}

	/** A scene of one colour, as long as a real one has to be. */
	private static byte[] scene(Color color) throws IOException
	{
		byte[][] pictures = new byte[2 * OldBloodLoginMovie.FADE_FRAMES + 1][];
		Arrays.fill(pictures, picture(color, "jpg", W, H));
		return pack(pictures);
	}

	private static OldBloodLoginMovie movie(byte[]... scenes) throws IOException
	{
		return new OldBloodLoginMovie(W, H, BOX, MUSIC,
			Arrays.stream(scenes).<java.util.function.Supplier<InputStream>>map(s -> () -> s == null ? null : new ByteArrayInputStream(s))
				.collect(java.util.stream.Collectors.toList()));
	}

	private static boolean near(int rgb, Color color)
	{
		Color c = new Color(rgb);
		return Math.abs(c.getRed() - color.getRed()) < 12 && Math.abs(c.getGreen() - color.getGreen()) < 12 && Math.abs(c.getBlue() - color.getBlue()) < 12;
	}

	/** Paints the still (grey) and then the movie, as each frame of the game does, until it is alone on screen. */
	private static boolean paintUntilShown(OldBloodLoginMovie movie, BufferedImage screen) throws InterruptedException
	{
		for (int i = 0; i < 400; i++)
		{
			Graphics2D g = screen.createGraphics();
			g.setColor(Color.GRAY);
			g.fillRect(0, 0, screen.getWidth(), screen.getHeight());
			boolean shown = movie.paint(g, 20);
			assertEquals("the game's graphics are left where they were", 0, g.getTransform().getTranslateX(), 0);
			assertEquals(null, g.getClip());
			g.dispose();
			if (shown)
			{
				return true;
			}
			Thread.sleep(10);
		}
		return false;
	}

	@Test
	public void movesRoundTheLoginBoxAndStops() throws Exception
	{
		OldBloodLoginMovie movie = movie(scene(Color.RED), null, scene(Color.BLUE));
		BufferedImage screen = new BufferedImage(W + 40, H, BufferedImage.TYPE_INT_RGB);
		assertFalse("the still is used before it starts", movie.paint(screen.createGraphics(), 20));
		movie.start();
		assertTrue(paintUntilShown(movie, screen));
		assertTrue("the login box shows through", near(screen.getRGB(20 + 60, 45), Color.GRAY));
		assertTrue("the music button shows through", near(screen.getRGB(20 + 110, 70), Color.GRAY));
		assertTrue("nothing is painted beside the title", near(screen.getRGB(5, 5), Color.GRAY));
		// The missing scene is left out: red fades to blue and back.
		boolean red = false;
		boolean between = false;
		boolean blue = false;
		boolean redAgain = false;
		for (int i = 0; i < 1200 && !redAgain; i++)
		{
			paintUntilShown(movie, screen);
			int rgb = screen.getRGB(30, 70);
			red |= near(rgb, Color.RED);
			between |= red && new Color(rgb).getRed() > 80 && new Color(rgb).getBlue() > 80;
			blue |= between && near(rgb, Color.BLUE);
			redAgain = blue && near(rgb, Color.RED);
			Thread.sleep(5);
		}
		assertTrue("one scene fades into the next, and round again", redAgain);

		movie.stop();
		assertFalse(movie.isRunning());
		assertFalse("the still again", movie.paint(screen.createGraphics(), 20));
		movie.start();
		assertTrue("and back after logging out", paintUntilShown(movie, screen));
		movie.stop();
	}

	private static byte[][] repeat(byte[] picture)
	{
		byte[][] pictures = new byte[2 * OldBloodLoginMovie.FADE_FRAMES + 1][];
		Arrays.fill(pictures, picture);
		return pictures;
	}

	@Test
	public void anyTroubleKeepsTheStillAndIsNotRetried() throws Exception
	{
		byte[] good = picture(Color.RED, "jpg", W, H);
		byte[][] bad = {
			null,
			{0, 0},
			{0, 0, 0, 0},
			pack(good),
			pack(repeat(new byte[]{1, 2, 3})),
			pack(repeat(picture(Color.RED, "jpg", 50, 50))),
			Arrays.copyOf(scene(Color.RED), 4000),
		};
		for (byte[] frames : bad)
		{
			AtomicInteger opened = new AtomicInteger();
			OldBloodLoginMovie movie = new OldBloodLoginMovie(W, H, BOX, MUSIC, List.of(() ->
			{
				opened.incrementAndGet();
				return frames == null ? null : new ByteArrayInputStream(frames);
			}));
			movie.start();
			for (int i = 0; i < 300 && movie.isRunning(); i++)
			{
				Thread.sleep(10);
			}
			assertFalse(movie.isRunning());
			assertFalse(movie.paint(new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB).createGraphics(), 0));
			movie.start();
			assertFalse(movie.isRunning());
			assertEquals(1, opened.get());
		}
	}

	@Test
	public void theBundledScenesAreWhole() throws Exception
	{
		for (String name : OldBloodLoginPlugin.SCENES)
		{
			for (byte[] frame : OldBloodLoginMovie.readFrames(OldBloodLoginPlugin.class.getResourceAsStream(name + ".frames")))
			{
				BufferedImage image = ImageIO.read(new ByteArrayInputStream(frame));
				assertEquals(OldBloodLoginPlugin.TITLE_W, image.getWidth());
				assertEquals(OldBloodLoginPlugin.TITLE_H, image.getHeight());
			}
		}
	}

	@Test
	public void aLogoOfAnyShapeIsFittedWhole() throws Exception
	{
		assertNotNull(ImageIO.read(OldBloodLoginPlugin.class.getResource("login-logo.png")));
		BufferedImage wide = OldBloodLoginPlugin.fit(new BufferedImage(1000, 250, BufferedImage.TYPE_INT_ARGB), 380, 154);
		assertEquals(380, wide.getWidth());
		assertEquals(95, wide.getHeight());
		BufferedImage tall = OldBloodLoginPlugin.fit(new BufferedImage(300, 308, BufferedImage.TYPE_INT_ARGB), 380, 154);
		assertEquals(150, tall.getWidth());
		assertEquals(154, tall.getHeight());
	}
}
