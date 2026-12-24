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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** The rule by itself; {@link CartSceneTest} has it in the game. The browser's are in cart-trailer.test.ts. */
public class CartTrailerTest
{
	private double x, y, facing;

	/** One client cycle of a driver, who turns as a player does: 32 a cycle. */
	private void drive(CartTrailer trailer, int cycle, double dx, double dy, int towards)
	{
		x += dx;
		y += dy;
		double off = CartTrailer.turn(towards - facing);
		facing += Math.signum(off) * Math.min(32, Math.abs(off));
		trailer.follow(x, y, (int) facing & 2047, cycle);
	}

	/** A tile north, two east and back west at a run: the angles cartTrailer.ts gives for it, every 20 cycles. */
	@Test
	public void turnsAsInTheBrowser()
	{
		int[][] browser = {{1024, 1024}, {1096, 1047}, {1446, 1105}, {1536, 1240}, {1516, 1284}, {1133, 1225}, {699, 1040},
			{513, 787}, {512, 644}, {512, 573}};
		facing = 1024;
		CartTrailer trailer = new CartTrailer(0, 0, 1024, 0);
		for (int c = 1; c <= 200; c++)
		{
			drive(trailer, c, c <= 32 ? 0 : c <= 96 ? 4 : -8, c <= 32 ? 4 : 0, c <= 32 ? 1024 : c <= 96 ? 1536 : 512);
			if (c % 20 == 0)
			{
				assertArrayEquals("cycle " + c, browser[c / 20 - 1], new int[]{trailer.horseAngle(), trailer.cartAngle()});
			}
		}
	}

	@Test
	public void straightStaysStraight()
	{
		for (int speed : new int[]{4, 8})
		{
			facing = 1024;
			CartTrailer trailer = new CartTrailer(x, y, 1024, 0);
			for (int c = 1; c <= 200; c++)
			{
				drive(trailer, c, 0, speed, 1024);
				assertArrayEquals(new int[]{1024, 1024, 0, 0}, new int[]{trailer.horseAngle(), trailer.cartAngle(), trailer.cartX(), trailer.cartY()});
			}
		}
	}

	/** Corners and turning right round, walking and running: horse first, cart after, the same way, never past the limit. */
	@Test
	public void theCartFollowsTheHorse()
	{
		for (int speed : new int[]{4, 8})
		{
			for (int angle : new int[]{512, -512, 768, 1023, -1023, 1024})
			{
				facing = 0;
				x = y = 0;
				CartTrailer trailer = new CartTrailer(0, 0, 0, 0);
				double bent = 0;
				double way = angle * Math.PI / 1024;
				for (int c = 1; c <= 600; c++)
				{
					double horse = trailer.horse, cart = trailer.cart;
					drive(trailer, c, -speed * Math.sin(way), -speed * Math.cos(way), angle & 2047);
					assertTrue(Math.abs(trailer.horse - horse) <= 32);
					assertTrue(Math.abs(trailer.cart - cart) <= 34);
					double bend = Math.abs(trailer.horse - trailer.cart);
					assertTrue(bend <= CartTrailer.MAX_BEND + 1e-6);
					bent = Math.max(bent, bend);
				}
				assertTrue("bent " + bent, bent > 150);
				assertEquals(Math.abs(angle), Math.abs(trailer.horse), 0.5);
				assertEquals("the way the horse went", trailer.horse, trailer.cart, 2);
			}
		}
	}

	@Test
	public void standingStaysBentAndAFewCyclesAtOnceAreCaughtUp()
	{
		facing = 1024;
		CartTrailer trailer = new CartTrailer(0, 0, 1024, 0);
		for (int c = 1; c <= 40; c++)
		{
			drive(trailer, c, 4, 0, 1536);
		}
		CartTrailer slow = new CartTrailer(0, 0, 1024, 0);
		for (int c = 4; c <= 40; c += 4) // 12 frames a second
		{
			slow.follow(4 * c, 0, Math.min(1536, 1024 + 32 * c), c);
		}
		assertEquals(trailer.horse, slow.horse, 45);
		assertEquals(trailer.cart, slow.cart, 45);

		for (int c = 41; c <= 80; c++)
		{
			drive(trailer, c, 0, 0, 1536);
		}
		double bend = trailer.horse - trailer.cart;
		assertTrue(bend > 50);
		for (int c = 81; c <= 300; c++)
		{
			drive(trailer, c, 0, 0, 1536);
		}
		assertEquals(bend, trailer.horse - trailer.cart, 0);
	}

	@Test
	public void startsStraightAfterAJumpOrNotBeingSeen()
	{
		CartTrailer trailer = new CartTrailer(0, 0, 0, 0);
		trailer.follow(0, 0, 512, 20);
		assertTrue(trailer.horse != trailer.cart);
		trailer.follow(CartTrailer.JUMP + 1, 0, 700, 21);
		assertArrayEquals(new double[]{700, 700}, new double[]{trailer.horse, trailer.cart}, 0);
		trailer.follow(CartTrailer.JUMP + 1, 0, 1200, 41);
		trailer.follow(CartTrailer.JUMP + 1, 0, 1300, 41 + CartTrailer.UNSEEN + 1);
		assertArrayEquals(new double[]{1300, 1300}, new double[]{trailer.horse, trailer.cart}, 0);
	}
}
