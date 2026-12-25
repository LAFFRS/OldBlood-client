/*
 * Copyright (c) 2026, OldBlood
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.oldblood;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.math.BigInteger;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.swing.ImageIcon;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.IndexedSprite;
import net.runelite.api.SpritePixels;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.Hooks;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.oldblood.LoadingScene;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.ImageUtil;

/**
 * The OldBlood login screen: the game's own title screen and login box, on the OldBlood art
 * (oldblood/art/login-screen.png), moving once {@link OldBloodLoginMovie} runs, with the OldBlood logo
 * (oldblood/art/login-logo.png, swappable by itself) painted on top. The game's logo is hidden
 * (blanked, and painted over with the art each frame) and its animated fire is off, since the art has no braziers. The welcome screen ("Welcome to
 * RuneScape", New User / Existing User) and the first-run terms screen (Accept / Decline, Jagex's text)
 * are skipped straight to the username/password box, and the
 * world switcher button is painted over and can't be clicked: OldBlood has one world. Always on (hidden).
 * The first start of each day opens with {@link OldBloodOpeningFilm}; any key or click ends it.
 */
@Slf4j
@PluginDescriptor(
	name = "OldBlood Login Screen",
	description = "The OldBlood login screen",
	hidden = true
)
public class OldBloodLoginPlugin extends Plugin
{
	/** The game's title screen area. */
	static final int TITLE_W = 765;
	static final int TITLE_H = 503;
	/** The game's own logos, hidden: the art has the OldBlood logo. */
	private static final int[] LOGOS = {SpriteID.LOGO, SpriteID.LOGO_OSRS};
	/**
	 * Where revision 243 keeps the title-screen logo once loaded (class br, field ct, an IndexedSprite):
	 * it is loaded before plugins start, so the sprite overrides above come too late for it.
	 */
	static final String LOGO_CLASS = "br";
	static final String LOGO_FIELD = "ct";

	/** Revision 243's login screen number (class by, field cg, stored times LOGIN_INDEX_MUL). */
	static final String LOGIN_INDEX_CLASS = "by";
	static final String LOGIN_INDEX_FIELD = "cg";
	static final int LOGIN_INDEX_MUL = -1968146077;
	/** The game's three login message lines (class by), set when skipping the welcome screen. */
	static final String[] LOGIN_MESSAGE_FIELDS = {"cx", "cu", "cf"};
	static final int WELCOME = 0;
	static final int CREDENTIALS = 2;
	/** The game's first-run terms of use / privacy / EULA screen (Jagex's text; meaningless on OldBlood). */
	static final int TERMS = 12;
	/** Its Accept button's centre, in title-screen coordinates. */
	static final int TERMS_ACCEPT_X = 304;
	static final int TERMS_ACCEPT_Y = 310;
	/** The world switcher button, in title-screen coordinates (bottom left). */
	static final Rectangle WORLD_BUTTON = new Rectangle(0, 438, 150, TITLE_H - 438);
	/** The game's logo, in title-screen coordinates: covered with the art under it, then the OldBlood logo. */
	static final Rectangle GAME_LOGO = new Rectangle(190, 0, 385, 166);

	/** The game's login box and music button, in title-screen coordinates: they show through the moving picture. */
	static final Rectangle LOGIN_BOX = new Rectangle(202, 170, 360, 201);
	/** How far in the login box's rounded corners start, row by row from its top (its foot is the same upside down). */
	private static final int[] LOGIN_BOX_CORNERS = {44, 32, 25, 20, 17, 15, 12, 11, 10, 9, 8, 6, 6, 5, 5, 4, 4, 4, 3, 3, 3};
	static final Shape MUSIC_BUTTON = new RoundRectangle2D.Float(725, 463, 36, 36, 8, 8);

	/** "Moving background": within WORLD_BUTTON, whose clicks never reach the game. */
	static final Rectangle MOVING_TICK = new Rectangle(0, 463, 150, 36);
	private static final String CONFIG_GROUP = "oldbloodlogin";
	private static final String MOVING_KEY = "movingBackground";
	/** The day (this PC's date) the opening film last played. */
	static final String OPENING_DAY_KEY = "openingFilmDay";
	/** What is left of the key or click that ended the film (its release, its letter) is not for the login box. */
	private static final long SWALLOW_MS = 400;

