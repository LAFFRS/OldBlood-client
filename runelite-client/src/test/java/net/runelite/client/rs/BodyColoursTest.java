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
package net.runelite.client.rs;

import java.util.Arrays;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

/** OldBlood's extra body colours come after the game's own, whose numbers saved characters hold. */
public class BodyColoursTest
{
	@Test
	public void addsAfterTheGamesOwn() throws Exception
	{
		OldBloodClassLoader game = new OldBloodClassLoader(BodyColoursTest.class.getClassLoader(), "00", OldBloodClassLoader.JAGEX_GAME_PORT);
		short[][] first = BodyColours.find(game.loadClass(BodyColours.CLASS), (short) 6798);
		short[][] second = BodyColours.find(game.loadClass(BodyColours.CLASS), (short) 6554);
		short[][] before = first.clone();
		short[][] beforeSecond = second.clone();

		BodyColours.add(game);

		int[] counts = {30, 229, 229, 206, 18};
		for (int part = 0; part < counts.length; part++)
		{
			assertEquals("part " + part, counts[part], first[part].length);
			assertArrayEquals("part " + part, before[part], Arrays.copyOf(first[part], before[part].length));
			assertArrayEquals("part " + part, beforeSecond[part], Arrays.copyOf(second[part], beforeSecond[part].length));
		}
		assertEquals(229, second[1].length);
		assertEquals(7085, first[1][29]);
		assertEquals(4444, first[4][14]);

		// A second time finds lists it doesn't know and leaves them.
		BodyColours.add(game);
		assertEquals(229, first[1].length);
	}
}
