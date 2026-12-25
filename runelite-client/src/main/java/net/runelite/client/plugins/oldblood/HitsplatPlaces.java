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
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.VarbitChanged;
import net.runelite.client.eventbus.Subscribe;

/**
 * Where the hits an actor shows at once go. The game puts them in a diamond made for OSRS's small round hitsplats, where
 * the wider 2011 ones cover each other; the 2011 client had them in a column. The game keeps the places in one table, x
 * and y for each hit, so in the 2011 look the column is written into it, and in any other look the game's own is put back.
 * The browser client uses the same column (its ui/devoverlay/hitsplatLayout.ts).
 *
 * Started by RuneLite itself and not by the OldBlood plugin, as {@link HitsplatLookAnnouncer} is.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor = @__(@Inject))
public class HitsplatPlaces
{
	/** Revision 243's table: class and field. */
	static final String TABLE_CLASS = "xq";
	static final String TABLE_FIELD = "ao";
	/** How the game's own table starts; one that doesn't is another revision's and is left alone. */
	private static final byte[] DIAMOND = {0, 0, 0, -20, -15, -10, 15, -10};
	/** The 2011 client's column (its cache, index 28 group 3 part 3). A 2011 hitsplat is up to 19 pixels high. */
	private static final int FIRST = -20, STEP = 20, HITS = 6;

	private final Client client;
	/** The game's table, null when it isn't the one this class knows. */
	private byte[] table;
	private byte[] own;
	private boolean searched;
	private boolean column;

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		if (event.getVarpId() == HitsplatLook.VARP)
		{
			follow();
		}
	}

	/** A new login's look can arrive without a change to tell of. */
	@Subscribe
	public void onGameTick(GameTick event)
	{
		follow();
	}

	private void follow()
	{
		boolean wanted = HitsplatLook.of(client.getVarps()) == HitsplatLook.LOOK_2011;
		if (wanted == column)
		{
			return;
		}
		column = wanted;
		if (!searched)
		{
			searched = true;
			table = find(client.getClass().getClassLoader());
			own = table == null ? null : table.clone();
		}
		if (table != null)
		{
			byte[] places = wanted ? column(own.length) : own;
			System.arraycopy(places, 0, table, 0, places.length);
		}
	}

	/** The game's table, or null (and the hitsplats stay where they were) when this isn't the client it is known in. */
	static byte[] find(ClassLoader game)
	{
		try
		{
			byte[] found = (byte[]) Class.forName(TABLE_CLASS, true, game).getField(TABLE_FIELD).get(null);
			if (found.length >= DIAMOND.length && Arrays.equals(Arrays.copyOf(found, DIAMOND.length), DIAMOND))
			{
				return found;
			}
			log.warn("OldBlood: the game's hitsplat places are not the ones known; left alone");
		}
		catch (ReflectiveOperationException | RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: no table of hitsplat places; left alone", e); // never let a display option break the game
		}
		return null;
	}

	/** A table of `length` bytes with the 2011 column; hits past its six start again at the top. */
	static byte[] column(int length)
	{
		byte[] places = new byte[length];
		for (int hit = 0; hit * 2 + 1 < length; hit++)
		{
			places[hit * 2 + 1] = (byte) (FIRST + STEP * (hit % HITS));
		}
		return places;
	}
}
