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
package net.runelite.client.oldblood;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import lombok.extern.slf4j.Slf4j;

/**
 * The loading screen's picture, as in the browser: a scene from the game that fades into the next, the OldBlood logo,
 * a tip, and what is being loaded with its bar. The words and the bar are there from the first paint; the pictures are
 * read by a thread of their own and appear when they are ready, so nothing waits for them.
 */
@Slf4j
public class LoadingScene implements AutoCloseable
{
	static final List<String> PICTURES = List.of("emberfall-lagoon", "verzik", "sailing", "dragons", "emberfall-cave",
		"glacor", "river-swim", "hueycoatl", "canifis-fog", "harbour");
	private static final String LOGO = "/net/runelite/client/plugins/oldblood/login-logo.png";

	private static final Color DARK = new Color(0x0b0a09);
	private static final Color TITLE = new Color(0xd2a24c);
	private static final Color TIP = new Color(0xefe6d3);
	private static final Color LINE = new Color(0xc9bda5);
	private static final Color BAR = new Color(0xc08a35);
	private static final Color BAR_BACK = new Color(239, 230, 211, 41);
	private static final float[] SHADE_AT = {0f, 0.42f, 0.74f, 1f};
	private static final Color[] SHADE = {new Color(8, 7, 6, 107), new Color(8, 7, 6, 71), new Color(8, 7, 6, 209), new Color(8, 7, 6, 245)};

	private static final double PICTURE_FADE = 0.9;
	private static final double TIP_FADE = 0.35;
	private static final int TIPS_A_PICTURE = 2;

	/** A picture, and the same one at the size it is painted. */
	private static class Picture
	{
		private final BufferedImage whole;
		private BufferedImage fitted;

		private Picture(BufferedImage whole)
		{
			this.whole = whole;
		}

		/** Scaled to fill w x h without stretching. */
		private BufferedImage filling(int w, int h)
		{
			double scale = Math.max(w / (double) whole.getWidth(), h / (double) whole.getHeight());
			return at(w, h, (int) Math.ceil(whole.getWidth() * scale), (int) Math.ceil(whole.getHeight() * scale), BufferedImage.TYPE_INT_RGB);
		}

		private BufferedImage wide(int w)
		{
			int h = Math.max(1, Math.round(whole.getHeight() * (w / (float) whole.getWidth())));
			return at(w, h, w, h, BufferedImage.TYPE_INT_ARGB);
		}

		private BufferedImage at(int w, int h, int sw, int sh, int type)
		{
			if (fitted == null || fitted.getWidth() != w || fitted.getHeight() != h)
			{
				fitted = new BufferedImage(w, h, type);
				Graphics2D g = fitted.createGraphics();
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				g.drawImage(whole, (w - sw) / 2, (h - sh) / 2, sw, sh, null);
				g.dispose();
			}
			return fitted;
		}
	}

	private final Thread reader = new Thread(this::read, "OldBlood loading screen");
	private final long startedAt = System.nanoTime();
	private volatile LoadingTips tips;
	private volatile Picture logo;
	private volatile Picture picture;
	private volatile Picture before;
	private volatile long pictureSince;

	public LoadingScene()
	{
		reader.setDaemon(true);
		reader.start();
	}

	/** Lets go of the pictures. */
	@Override
	public void close()
	{
		reader.interrupt();
	}

	private void read()
	{
		try
		{
			LoadingTips read = LoadingTips.load();
			List<String> shuffled = new ArrayList<>(read.getTips());
			Collections.shuffle(shuffled);
			tips = new LoadingTips(read.getTitle(), read.getSecondsEach(), shuffled);
			logo = picture(LOGO);
			List<String> names = new ArrayList<>(PICTURES);
			Collections.shuffle(names);
			for (int i = 0; !Thread.interrupted(); i++)
			{
				Picture next = picture("loading/" + names.get(i % names.size()) + ".jpg");
				if (next != null)
				{
					before = picture;
					pictureSince = System.nanoTime();
					picture = next;
				}
				Thread.sleep(read.getSecondsEach() * 1000L * TIPS_A_PICTURE);
			}
		}
		catch (InterruptedException e)
		{
			log.debug("the loading screen is done");
		}
		catch (RuntimeException | OutOfMemoryError e)
		{
			log.warn("the loading screen goes on without its pictures", e);
		}
	}

	private static Picture picture(String name)
	{
		try (InputStream in = LoadingScene.class.getResourceAsStream(name))
		{
			BufferedImage image = in == null ? null : ImageIO.read(in);
			return image == null ? null : new Picture(image);
		}
		catch (IOException e)
		{
			log.debug("no loading picture {}", name, e);
			return null;
		}
	}

	private static double since(long then)
	{
		return (System.nanoTime() - then) / 1e9;
	}

	/**
	 * Paints it over w x h.
	 *
	 * @param progress 0 to 1, or less than 0 when nobody knows: the bar then runs to and fro
	 */
	public void paint(Graphics2D onto, int w, int h, String left, String right, double progress)
	{
		Graphics2D g = (Graphics2D) onto.create();
		try
		{
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setColor(DARK);
			g.fillRect(0, 0, w, h);
			paintPictures(g, w, h);
			g.setPaint(new LinearGradientPaint(0, 0, 0, h, SHADE_AT, SHADE));
			g.fillRect(0, 0, w, h);
			paintLogo(g, w, h);
			paintFoot(g, w, h, left, right, progress);
		}
		finally
		{
			g.dispose();
		}
	}

