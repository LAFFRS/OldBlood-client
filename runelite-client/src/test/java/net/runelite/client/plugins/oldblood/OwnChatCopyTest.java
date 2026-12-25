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

import net.runelite.api.ChatMessageType;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class OwnChatCopyTest
{
	private static final String ME = "Some\u00A0Player";
	private final OwnChatCopy copy = new OwnChatCopy();

	private boolean say(String name, String message, int cycle)
	{
		return copy.offer(ChatMessageType.PUBLICCHAT, name, message, ME, cycle);
	}

	@Test
	public void dropsThePlainCopyAfterTheLineWithIcons()
	{
		assertFalse(say("<img=65><img=70>Some Player", "Hi from tiktok", 10));
		assertTrue(say(ME, "Hi from tiktok", 10));
		assertFalse("dropped once only", say(ME, "Hi from tiktok", 10));
	}

	@Test
	public void sayingTheSameThingAgainDropsEachCopy()
	{
		for (int cycle = 0; cycle < 200; cycle += 30)
		{
			assertFalse(say("<img=60>Some Player", "Hi", cycle));
			assertTrue(say(ME, "Hi", cycle + 1));
		}
	}

	@Test
	public void autochatWithAnIconIsCopiedAsOrdinaryChat()
	{
		assertFalse(copy.offer(ChatMessageType.MODAUTOTYPER, "<img=60>Some Player", "Selling", ME, 5));
		assertTrue(say(ME, "Selling", 5));
	}

	@Test
	public void aPlayerWithoutIconsKeepsEveryLine()
	{
		assertFalse(say(ME, "Hi", 1));
		assertFalse(say(ME, "Hi", 2));
	}

	@Test
	public void forcedSpeechAndOtherPlayersStay()
	{
		assertFalse(say("<img=60>Some Player", "Hi", 1));
		assertFalse("other words", say(ME, "Taste vengeance!", 1));
		assertFalse("another player", say("Someone", "Hi", 1));
		assertFalse("not public chat", copy.offer(ChatMessageType.FRIENDSCHAT, ME, "Hi", ME, 1));
		assertTrue(say(ME, "Hi", 1));

		assertFalse(say("<img=60>Someone", "Hello", 2));
		assertFalse("another player's icon line is not ours", say(ME, "Hello", 2));
	}

	@Test
	public void anOldLineOrAnotherLoginDoesNotCount()
	{
		assertFalse(say("<img=60>Some Player", "Hi", 1));
		assertFalse(say(ME, "Hi", 2 + OwnChatCopy.WINDOW_CYCLES));
		assertFalse(say("<img=60>Some Player", "Hi", 500));
		copy.clear();
		assertFalse(say(ME, "Hi", 500));
	}

	@Test
	public void missingNamesAreIgnored()
	{
		assertFalse(copy.offer(ChatMessageType.PUBLICCHAT, null, "Hi", ME, 1));
		assertFalse(copy.offer(ChatMessageType.PUBLICCHAT, ME, null, ME, 1));
		assertFalse(copy.offer(ChatMessageType.PUBLICCHAT, ME, "Hi", null, 1));
	}
}
