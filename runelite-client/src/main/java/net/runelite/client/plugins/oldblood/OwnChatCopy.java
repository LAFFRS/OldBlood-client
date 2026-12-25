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

import java.util.ArrayDeque;
import java.util.Deque;
import net.runelite.api.ChatMessageType;
import net.runelite.client.util.Text;

/**
 * Finds the second, plain copy of this player's own public chat line.
 *
 * A speaker with one of OldBlood's own chat icons (a donator crown, a streamer's logo) can't be sent as ordinary
 * public chat, which only knows the stock icons. Their line comes in two parts: a chatbox line with the icons in the
 * name, and the words over the head as "forced" speech. The game writes forced speech of the local player, and of
 * nobody else, into the chatbox by itself, so the speaker alone saw the line again without the icons.
 *
 * Only a plain line with the same words as an own line with icons just before it is a copy. A player without icons,
 * and speech the game forces on a player ("Taste vengeance!"), keep their one line.
 */
class OwnChatCopy
{
	/** Both parts arrive in the same game tick; this many client cycles (20 ms each) leaves room for a slow moment. */
	static final int WINDOW_CYCLES = 100;

	private static class Line
	{
		private final String message;
		private final int cycle;

		private Line(String message, int cycle)
		{
			this.message = message;
			this.cycle = cycle;
		}
	}

	private final Deque<Line> withIcons = new ArrayDeque<>();

	/** Takes every chat line in order; true when this one is the plain copy and should be taken out of the chatbox. */
	boolean offer(ChatMessageType type, String name, String message, String ownName, int cycle)
	{
		if (!isPublic(type) || name == null || message == null || ownName == null
			|| !Text.sanitize(name).equalsIgnoreCase(Text.sanitize(ownName)))
		{
			return false;
		}
		withIcons.removeIf(line -> cycle - line.cycle > WINDOW_CYCLES || cycle < line.cycle);
		if (name.contains("<img="))
		{
			withIcons.add(new Line(message, cycle));
			return false;
		}
		// the game writes forced speech as ordinary public chat, also for autochat
		if (type != ChatMessageType.PUBLICCHAT)
		{
			return false;
		}
		for (Line line : withIcons)
		{
			if (line.message.equals(message))
			{
				withIcons.remove(line);
				return true;
			}
		}
		return false;
	}

	void clear()
	{
		withIcons.clear();
	}

	private static boolean isPublic(ChatMessageType type)
	{
		return type == ChatMessageType.PUBLICCHAT || type == ChatMessageType.MODCHAT
			|| type == ChatMessageType.AUTOTYPER || type == ChatMessageType.MODAUTOTYPER;
	}
}
