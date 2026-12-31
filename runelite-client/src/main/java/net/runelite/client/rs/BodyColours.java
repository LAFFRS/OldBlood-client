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

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Properties;
import lombok.extern.slf4j.Slf4j;

/**
 * Gives the game OldBlood's extra clothes, boot and skin colours. A character's look names its colours by their place in
 * two of the client's lists, the first and the second shade of every body part; the extra ones go after the client's own,
 * so every colour it had keeps its number. The browser client has the same lists.
 */
@Slf4j
class BodyColours
{
	/** Revision 243's class with the lists. */
	static final String CLASS = "lr";
	/** The first hair colour of each list: how the lists are told apart. */
	private static final short FIRST_SHADE = 6798;
	private static final short SECOND_SHADE = 6554;
	/** How long the client's own first and second lists are: hair, torso, legs, feet, skin. */
	private static final int[][] OWN = {{30, 29, 29, 6, 14}, {30, 29, 0, 0, 0}};

	private BodyColours()
	{
	}

	/** Called once the game's classes are there, before anyone logs in. Without the lists the game keeps its own colours. */
	static void add(ClassLoader game)
	{
		try
		{
			add(game.loadClass(CLASS));
		}
		catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: the extra body colours were not added", e);
		}
	}

	private static void add(Class<?> holder) throws IOException, IllegalAccessException
	{
		short[][][] lists = {find(holder, FIRST_SHADE), find(holder, SECOND_SHADE)};
		for (int shade = 0; shade < lists.length; shade++)
		{
			for (int part = 0; part < OWN[shade].length; part++)
			{
				if (lists[shade] == null || lists[shade].length != OWN[shade].length || lists[shade][part].length != OWN[shade][part])
				{
					throw new IllegalStateException("the client's body colours are not the ones this was made for");
				}
			}
		}

		Properties extra = new Properties();
		try (InputStream in = BodyColours.class.getResourceAsStream("body-colours.txt"))
		{
			extra.load(new InputStreamReader(in, StandardCharsets.UTF_8));
		}
		int added = 0;
		for (int shade = 0; shade < lists.length; shade++)
		{
			for (int part = 0; part < lists[shade].length; part++)
			{
				String colours = extra.getProperty(part + "." + shade, "");
				if (colours.isEmpty())
				{
					continue;
				}
				String[] more = colours.split(",");
				short[] own = lists[shade][part];
				short[] all = Arrays.copyOf(own, own.length + more.length);
				for (int i = 0; i < more.length; i++)
				{
					all[own.length + i] = (short) Integer.parseInt(more[i]);
				}
				// The game holds the outer list elsewhere too, so the longer one takes its place inside it.
				lists[shade][part] = all;
				added += more.length;
			}
		}
		log.info("OldBlood: {} body colours added", added);
	}

	static short[][] find(Class<?> holder, short first) throws IllegalAccessException
	{
		for (Field field : holder.getDeclaredFields())
		{
			if (!Modifier.isStatic(field.getModifiers()) || field.getType() != short[][].class)
			{
				continue;
			}
			field.setAccessible(true);
			short[][] list = (short[][]) field.get(null);
			if (list != null && list.length > 0 && list[0].length > 0 && list[0][0] == first)
			{
				return list;
			}
		}
		return null;
	}
}
