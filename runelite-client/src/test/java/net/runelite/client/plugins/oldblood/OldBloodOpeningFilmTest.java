package net.runelite.client.plugins.oldblood;

import com.google.inject.Guice;
import com.google.inject.testing.fieldbinder.Bind;
import com.google.inject.testing.fieldbinder.BoundFieldModule;
import java.awt.Canvas;
import java.awt.event.MouseEvent;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.input.MouseListener;
import net.runelite.client.input.MouseManager;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.MockitoJUnitRunner;

/** The dragon film opens the first start of each day, and any key or click ends it. */
@RunWith(MockitoJUnitRunner.Silent.class)
public class OldBloodOpeningFilmTest
{
	@Mock
	@Bind
	private Client client;
	@Mock
	@Bind
	private ClientThread clientThread;
	@Mock
	@Bind
	private MouseManager mouseManager;
	@Mock
	@Bind
	private net.runelite.client.input.KeyManager keyManager;
	@Mock
	@Bind
	private ConfigManager configManager;
	@Inject
	private OldBloodLoginPlugin plugin;

	private final java.awt.image.BufferedImage canvas = new java.awt.image.BufferedImage(965, 503, java.awt.image.BufferedImage.TYPE_INT_RGB);

	@Before
	public void before()
	{
		Guice.createInjector(BoundFieldModule.of(this)).injectMembers(this);
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		when(client.getCanvasWidth()).thenReturn(965);
		when(client.getCanvasHeight()).thenReturn(503);
	}

	private void reachLoginScreen()
	{
		net.runelite.api.events.GameStateChanged event = new net.runelite.api.events.GameStateChanged();
		event.setGameState(GameState.LOGIN_SCREEN);
		plugin.onGameStateChanged(event);
	}

	private MouseListener mouse()
	{
		ArgumentCaptor<MouseListener> listener = ArgumentCaptor.forClass(MouseListener.class);
		plugin.startUp();
		verify(mouseManager).registerMouseListener(anyInt(), listener.capture());
		return listener.getValue();
	}

	private static MouseEvent click()
	{
		return new MouseEvent(new Canvas(), MouseEvent.MOUSE_PRESSED, 0, 0, 400, 300, 1, false, MouseEvent.BUTTON1);
	}

	@Test
	public void onceADayByThisPcsOwnDate()
	{
		java.time.LocalDate day = java.time.LocalDate.of(2026, 12, 24);
		assertTrue(OldBloodOpeningFilm.isDue(day, null));
		assertFalse(OldBloodOpeningFilm.isDue(day, "2026-12-24"));
		assertTrue(OldBloodOpeningFilm.isDue(day.plusDays(1), "2026-12-24"));
	}

	@Test
	public void theFirstStartPlaysItAndRemembersTheDayAndAClickEndsIt()
	{
		String today = java.time.LocalDate.now().toString();
		MouseListener mouse = mouse();
		reachLoginScreen();
		verify(configManager, org.mockito.Mockito.timeout(5000)).setConfiguration("oldbloodlogin", "openingFilmDay", today);
		assertTrue("the click is the film's", mouse.mousePressed(click()).isConsumed());
		assertTrue("and so is its release", mouse.mouseReleased(click()).isConsumed());
		reachLoginScreen(); // after logging out
		org.mockito.Mockito.verify(client, org.mockito.Mockito.times(1)).getMusicVolume();
	}

	@Test
	public void notAgainThatDay()
	{
		when(configManager.getConfiguration("oldbloodlogin", "openingFilmDay")).thenReturn(java.time.LocalDate.now().toString());
		MouseListener mouse = mouse();
		reachLoginScreen();
		assertFalse(mouse.mousePressed(click()).isConsumed());
	}

	@Test
	public void notForAStillLoginScreen()
	{
		when(configManager.getConfiguration("oldbloodlogin", "movingBackground")).thenReturn("false");
		MouseListener mouse = mouse();
		reachLoginScreen();
		assertFalse(mouse.mousePressed(click()).isConsumed());
		verify(configManager, never()).setConfiguration(any(), any(), (Object) any());
	}

	/** The whole film, silent: it covers the canvas, burns open from the middle and is gone. */
	@Test
	public void itBurnsAwayFromTheMiddle() throws Exception
	{
		OldBloodOpeningFilm film = new OldBloodOpeningFilm(765, 503, OldBloodLoginPlugin.class::getResourceAsStream, () -> 0.0, () -> {});
		film.start();
		boolean middleFirst = false;
		String pictures = System.getProperty("openingPictures");
		long end = System.currentTimeMillis() + 15000;
		for (int i = 0; film.isPlaying() && System.currentTimeMillis() < end; i++)
		{
			java.awt.Graphics2D g = canvas.createGraphics();
			g.setColor(java.awt.Color.GREEN);
			g.fillRect(0, 0, 965, 503);
			film.paint(g, 965, 503);
			g.dispose();
			int green = java.awt.Color.GREEN.getRGB();
			middleFirst |= canvas.getRGB(482, 251) == green && canvas.getRGB(2, 2) != green;
			if (pictures != null && i % 5 == 0)
			{
				javax.imageio.ImageIO.write(canvas, "png", new java.io.File(pictures, String.format("%04d.png", i)));
			}
			Thread.sleep(40);
		}
		assertFalse(film.isPlaying());
		assertTrue(middleFirst);
	}

	@Test
	public void aMissingFilmIsNoFilm() throws Exception
	{
		OldBloodOpeningFilm film = new OldBloodOpeningFilm(765, 503, name -> null, () -> 1.0, () -> {});
		film.start();
		for (int i = 0; film.isPlaying() && i < 100; i++)
		{
			Thread.sleep(20);
		}
		assertFalse(film.isPlaying());
	}
}
