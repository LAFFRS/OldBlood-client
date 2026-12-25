package net.runelite.client.plugins.oldblood;

import com.google.inject.Guice;
import com.google.inject.testing.fieldbinder.Bind;
import com.google.inject.testing.fieldbinder.BoundFieldModule;
import java.awt.Canvas;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.Hooks;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.input.MouseListener;
import net.runelite.client.input.MouseManager;
import static org.junit.Assert.assertEquals;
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

@RunWith(MockitoJUnitRunner.Silent.class)
public class OldBloodLoginTickTest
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

	@Before
	public void before()
	{
		Guice.createInjector(BoundFieldModule.of(this)).injectMembers(this);
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		when(client.getCanvasWidth()).thenReturn(965); // the title is 100 in
	}

	private MouseEvent press(int x, int y)
	{
		ArgumentCaptor<MouseListener> listener = ArgumentCaptor.forClass(MouseListener.class);
		plugin.startUp();
		verify(mouseManager).registerMouseListener(anyInt(), listener.capture());
		return listener.getValue().mousePressed(new MouseEvent(new Canvas(), MouseEvent.MOUSE_PRESSED, 0, 0, x, y, 1, false, MouseEvent.BUTTON1));
	}

	@Test
	public void theTickStopsTheMovingBackgroundAndIsRemembered()
	{
		assertTrue(press(113, 480).isConsumed());
		verify(configManager).setConfiguration("oldbloodlogin", "movingBackground", false);
	}

	@Test
	public void tickingItAgainTurnsItOn()
	{
		when(configManager.getConfiguration("oldbloodlogin", "movingBackground")).thenReturn("false");
		press(113, 480);
		verify(configManager).setConfiguration("oldbloodlogin", "movingBackground", true);
	}

	/** A first run: the plugin presses the terms screen's Accept itself, under the opening film. */
	@Test
	public void acceptingTheTermsForThePlayerDoesNotEndTheFilm() throws Exception
	{
		ArgumentCaptor<MouseListener> listener = ArgumentCaptor.forClass(MouseListener.class);
		plugin.startUp();
		verify(mouseManager).registerMouseListener(anyInt(), listener.capture());
		Canvas canvas = new Canvas();
		List<Boolean> consumed = new ArrayList<>();
		canvas.addMouseListener(new java.awt.event.MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				consumed.add(listener.getValue().mousePressed(e).isConsumed());
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				consumed.add(listener.getValue().mouseReleased(e).isConsumed());
			}
		});
		when(client.getCanvas()).thenReturn(canvas);
		when(client.getLoginIndex()).thenReturn(OldBloodLoginPlugin.TERMS);
		GameStateChanged title = new GameStateChanged();
		title.setGameState(GameState.LOGIN_SCREEN);
		plugin.onGameStateChanged(title);
		plugin.onBeforeRender(null);
		SwingUtilities.invokeAndWait(() -> { });
		assertEquals(Arrays.asList(false, false), consumed);
		// the player's own click does end it
		assertTrue(listener.getValue().mousePressed(new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, 0, 0, 400, 300, 1, false, MouseEvent.BUTTON1)).isConsumed());
		plugin.shutDown();
	}

	private boolean painted(BufferedImage canvas)
	{
		Graphics2D g = canvas.createGraphics();
		g.setColor(Color.PINK);
		g.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
		Hooks.oldBloodTitlePainter.accept(g);
		g.dispose();
		return canvas.getRGB(3, 3) != Color.PINK.getRGB();
	}

	private void state(GameState state)
	{
		when(client.getGameState()).thenReturn(state);
		GameStateChanged event = new GameStateChanged();
		event.setGameState(state);
		plugin.onGameStateChanged(event);
	}

	/** The login box would stand at "Connecting to server..." while a first visit's files are fetched. */
	@Test
	public void theLoadingScreenCoversALongLoginOnly() throws Exception
	{
		when(client.getCanvasHeight()).thenReturn(503);
		BufferedImage canvas = new BufferedImage(965, 503, BufferedImage.TYPE_INT_RGB);
		plugin.startUp();
		state(GameState.LOGGING_IN);
		state(GameState.LOADING);
		assertFalse("at once", painted(canvas));
		Thread.sleep(600);
		assertTrue("a long login", painted(canvas));
		state(GameState.LOGGED_IN);
		assertFalse("in the game", painted(canvas));
		state(GameState.LOADING); // walking into the next part of the world
		Thread.sleep(600);
		assertFalse("while playing", painted(canvas));
		plugin.shutDown();
	}

	@Test
	public void clicksElsewhereGoToTheGame()
	{
		assertFalse(press(400, 300).isConsumed());
		verify(configManager, never()).setConfiguration(any(), any(), (Object) any());
	}
}
