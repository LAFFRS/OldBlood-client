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

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.runelite.api.Actor;
import net.runelite.api.Point;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.ImageUtil;

/** OldBlood's pre-EoC hit marks over the scene, under the interfaces. */
class OldHitOverlay extends Overlay
{
	private static final int MAX_MARKS = 200;
	private static final int ROW_SPACING = 19;

	static final class Mark
	{
		final Actor actor;
		final int amount;
		final int colour;
		final int icon;
		final boolean dim;
		final long born;

		Mark(Actor actor, int amount, int colour, int icon, boolean dim, long born)
		{
			this.actor = actor;
			this.amount = amount;
			this.colour = colour;
			this.icon = icon;
			this.dim = dim;
			this.born = born;
		}
	}

	private final List<Mark> marks = new ArrayList<>();
	private final Map<Integer, BufferedImage> art = new HashMap<>();
	private final Font small = FontManager.getRunescapeBoldFont();
	private final Font big = FontManager.getRunescapeBoldFont().deriveFont(20f);

	OldHitOverlay()
	{
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.UNDER_WIDGETS);
		load(OldHits.ZERO_SHIELD);
		for (int i = 0; i < 3; i++)
		{
			load(OldHits.ICON_BASE + i);
		}
		for (int i = 0; i < 30; i++)
		{
			load(OldHits.BAR_BASE + i);
		}
	}

	private void load(int id)
	{
		art.put(id, ImageUtil.loadImageResource(OldHitOverlay.class, "hit_" + id + ".png"));
	}

	synchronized void add(Mark mark)
	{
		marks.add(mark);
		if (marks.size() > MAX_MARKS)
		{
			marks.remove(0);
		}
	}

	synchronized void clear()
	{
		marks.clear();
	}

	@Override
	public synchronized Dimension render(Graphics2D g)
	{
		long now = System.currentTimeMillis();
		Map<Actor, Integer> rows = new IdentityHashMap<>();
		for (Iterator<Mark> it = marks.iterator(); it.hasNext(); )
		{
			Mark mark = it.next();
			long age = now - mark.born;
			if (age > OldHits.LIFE_MS)
			{
				it.remove();
				continue;
			}
			if (age < 0)
			{
				continue;
			}
			Point at;
			try
			{
				at = mark.actor.getCanvasTextLocation(g, "", mark.actor.getLogicalHeight() / 2);
			}
			catch (RuntimeException e)
			{
				it.remove(); // the actor is gone
				continue;
			}
			if (at == null)
			{
				continue;
			}
			int row = rows.merge(mark.actor, 1, Integer::sum) - 1;
			draw(g, mark, at.getX(), at.getY() + row * ROW_SPACING - OldHits.rise(age), OldHits.alpha(age));
		}
		return null;
	}

	private void draw(Graphics2D g, Mark mark, int cx, int cy, float alpha)
	{
		Composite was = g.getComposite();
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
		try
		{
			if (mark.amount <= 0)
			{
				image(g, OldHits.ZERO_SHIELD, cx - 12, cy - 14);
				return;
			}
			String text = String.valueOf(mark.amount);
			g.setFont(mark.colour == OldHits.ORANGE ? big : small);
			FontMetrics fm = g.getFontMetrics();
			int pieces = OldHits.barPieces(text, fm.stringWidth(text));
			int width = 4 + pieces * 4 + 4;
			int left = cx - width / 2;
			int top = cy - 12;
			if (mark.icon != OldHits.NO_ICON)
			{
				BufferedImage icon = art.get(OldHits.ICON_BASE + mark.icon);
				if (icon != null)
				{
					g.drawImage(icon, left - icon.getWidth() - 1, top + (24 - icon.getHeight()) / 2, null);
				}
			}
			int base = OldHits.BAR_BASE + (mark.colour + (mark.dim ? 5 : 0)) * 3;
			image(g, base, left, top);
			for (int i = 0; i < pieces; i++)
			{
				image(g, base + 1, left + 4 + i * 4, top);
			}
			image(g, base + 2, left + 4 + pieces * 4, top);
			int baseline = top + (24 + fm.getAscent() - fm.getDescent()) / 2;
			int tx = cx - fm.stringWidth(text) / 2;
			g.setColor(Color.BLACK);
			g.drawString(text, tx + 1, baseline + 1);
			g.setColor(Color.WHITE);
			g.drawString(text, tx, baseline);
		}
		finally
		{
			g.setComposite(was);
		}
	}

	private void image(Graphics2D g, int id, int x, int y)
	{
		BufferedImage image = art.get(id);
		if (image != null)
		{
			g.drawImage(image, x, y, null);
		}
	}
}
