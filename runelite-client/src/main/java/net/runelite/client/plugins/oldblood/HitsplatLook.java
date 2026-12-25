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

/**
 * The look the server gives this player's hits and hitpoints (::hitsplats, saved with the account): the 2011 one, x10,
 * or the OSRS one. It is varbit 20440 (the low two bits of varp 6218): 0 on a server without the choice. The hitsplats,
 * health bars and the game's own hitpoints numbers follow it through the game cache; only the client's own overlays
 * have to ask here. The browser client's hitsplatLook.ts is the same.
 */
public final class HitsplatLook
{
	public static final int VARP = 6218;
	public static final int LOOK_2011 = 1;

	private HitsplatLook()
	{
	}

	/** 0: the server has no look of its own; 1: 2011; 2: OSRS. */
	public static int of(int[] varps)
	{
		return varps == null || varps.length <= VARP ? 0 : varps[VARP] & 3;
	}

	/** A hitpoints or damage number as this player's look shows it: x10 in the 2011 look. */
	public static int shown(int[] varps, int hitpoints)
	{
		return of(varps) == LOOK_2011 ? hitpoints * 10 : hitpoints;
	}
}