	private void paintPictures(Graphics2D g, int w, int h)
	{
		Picture now = picture;
		if (now == null)
		{
			return;
		}
		double sharp = Math.max(1, g.getTransform().getScaleX());
		int pw = (int) Math.ceil(w * sharp);
		int ph = (int) Math.ceil(h * sharp);
		float in = (float) Math.min(1, since(pictureSince) / PICTURE_FADE);
		Picture old = before;
		if (in < 1 && old != null)
		{
			g.drawImage(old.filling(pw, ph), 0, 0, w, h, null);
		}
		else if (old != null)
		{
			before = null;
		}
		faded(g, in, () -> g.drawImage(now.filling(pw, ph), 0, 0, w, h, null));
	}

	private void paintLogo(Graphics2D g, int w, int h)
	{
		Picture art = logo;
		if (art == null)
		{
			return;
		}
		double sharp = Math.max(1, g.getTransform().getScaleX());
		int lw = (int) Math.min(Math.min(w * 0.46, h * 0.78), 560);
		BufferedImage image = art.wide((int) Math.ceil(lw * sharp));
		g.drawImage(image, (w - lw) / 2, (int) (h * 0.07), lw, (int) Math.round(image.getHeight() / sharp), null);
	}

	private void paintFoot(Graphics2D g, int w, int h, String left, String right, double progress)
	{
		int fw = (int) Math.min(w * 0.84, 760);
		int x = (w - fw) / 2;
		int y = h - (int) Math.max(h * 0.07, 20) - 6;

		Shape all = g.getClip();
		Shape bar = new RoundRectangle2D.Float(x, y, fw, 6, 6, 6);
		g.setColor(BAR_BACK);
		g.fill(bar);
		g.clip(bar);
		g.setColor(BAR);
		if (progress >= 0)
		{
			g.fillRect(x, y, (int) Math.round(fw * Math.min(1, progress)), 6);
		}
		else
		{
			double run = (1 - Math.cos(since(startedAt) * Math.PI / 1.5)) / 2;
			g.fillRect(x + (int) (fw * 0.7 * run), y, (int) (fw * 0.3), 6);
		}
		g.setClip(all);

		g.setFont(font(Font.PLAIN, h * 0.022, 12, 15));
		y -= 8;
		shadowed(g, left, x, y, LINE);
		shadowed(g, right, x + fw - g.getFontMetrics().stringWidth(right), y, LINE);
		y -= g.getFontMetrics().getHeight() + (int) Math.max(8, Math.min(44, h * 0.04));
		paintTip(g, w, h, fw, y);
	}

	/** The tip's last line stands on y. */
	private void paintTip(Graphics2D g, int w, int h, int fw, int y)
	{
		LoadingTips all = tips;
		if (all == null || all.getTips().isEmpty())
		{
			return;
		}
		double time = since(startedAt);
		int each = all.getSecondsEach();
		double into = time % each;
		String tip = all.getTips().get((int) (time / each) % all.getTips().size());
		faded(g, (float) Math.max(0, Math.min(1, Math.min(into, each - into) / TIP_FADE)), () ->
		{
			g.setFont(font(Font.PLAIN, h * 0.035, 16, 26));
			FontMetrics m = g.getFontMetrics();
			List<String> lines = wrap(tip, fw, m);
			int at = y - (lines.size() - 1) * m.getHeight();
			for (int i = 0; i < lines.size(); i++)
			{
				shadowed(g, lines.get(i), (w - m.stringWidth(lines.get(i))) / 2, at + i * m.getHeight(), TIP);
			}
			at -= m.getAscent() + 6;
			g.setFont(font(Font.BOLD, h * 0.022, 13, 17));
			shadowed(g, all.getTitle(), (w - g.getFontMetrics().stringWidth(all.getTitle())) / 2, at, TITLE);
		});
	}

	private static void faded(Graphics2D g, float alpha, Runnable paint)
	{
		if (alpha >= 1)
		{
			paint.run();
			return;
		}
		Composite solid = g.getComposite();
		g.setComposite(AlphaComposite.SrcOver.derive(alpha));
		paint.run();
		g.setComposite(solid);
	}

	private static Font font(int style, double size, int least, int most)
	{
		return new Font("Segoe UI", style, (int) Math.round(Math.max(least, Math.min(most, size))));
	}

	private static void shadowed(Graphics2D g, String text, int x, int y, Color color)
	{
		g.setColor(Color.BLACK);
		g.drawString(text, x + 1, y + 1);
		g.setColor(color);
		g.drawString(text, x, y);
	}

	/** As few lines as fit, about as long as each other. */
	static List<String> wrap(String text, int width, FontMetrics m)
	{
		List<String> lines = greedy(text, width, m);
		int fits = width;
		for (int narrower = width - 8; lines.size() > 1 && narrower > width / 3; narrower -= 8)
		{
			if (greedy(text, narrower, m).size() > lines.size())
			{
				break;
			}
			fits = narrower;
		}
		return greedy(text, fits, m);
	}

	private static List<String> greedy(String text, int width, FontMetrics m)
	{
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : Arrays.asList(text.split(" +")))
		{
			if (line.length() > 0 && m.stringWidth(line + " " + word) > width)
			{
				lines.add(line.toString());
				line.setLength(0);
			}
			line.append(line.length() > 0 ? " " : "").append(word);
		}
		lines.add(line.toString());
		return lines;
	}
}
