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

import net.runelite.api.Hitsplat;
import net.runelite.api.VarbitComposition;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class HitsplatLookTest
{
	private static int[] varps(int look)
	{
		int[] varps = new int[HitsplatLook.VARP + 1];
		varps[HitsplatLook.VARP] = look;
		return varps;
	}

	@Test
	public void hitpointsAreTimesTenOnlyInThe2011Look()
	{
		assertEquals(99, HitsplatLook.shown(varps(0), 99));
		assertEquals(990, HitsplatLook.shown(varps(1), 99));
		assertEquals(99, HitsplatLook.shown(varps(2), 99));
		assertEquals("a cache without the look", 0, HitsplatLook.of(new int[10]));
	}

	@Test
	public void pluginsKnowWhoseHitA2011HitsplatIs()
	{
		for (int type : new int[]{12, 16, 200, 201, 202, 203, 204, 205, 208, 213, 260, 261, 262})
		{
			assertEquals("mine " + type, "true false", whose(type));
		}
		for (int type : new int[]{13, 17, 230, 231, 232, 233, 234, 235, 238, 243})
		{
			assertEquals("others " + type, "false true", whose(type));
		}
		for (int type : new int[]{206, 207, 209, 228, 236, 237, 239, 244}) // poison, disease, heals, drains
		{
			assertEquals("neither " + type, "false false", whose(type));
		}
	}

	@Test
	public void ownOptionsNeverTouchTheServersLook()
	{
		assertEquals("an older server, or before the announcement", true, HitsplatLook.ownOptions(0, 16));
		for (int look = 0; look <= 2; look++)
		{
			for (int type : new int[]{200, 214, 230, 260})
			{
				assertEquals("x10 already", false, HitsplatLook.ownOptions(look, type));
			}
		}
		assertEquals("2011", false, HitsplatLook.ownOptions(1, 16));
		assertEquals("OSRS", false, HitsplatLook.ownOptions(2, 16));
	}

	@Test
	public void announcesItselfOnlyWithAGameCacheThatHasTheLooks()
	{
		assertEquals(false, HitsplatLook.known(null));
		assertEquals(false, HitsplatLook.known(varbit(0)));
		assertEquals(true, HitsplatLook.known(varbit(HitsplatLook.VARP)));
		assertEquals("::!hitsplats-2011", HitsplatLook.ANNOUNCEMENT);
	}

	private static VarbitComposition varbit(int varp)
	{
		return new VarbitComposition()
		{
			@Override
			public int getIndex()
			{
				return varp;
			}

			@Override
			public int getLeastSignificantBit()
			{
				return 0;
			}

			@Override
			public int getMostSignificantBit()
			{
				return 1;
			}
		};
	}

	private static String whose(int type)
	{
		Hitsplat hit = new Hitsplat()
		{
			@Override
			public int getHitsplatType()
			{
				return type;
			}

			@Override
			public int getAmount()
			{
				return 42;
			}

			@Override
			public int getDisappearsOnGameCycle()
			{
				return 0;
			}
		};
		return hit.isMine() + " " + hit.isOthers();
	}
}