	/** The OldBlood logo is fitted in the middle of here, whatever its shape: above the login box, inside GAME_LOGO. */
	private static final Rectangle LOGO_AREA = new Rectangle(192, 7, 380, 154);

	@Inject
	private MouseManager mouseManager;

	@Inject
	private KeyManager keyManager;

	/** The moving login screen's scenes, in playing order: the same as the browser's. login-screen.png is the first one's first picture. */
	static final List<String> SCENES = List.of("login-emberfall-lagoon", "login-emberfall-cave", "login-willows", "login-dragons");

	private final OldBloodLoginMovie movie = new OldBloodLoginMovie(TITLE_W, TITLE_H, loginBoxShape(), MUSIC_BUTTON,
		SCENES.stream().<Supplier<InputStream>>map(name -> () -> OldBloodLoginPlugin.class.getResourceAsStream(name + ".frames"))
			.collect(Collectors.toList()));

	/** A login that is loaded at once shows no loading screen. */
	private static final long LOADING_WAIT_MS = 500;
	private GameState lastState;
	/** Since when the world is loading after a login, or 0. */
	private volatile long worldLoadingSince;
	private volatile LoadingScene loadingScene;

	private volatile OldBloodOpeningFilm film;
	/** Once a start: logging out doesn't show it again. */
	private boolean filmConsidered;
	private volatile long filmSkippedAt;
	/** The terms screen's Accept is being pressed for the player: that click isn't theirs, and ends no film. */
	private boolean acceptingTerms;

	private final KeyListener filmSkipper = new KeyListener()
	{
		@Override
		public boolean isEnabledOnLoginScreen()
		{
			return true;
		}

		@Override
		public void keyPressed(KeyEvent e)
		{
			if (skipFilm() || justSkipped())
			{
				e.consume();
			}
		}

		@Override
		public void keyTyped(KeyEvent e)
		{
			if (justSkipped())
			{
				e.consume();
			}
		}

		@Override
		public void keyReleased(KeyEvent e)
		{
		}
	};

	private BufferedImage scaledArt;
	private BufferedImage worldButtonCover;
	private BufferedImage logoCover;
	private BufferedImage oldBloodLogo;
	private BufferedImage tickOn;
	private BufferedImage tickOff;
	private long termsClickedAt;

