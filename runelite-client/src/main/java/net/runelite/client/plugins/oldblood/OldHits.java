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

import java.util.Set;

/**
 * OldBlood's pre-EoC hit marks, as the old OldBlood client drew them (after Necrotic's hit marks): a
 * coloured bar of left / middle / right pieces (Necrotic sprites 792 + colour * 3, the darker set 15
 * further on for other players' hits), the attack style icon to its left (786 melee, 787 ranged, 788
 * magic), a blue shield for a zero (543). A mark rises 14 pixels, then fades out. Same rules as the
 * browser client's oldHitsplats.ts.
 */
final class OldHits
{
	static final int RED = 0, ORANGE = 1, GREEN = 2, YELLOW = 3, PURPLE = 4;
	static final int NO_ICON = -1, MELEE = 0, RANGED = 1, MAGIC = 2;

	static final int LIFE_MS = 1500;
	static final int FADE_FROM_MS = 900;
	static final int CYCLE_MS = 20;

	static final int ZERO_SHIELD = 543;
	static final int ICON_BASE = 786;
	static final int BAR_BASE = 792;

	/** Hitsplat type ids: the local player's own hits, and the same hits by someone else (drawn darker). */
	private static final Set<Integer> MINE = Set.of(12, 16, 18, 20, 22, 24, 43, 44, 45, 46, 47, 53, 55);
	private static final Set<Integer> OTHERS = Set.of(13, 17, 19, 21, 23, 25, 54);
	private static final Set<Integer> MAX_HITS = Set.of(43, 44, 45, 46, 47, 55);
	private static final Set<Integer> POISON = Set.of(65, 66, 5);
	private static final Set<Integer> DISEASE = Set.of(3, 4);
	private static final int HEAL = 6;

	private OldHits()
	{
	}

	/** Hitpoint hits only; prayer drain, bleed and other newer hitsplats keep the normal look. */
	static boolean isOldStyleType(int type)
	{
		return MINE.contains(type) || OTHERS.contains(type) || POISON.contains(type) || DISEASE.contains(type) || type == HEAL;
	}

	static boolean isMine(int type)
	{
		return MINE.contains(type);
	}

	static boolean isOthers(int type)
	{
		return OTHERS.contains(type);
	}

	static int colour(int type)
	{
		if (POISON.contains(type))
		{
			return GREEN;
		}
		if (DISEASE.contains(type))
		{
			return YELLOW;
		}
		if (type == HEAL)
		{
			return PURPLE;
		}
		return MAX_HITS.contains(type) ? ORANGE : RED;
	}

	/** Attack style from the local player's weapon category (varbit 357). */
	static int styleIcon(int weaponCategory)
	{
		switch (weaponCategory)
		{
			case 3:
			case 5:
			case 7:
			case 19:
				return RANGED;
			case 18:
			case 21:
			case 22:
			case 23:
			case 24:
				return MAGIC;
			default:
				return MELEE;
		}
	}

	/** 0-1: full until FADE_FROM_MS, then fading to nothing at LIFE_MS. */
	static float alpha(long age)
	{
		if (age <= FADE_FROM_MS)
		{
			return 1f;
		}
		return Math.max(0f, 1f - (age - FADE_FROM_MS) / (float) (LIFE_MS - FADE_FROM_MS));
	}

	/** Pixels risen: up to 14, one every 40 ms. */
	static int rise(long age)
	{
		return (int) Math.min(14, age / 40);
	}

	/** The bar's middle pieces (4 pixels each) for a number this wide. */
	static int barPieces(String text, int textWidth)
	{
		return Math.max(text.length() * 2, (textWidth + 3) / 4);
	}
}
