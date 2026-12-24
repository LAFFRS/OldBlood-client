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

/**
 * How a horse and cart turns. The horse comes round a little slower than a player does, about the middle of the tile
 * the driver is on; the cart hangs on a hinge behind it and its back wheels follow, as a trailer's do. Only what is
 * drawn: the driver's own facing, which decides their steps' speed, is the game's.
 * <p>
 * One per driver, moved on once a client cycle ({@link CartSeats}). The browser client has the same rule in
 * cartTrailer.ts. Angles are the game's (2048 to a turn, 0 south, 512 west); what is {@code back} behind something
 * facing {@code a} is at (back * sin a, back * cos a) from it.
 */
final class CartTrailer
{
	/** From the middle of the tile back to the hinge, and to the back axle, in 128ths of a tile. */
	static final int HINGE = 80, AXLE = 282;
	/** The most the cart stands off the horse's line: 60 degrees. More would put its front corners in the horse. */
	static final int MAX_BEND = 341;
	/** Moved further than this in a cycle: placed there, not driven. */
	static final int JUMP = 256;
	/** Not seen for this many cycles, a second: seen anew. */
	static final int UNSEEN = 50;

	private static final double RADIANS = Math.PI / 1024;

	double horse, cart;
	private double x, y;
	private int cycle;
	/** The cycle its driver was last added to the scene in. */
	int drawn;
	/** How fast the horse is turning, a cycle, and which way. */
	private double pace, way;

	CartTrailer(double x, double y, int facing, int cycle)
	{
		this.x = x;
		this.y = y;
		this.cycle = drawn = cycle;
		horse = cart = facing;
	}

	/** The driver is at x, y (in the world, not the scene) in this client cycle, and faces this way. */
	void follow(double toX, double toY, int facing, int now)
	{
		int cycles = now - cycle;
		if (cycles == 0)
		{
			return;
		}
		cycle = now;
		if (cycles < 0 || cycles > UNSEEN || Math.abs(toX - x) > JUMP || Math.abs(toY - y) > JUMP)
		{
			x = toX;
			y = toY;
			pace = 0;
			horse = cart = facing;
			return;
		}
		for (int left = cycles; left > 0; left--) // several at a low frame rate
		{
			step(x + (toX - x) / left, y + (toY - y) / left, facing);
		}
	}

	private void step(double toX, double toY, int facing)
	{
		double dx = toX - x, dy = toY - y;
		x = toX;
		y = toY;

		// The horse: into the turn and out of it gently, faster the further it has to come round.
		double last = horse, off = turn(facing - horse), far = Math.abs(off);
		if (Math.signum(off) != way)
		{
			way = Math.signum(off);
			pace = 0;
		}
		pace = Math.min(pace + 2, Math.min(12 + far / 64 + Math.hypot(dx, dy) / 2, 1 + far / 6));
		horse += far <= pace ? off : way * pace;
		if (dx == 0 && dy == 0 && horse == last)
		{
			return;
		}

		// The cart: its back axle stays where it was but for being pulled along the line to the hinge.
		int length = AXLE - HINGE;
		double was = last * RADIANS, is = horse * RADIANS, pulled = cart * RADIANS;
		double backX = HINGE * (Math.sin(was) - Math.sin(is)) + length * Math.sin(pulled) - dx;
		double backY = HINGE * (Math.cos(was) - Math.cos(is)) + length * Math.cos(pulled) - dy;
		double bend = turn(Math.atan2(backX, backY) / RADIANS - horse);
		cart = horse + Math.max(-MAX_BEND, Math.min(MAX_BEND, bend));
	}

	int horseAngle()
	{
		return (int) Math.round(horse) & 2047;
	}

	int cartAngle()
	{
		return (int) Math.round(cart) & 2047;
	}

	/** From the driver's place to the cart's, across and up the map: they meet at the hinge. */
	int cartX()
	{
		return (int) Math.round(HINGE * (Math.sin(horse * RADIANS) - Math.sin(cart * RADIANS)));
	}

	int cartY()
	{
		return (int) Math.round(HINGE * (Math.cos(horse * RADIANS) - Math.cos(cart * RADIANS)));
	}

	/** The short way round, -1024 to 1024. */
	static double turn(double angle)
	{
		return ((angle + 1024) % 2048 + 2048) % 2048 - 1024;
	}
}
