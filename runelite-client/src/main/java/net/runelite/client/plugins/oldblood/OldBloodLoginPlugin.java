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

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.math.BigInteger;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.Arrays;
import javax.inject.Inject;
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
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.util.ImageUtil;

/**
 * The OldBlood login screen: the game's own title screen and login box, on the OldBlood art
 * (oldblood/art/login-screen.png, which has the OldBlood logo in it). The game's logo is hidden
 * (blanked, and painted over with the art each frame) and its animated fire is off, since the art has no braziers. The welcome screen ("Welcome to
 * RuneScape", New User / Existing User) and the first-run terms screen (Accept / Decline, Jagex's text)
 * are skipped straight to the username/password box, and the
 * world switcher button is painted over and can't be clicked: OldBlood has one world. Always on (hidden).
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
	/** The game's logo, in title-screen coordinates: covered with the art (and its OldBlood logo) under it. */
	static final Rectangle GAME_LOGO = new Rectangle(190, 0, 385, 166);

	@Inject
	private MouseManager mouseManager;

	private BufferedImage scaledArt;
	private BufferedImage worldButtonCover;
	private BufferedImage logoCover;
	private long termsClickedAt;

	private final MouseAdapter worldButtonBlocker = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			return onWorldButton(e) ? consume(e) : e;
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			return onWorldButton(e) ? consume(e) : e;
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			return onWorldButton(e) ? consume(e) : e;
		}
	};

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	private SpritePixels background;
	private SpritePixels blank;

	@Override
	protected void startUp()
	{
		mouseManager.registerMouseListener(0, worldButtonBlocker);
		Hooks.oldBloodTitlePainter = this::paintTitle;
		clientThread.invoke(this::apply);
	}

	@Override
	protected void shutDown()
	{
		mouseManager.unregisterMouseListener(worldButtonBlocker);
		Hooks.oldBloodTitlePainter = null;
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
			canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, t, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, cx, cy, 1, false, MouseEvent.BUTTON1));
			canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_RELEASED, t + 1, 0, cx, cy, 1, false, MouseEvent.BUTTON1));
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

	/** Each frame on the title screen: cover the world switcher button with the art under it. */
	private void paintTitle(Graphics2D g)
	{
		BufferedImage cover = worldButtonCover;
		BufferedImage logo = logoCover;
		GameState state = client.getGameState();
		if (cover == null || logo == null || (state != GameState.LOGIN_SCREEN && state != GameState.LOGIN_SCREEN_AUTHENTICATOR
			&& state != GameState.LOGGING_IN))
		{
			return;
		}
		int left = titleLeft();
		g.drawImage(logo, left + GAME_LOGO.x, GAME_LOGO.y, null);
		if (state == GameState.LOGIN_SCREEN)
		{
			g.drawImage(cover, left + WORLD_BUTTON.x, WORLD_BUTTON.y, null);
		}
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

	/**
	 * The picture scaled to fill w x h without stretching: the sides are trimmed evenly, and only the
	 * bottom (the floor) when it is too tall, so the logo at the top stays whole.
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
