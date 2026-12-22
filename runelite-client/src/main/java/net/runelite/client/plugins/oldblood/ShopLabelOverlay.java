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
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.Actor;
import net.runelite.api.NPC;
import net.runelite.api.Point;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.util.Text;

/**
 * Name labels over NPCs (the Edgeville home's ::shopnames, owner 2026-12-22: "make the writing above the shops heads
 * a bit smaller and closer to their heads"). The server marks such an overhead line with a leading {@link #TAG}; the
 * game's own overhead text (bold, well above the head) is blanked for it and the label is drawn here instead, in the
 * small font just over the head. Ordinary overhead chat is untouched. The browser client does the same
 * (client/render/OverheadTextColour.ts in the server repo).
 */
class ShopLabelOverlay extends Overlay
{
	/** The server's marker (server/plugins/oldblood/home/ShopNames.plugin.js): the line is a name label. */
	static final String TAG = "<oblabel>";
	/** How far above the top of the NPC's model the label's baseline sits, in model units (chat sits 15 higher). */
	static final int HEIGHT_ABOVE_HEAD = 3;
	/** As long as the game keeps an overhead line up (150 client cycles); the server sends labels every 1.2 s. */
	static final long SHOW_MILLIS = 3000;

	private static final Pattern LEADING_COLOUR = Pattern.compile("^<col=#?([0-9a-fA-F]{6})>");
	private static final Color DEFAULT_COLOUR = Color.YELLOW;

	static final class Label
	{
		final String text;
		final Color colour;

		Label(String text, Color colour)
		{
			this.text = text;
			this.colour = colour;
		}
	}

	private static final class Shown
	{
		final Label label;
		final long until;

		Shown(Label label, long until)
		{
			this.label = label;
			this.until = until;
		}
	}

	private final Map<Actor, Shown> labels = new IdentityHashMap<>();

	ShopLabelOverlay()
	{
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.UNDER_WIDGETS);
	}

	/** The label an overhead line carries, or null when it is not a name label (ordinary chat). */
	static Label parse(String overheadText)
	{
		if (overheadText == null || !overheadText.startsWith(TAG))
		{
			return null;
		}
		String rest = overheadText.substring(TAG.length());
		Matcher colour = LEADING_COLOUR.matcher(rest);
		Color shown = colour.find() ? new Color(Integer.parseInt(colour.group(1), 16)) : DEFAULT_COLOUR;
		String text = Text.removeTags(rest);
		return text.isEmpty() ? null : new Label(text, shown);
	}

	/**
	 * An NPC's new overhead line: a name label is kept here and true is returned, so the caller blanks the game's own
	 * line; anything else is left alone (false).
	 */
	synchronized boolean offer(Actor actor, String overheadText, long now)
	{
		if (!(actor instanceof NPC))
		{
			return false;
		}
		Label label = parse(overheadText);
		if (label == null)
		{
			return false;
		}
		labels.put(actor, new Shown(label, now + SHOW_MILLIS));
		return true;
	}

	synchronized void forget(Actor actor)
	{
		labels.remove(actor);
	}

	synchronized void clear()
	{
		labels.clear();
	}

	synchronized int size()
	{
		return labels.size();
	}

	@Override
	public synchronized Dimension render(Graphics2D g)
	{
		if (labels.isEmpty())
		{
			return null;
		}
		long now = System.currentTimeMillis();
		g.setFont(FontManager.getRunescapeSmallFont());
		for (Iterator<Map.Entry<Actor, Shown>> it = labels.entrySet().iterator(); it.hasNext(); )
		{
			Map.Entry<Actor, Shown> entry = it.next();
			Shown shown = entry.getValue();
			if (now > shown.until)
			{
				it.remove();
				continue;
			}
			Actor actor = entry.getKey();
			Point at = actor.getCanvasTextLocation(g, shown.label.text, actor.getLogicalHeight() + HEIGHT_ABOVE_HEAD);
			if (at != null)
			{
				OverlayUtil.renderTextLocation(g, at, shown.label.text, shown.label.colour);
			}
		}
		return null;
	}
}