	private final MouseAdapter worldButtonBlocker = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			if (acceptingTerms)
			{
				return e;
			}
			if (skipFilm() || justSkipped())
			{
				return consume(e);
			}
			if (onWorldButton(e) && MOVING_TICK.contains(e.getX() - titleLeft(), e.getY()))
			{
				boolean moving = !isMoving();
				configManager.setConfiguration(CONFIG_GROUP, MOVING_KEY, moving);
				clientThread.invoke(() -> moveOrStop(client.getGameState()));
			}
			return onWorldButton(e) || justSkipped() ? consume(e) : e;
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			return !acceptingTerms && (onWorldButton(e) || justSkipped()) ? consume(e) : e;
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			return onWorldButton(e) || justSkipped() ? consume(e) : e;
		}
	};

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ConfigManager configManager;

	private SpritePixels background;
	private SpritePixels blank;

	@Override
	protected void startUp()
	{
		mouseManager.registerMouseListener(0, worldButtonBlocker);
		keyManager.registerKeyListener(filmSkipper);
		Hooks.oldBloodTitlePainter = this::paintTitle;
		clientThread.invoke(() ->
		{
			apply();
			moveOrStop(client.getGameState());
		});
	}

	@Override
	protected void shutDown()
	{
		mouseManager.unregisterMouseListener(worldButtonBlocker);
		keyManager.unregisterKeyListener(filmSkipper);
		Hooks.oldBloodTitlePainter = null;
		movie.stop();
		stopFilm();
		stopLoadingScene();
		clientThread.invoke(() ->
		{
			for (int id : LOGOS)
			{
				client.getSpriteOverrides().remove(id);
			}
			client.setLoginScreen(null);
			client.setShouldRenderLoginScreenFire(true);
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		moveOrStop(event.getGameState());
		if (event.getGameState() != GameState.LOADING)
		{
			stopLoadingScene();
		}
		else if (onTitleScreen(lastState))
		{
			worldLoadingSince = System.currentTimeMillis();
		}
		lastState = event.getGameState();
		if (event.getGameState() == GameState.STARTING || event.getGameState() == GameState.LOGIN_SCREEN)
		{
			apply();
		}
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		if (client.getGameState() == GameState.LOGIN_SCREEN && client.getLoginIndex() == TERMS)
		{
			acceptTerms();
			return;
		}
		if (client.getGameState() == GameState.LOGIN_SCREEN && client.getLoginIndex() == WELCOME)
		{
			skipWelcome();
		}
	}

	/** The login box's outline, a pixel generous. */
	static Shape loginBoxShape()
	{
		Rectangle box = LOGIN_BOX;
		Area shape = new Area();
		int rows = LOGIN_BOX_CORNERS.length;
		for (int i = 0; i < rows; i++)
		{
			int in = LOGIN_BOX_CORNERS[i] - 1;
			shape.add(new Area(new Rectangle(box.x + in, box.y + i, box.width - 2 * in, box.height - 2 * i)));
		}
		return shape;
	}

	/** The player's choice on the login screen, remembered: moving scenes (the default) or their still picture. */
	private boolean isMoving()
	{
		return !"false".equals(configManager.getConfiguration(CONFIG_GROUP, MOVING_KEY));
	}

	static boolean onTitleScreen(GameState state)
	{
		return state == GameState.LOGIN_SCREEN || state == GameState.LOGIN_SCREEN_AUTHENTICATOR || state == GameState.LOGGING_IN;
	}

	/** The picture moves on the login screen only: entering the game stops it and frees its memory. */
	private void moveOrStop(GameState state)
	{
		if (onTitleScreen(state) && isMoving())
		{
			movie.start();
		}
		else
		{
			movie.stop();
		}
		if (!onTitleScreen(state))
		{
			stopFilm();
		}
		else if (!filmConsidered)
		{
			filmConsidered = true;
			openWithFilm(LocalDate.now());
		}
	}

	/** At the first start of a day only, and not for a player who wants the login screen still. */
	private void openWithFilm(LocalDate today)
	{
		if (!isMoving() || !OldBloodOpeningFilm.isDue(today, configManager.getConfiguration(CONFIG_GROUP, OPENING_DAY_KEY)))
		{
			return;
		}
		double volume = Math.max(0, Math.min(1, client.getMusicVolume() / 255.0));
		film = new OldBloodOpeningFilm(TITLE_W, TITLE_H, OldBloodLoginPlugin.class::getResourceAsStream, () -> volume,
			() -> configManager.setConfiguration(CONFIG_GROUP, OPENING_DAY_KEY, today.toString()));
		film.start();
	}

	private void stopFilm()
	{
		OldBloodOpeningFilm playing = film;
		if (playing != null)
		{
			playing.stop();
			film = null;
		}
	}

	/** Ends the film if it covers the login screen. */
	private boolean skipFilm()
	{
		OldBloodOpeningFilm playing = film;
		if (playing == null || !playing.isCovering())
		{
			return false;
		}
		filmSkippedAt = System.currentTimeMillis();
		playing.stop();
		return true;
	}

	private boolean justSkipped()
	{
		return System.currentTimeMillis() - filmSkippedAt < SWALLOW_MS;
	}

	/** From the welcome screen straight to the username/password box. */
	private void skipWelcome()
	{
		try
		{
			Class<?> login = Class.forName(LOGIN_INDEX_CLASS, false, client.getClass().getClassLoader());
			String[] lines = {"", "Enter your username/email & password.", ""};
			for (int i = 0; i < LOGIN_MESSAGE_FIELDS.length; i++)
			{
				Field line = login.getDeclaredField(LOGIN_MESSAGE_FIELDS[i]);
				line.setAccessible(true);
				line.set(null, lines[i]);
			}
			Field index = login.getDeclaredField(LOGIN_INDEX_FIELD);
			index.setAccessible(true);
			index.setInt(null, storedLoginIndex(CREDENTIALS));
		}
		catch (ReflectiveOperationException | RuntimeException | LinkageError e)
		{
			log.debug("unable to skip the welcome screen", e);
		}
	}

	/**
	 * Presses the terms screen's Accept button for the player, so the game records it the way it always
	 * does (and won't ask again); then the welcome screen is skipped to the username/password box.
	 */
	private void acceptTerms()
	{
		long now = System.currentTimeMillis();
		if (now - termsClickedAt < 1000)
		{
			return;
		}
		termsClickedAt = now;
		java.awt.Canvas canvas = client.getCanvas();
		if (canvas == null)
		{
			return;
		}
		int x = titleLeft() + TERMS_ACCEPT_X;
		int y = TERMS_ACCEPT_Y;
		if (client.isStretchedEnabled())
		{
			java.awt.Dimension real = client.getRealDimensions();
			java.awt.Dimension shown = client.getStretchedDimensions();
			if (real != null && shown != null && real.width > 0 && real.height > 0)
			{
				x = x * shown.width / real.width;
				y = y * shown.height / real.height;
			}
		}
		int cx = x;
		int cy = y;
		javax.swing.SwingUtilities.invokeLater(() ->
		{
			long t = System.currentTimeMillis();
			acceptingTerms = true;
			try
			{
				canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, t, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, cx, cy, 1, false, MouseEvent.BUTTON1));
				canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_RELEASED, t + 1, 0, cx, cy, 1, false, MouseEvent.BUTTON1));
			}
			finally
			{
				acceptingTerms = false;
			}
		});
		log.debug("accepted the game's first-run terms screen");
	}

	/** The value the game stores for login screen number n (it keeps n times the inverse of its multiplier). */
	static int storedLoginIndex(int n)
	{
		BigInteger mod = BigInteger.ONE.shiftLeft(32);
		BigInteger inverse = BigInteger.valueOf(LOGIN_INDEX_MUL).mod(mod).modInverse(mod);
		return BigInteger.valueOf(n).multiply(inverse).intValue();
	}

	private boolean onWorldButton(MouseEvent e)
	{
		if (client.getGameState() != GameState.LOGIN_SCREEN)
		{
			return false;
		}
		int x = e.getX() - titleLeft();
		return WORLD_BUTTON.contains(x, e.getY());
	}

	private static MouseEvent consume(MouseEvent e)
	{
		e.consume();
		return e;
	}

	/** Where the 765-wide title screen starts across the game area (it is centred when resizable). */
	private int titleLeft()
	{
		return Math.max(0, (client.getCanvasWidth() - TITLE_W) / 2);
	}

	private void stopLoadingScene()
	{
		worldLoadingSince = 0;
		LoadingScene scene = loadingScene;
		loadingScene = null;
		if (scene != null)
		{
			scene.close();
		}
	}

	/**
	 * After a login the game first fetches the files of the place it puts the player in: a moment, but many seconds on
	 * a PC's first visit. It leaves the login box standing at "Connecting to server..." for as long, as if it were
	 * stuck, so the loading screen covers it.
	 */
	private boolean paintLoading(Graphics2D g)
	{
		long since = worldLoadingSince;
		if (since == 0 || client.getGameState() != GameState.LOADING || System.currentTimeMillis() - since < LOADING_WAIT_MS)
		{
			return false;
		}
		LoadingScene scene = loadingScene;
		if (scene == null)
		{
			scene = loadingScene = new LoadingScene();
		}
		scene.paint(g, client.getCanvasWidth(), client.getCanvasHeight(), "Loading the world",
			"The first visit takes a little longer", -1);
		return true;
	}

	/** Each frame on the title screen: the moving picture, or the still art over the game's logo and world switcher button. */
	private void paintTitle(Graphics2D g)
	{
		if (paintLoading(g))
		{
			return;
		}
		BufferedImage cover = worldButtonCover;
		BufferedImage logo = logoCover;
		GameState state = client.getGameState();
		if (cover == null || logo == null || !onTitleScreen(state))
		{
			return;
		}
		int left = titleLeft();
		g.drawImage(logo, left + GAME_LOGO.x, GAME_LOGO.y, null);
		if (state == GameState.LOGIN_SCREEN)
		{
			g.drawImage(cover, left + WORLD_BUTTON.x, WORLD_BUTTON.y, null);
		}
		movie.paint(g, left);
		g.drawImage(oldBloodLogo, left + (TITLE_W - oldBloodLogo.getWidth()) / 2, LOGO_AREA.y + (LOGO_AREA.height - oldBloodLogo.getHeight()) / 2, null);
		if (state == GameState.LOGIN_SCREEN)
		{
			paintMovingTick(g, left, isMoving() ? tickOn : tickOff);
		}
		OldBloodOpeningFilm playing = film;
		if (playing != null)
		{
			playing.paint(g, client.getCanvasWidth(), client.getCanvasHeight());
		}
	}

	/** The "Moving background" tick, as on the browser's login screen, in the world switcher button's place. */
	static void paintMovingTick(Graphics2D g, int left, BufferedImage tick)
	{
		Font font = g.getFont();
		Color color = g.getColor();
		int x = left + MOVING_TICK.x + 5;
		g.drawImage(tick, x, MOVING_TICK.y + (MOVING_TICK.height - tick.getHeight()) / 2, null);
		x += tick.getWidth() + 6;
		int y = MOVING_TICK.y + 23;
		g.setFont(FontManager.getRunescapeBoldFont());
		g.setColor(Color.BLACK);
		g.drawString("Moving background", x + 1, y + 1);
		g.setColor(Color.YELLOW);
		g.drawString("Moving background", x, y);
		g.setFont(font);
		g.setColor(color);
	}

	private void apply()
	{
		try
		{
			if (background == null)
			{
				BufferedImage art = ImageUtil.loadImageResource(OldBloodLoginPlugin.class, "login-screen.png");
				scaledArt = cover(art, TITLE_W, TITLE_H);
				logoCover = scaledArt.getSubimage(GAME_LOGO.x, GAME_LOGO.y, GAME_LOGO.width, GAME_LOGO.height);
				worldButtonCover = scaledArt.getSubimage(WORLD_BUTTON.x, WORLD_BUTTON.y, WORLD_BUTTON.width, WORLD_BUTTON.height);
				oldBloodLogo = fit(ImageUtil.loadImageResource(OldBloodLoginPlugin.class, "login-logo.png"), LOGO_AREA.width, LOGO_AREA.height);
				tickOn = ImageUtil.loadImageResource(OldBloodLoginPlugin.class, "login-tick-on.png");
				tickOff = ImageUtil.loadImageResource(OldBloodLoginPlugin.class, "login-tick-off.png");
				background = ImageUtil.getImageSpritePixels(scaledArt, client);
				blank = ImageUtil.getImageSpritePixels(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), client);
			}
			for (int id : LOGOS)
			{
				client.getSpriteOverrides().put(id, blank);
			}
			hideLoadedLogo();
			client.setShouldRenderLoginScreenFire(false);
			client.setLoginScreen(background);
		}
		catch (RuntimeException e)
		{
			log.warn("unable to set the OldBlood login screen", e);
		}
	}

	/** Makes the already-loaded title logo fully transparent (palette index 0). */
	private void hideLoadedLogo()
	{
		try
		{
			Field f = Class.forName(LOGO_CLASS, false, client.getClass().getClassLoader()).getDeclaredField(LOGO_FIELD);
			f.setAccessible(true);
			Object logo = f.get(null);
			if (logo instanceof IndexedSprite && ((IndexedSprite) logo).getPixels() != null)
			{
				Arrays.fill(((IndexedSprite) logo).getPixels(), (byte) 0);
			}
		}
		catch (ReflectiveOperationException | RuntimeException | LinkageError e)
		{
			log.debug("no title logo to hide", e);
		}
	}

	/** The picture scaled to lie whole within w x h, unstretched. */
	static BufferedImage fit(BufferedImage image, int w, int h)
	{
		double scale = Math.min(w / (double) image.getWidth(), h / (double) image.getHeight());
		int sw = (int) Math.round(image.getWidth() * scale);
		int sh = (int) Math.round(image.getHeight() * scale);
		BufferedImage out = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.drawImage(new ImageIcon(image.getScaledInstance(sw, sh, Image.SCALE_AREA_AVERAGING)).getImage(), 0, 0, null);
		g.dispose();
		return out;
	}

	/**
	 * The picture scaled to fill w x h without stretching: the sides are trimmed evenly, and only the
	 * bottom (the floor) when it is too tall, so the sky behind the logo stays.
	 */
	static BufferedImage cover(BufferedImage art, int w, int h)
	{
		double scale = Math.max(w / (double) art.getWidth(), h / (double) art.getHeight());
		int sw = (int) Math.ceil(art.getWidth() * scale);
		int sh = (int) Math.ceil(art.getHeight() * scale);
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(art, (w - sw) / 2, 0, sw, sh, null);
		g.dispose();
		return out;
	}
}
