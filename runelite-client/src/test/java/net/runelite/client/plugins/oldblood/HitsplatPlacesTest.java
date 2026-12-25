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

import java.util.Arrays;
import net.runelite.api.Client;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.VarbitChanged;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import org.junit.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class HitsplatPlacesTest
{
	private static final byte[] COLUMN = {0, -20, 0, 0, 0, 20, 0, 40};
	private static final byte[] DIAMOND = {0, 0, 0, -20, -15, -10, 15, -10};

	private static byte[] firstFour(byte[] table)
	{
		return Arrays.copyOf(table, 8);
	}

	@Test
	public void the2011ColumnLeavesRoomForEverySplat()
	{
		byte[] column = HitsplatPlaces.column(200);
		assertEquals(200, column.length);
		assertArrayEquals(COLUMN, firstFour(column));
		for (int hit = 0; hit < 5; hit++)
		{
			assertEquals("the tallest 2011 hitsplat is 19 pixels", 20, column[hit * 2 + 3] - column[hit * 2 + 1]);
		}
	}

	/** On the real game client this build ships with: the 2011 look gets the column, and the OSRS look exactly the game's own again. */
	@Test
	public void theGamesTableFollowsTheLook()
	{
		byte[] table = HitsplatPlaces.find(getClass().getClassLoader());
		assertNotNull("the game client has another table: HitsplatPlaces needs its new name", table);
		byte[] own = table.clone();
		assertArrayEquals(DIAMOND, firstFour(own));

		int[] varps = new int[HitsplatLook.VARP + 1];
		Client client = mock(Client.class);
		when(client.getVarps()).thenReturn(varps);
		HitsplatPlaces places = new HitsplatPlaces(client);
		VarbitChanged change = new VarbitChanged();
		change.setVarpId(HitsplatLook.VARP);
		try
		{
			places.onGameTick(new GameTick());
			assertArrayEquals("a server without looks", own, table);
			varps[HitsplatLook.VARP] = 1;
			places.onVarbitChanged(change);
			assertArrayEquals("2011", HitsplatPlaces.column(200), table);
			varps[HitsplatLook.VARP] = 2;
			places.onVarbitChanged(change);
			assertArrayEquals("OSRS", own, table);
			varps[HitsplatLook.VARP] = 1;
			places.onGameTick(new GameTick());
			assertArrayEquals("2011 again", COLUMN, firstFour(table));
		}
		finally
		{
			System.arraycopy(own, 0, table, 0, own.length);
		}
	}

	@Test
	public void anotherClientIsLeftAlone()
	{
		assertNull(HitsplatPlaces.find(new ClassLoader(null)
		{
		}));
	}
}
