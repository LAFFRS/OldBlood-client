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

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.api.hooks.Callbacks;
import org.junit.After;
import static org.junit.Assert.assertEquals;
import org.junit.Before;
import org.junit.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A cartful of players put into the real game's scene, by its own code with {@link CartPatches} in. */
public class CartSceneTest
{
	private static final int SIZE = 104, MIDDLE = 50 * 128 + 64, STANDING = 808;
	/** The numbers the game hides its own with: a field is the value times the inverse of what the code multiplies by. */
	private static final int X = -1257670149, Y = 2111945205, FRAME = 699087009, PLAYERS = 803310959, POSE = 2053655927,
		OPAQUE = 592685589;

	private final Callbacks callbacks = mock(Callbacks.class);
	private OldBloodClassLoader game;
	private Object view, scene;
	private int players;

	@Before
	public void before() throws Exception
	{
		game = new OldBloodClassLoader(getClass().getClassLoader(), "ab".repeat(128), 43594);
		when(callbacks.draw(any(Renderable.class), anyBoolean())).thenReturn(true);
		Client client = (Client) make("client");
		field("cf", "cs").set(null, client);
		field("client", "uf").set(client, callbacks);
		field("client", "dp").set(null, make("db"));
		CartSeats.setClient(client);
		view = make("df", -1, SIZE, SIZE, 25, field("eo", "al").get(null));
		scene = field("df", "at").get(view);
		field("client", "mu").set(null, hidden(7, FRAME));
	}

	@After
	public void after()
	{
		CartSeats.setClient(null);
	}

	private Field field(String owner, String name) throws Exception
	{
		Field f = Class.forName(owner, true, game).getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}

	private Object make(String name, Object... args) throws Exception
	{
		for (Constructor<?> c : Class.forName(name, true, game).getDeclaredConstructors())
		{
			if (c.getParameterCount() == args.length)
			{
				c.setAccessible(true);
				return c.newInstance(args);
			}
		}
		throw new AssertionError(name);
	}

	private static int hidden(int value, int multiplier)
	{
		BigInteger all = BigInteger.ONE.shiftLeft(32);
		return value * BigInteger.valueOf(multiplier & 0xffffffffL).modInverse(all).intValue();
	}

	private Player player(int idle, int x, int y) throws Exception
	{
		int index = ++players;
		Object player = make("cz", index);
		field("cz", "ax").set(player, make("ld"));
		field("da", "ba").set(player, hidden(x, X));
		field("da", "bv").set(player, hidden(y, Y));
		((Player) player).setIdlePoseAnimation(idle);
		field("qr", "al").set(field("da", "cn").get(player), hidden(idle, POSE));
		assertEquals(idle, ((Player) player).getPoseAnimation());
		Object map = field("df", "ak").get(view);
		Method put = map.getClass().getDeclaredMethod("al", Class.forName("wu", true, game), long.class);
		put.setAccessible(true);
		put.invoke(map, player, (long) index);
		assertEquals(x, ((Player) player).getLocalLocation().getX());
		return (Player) player;
	}

	/** The game's own "add player to scene", for everybody in turn. */
	private void addPlayers(boolean others) throws Exception
	{
		Method add = Class.forName("mc", true, game).getDeclaredMethod("cs", view.getClass(), int.class, boolean.class, int.class);
		add.setAccessible(true);
		for (int i = 1; i <= players; i++)
		{
			add.invoke(null, view, i, others, OPAQUE);
		}
	}

	private Set<Renderable> drawn() throws Exception
	{
		Set<Renderable> drawn = new HashSet<>();
		for (Object object : (Object[]) field("eu", "kx").get(scene))
		{
			if (object != null)
			{
				drawn.add(((GameObject) object).getRenderable());
			}
		}
		for (Object[] zones : (Object[][]) field("eu", "xd").get(scene))
		{
			for (Object zone : zones)
			{
				for (Object object : (List<?>) field("rl17", "ej").get(zone))
				{
					drawn.add(((GameObject) object).getRenderable());
				}
			}
		}
		return drawn;
	}

	private Player[] riders() throws Exception
	{
		Player[] riders = new Player[CartSeats.SEATS.length];
		for (int seat = 0; seat < riders.length; seat++)
		{
			riders[seat] = player(CartSeats.SEQ_FIRST + 3 * seat, MIDDLE, MIDDLE);
		}
		return riders;
	}

	@Test
	public void allSixRidersAreDrawnAndEveryoneElseAsBefore() throws Exception
	{
		Player first = player(STANDING, MIDDLE, MIDDLE);
		Player[] riders = riders();
		player(STANDING, MIDDLE, MIDDLE); // under the first, as ever
		Player walking = player(STANDING, MIDDLE + 4, MIDDLE);
		addPlayers(true);

		Set<Renderable> expected = new HashSet<>(Arrays.asList(riders));
		expected.add(first);
		expected.add(walking);
		assertEquals(expected, drawn());
		assertEquals("zones a cart may reach out of are drawn", 725 + CartSeats.REACH, CartSeats.zoneRadius(724.1), 0);
	}

	@Test
	public void ridersKeepTheirPoseInACrowd() throws Exception
	{
		Player walker = player(STANDING, MIDDLE, MIDDLE);
		Player[] riders = riders();
		field("db", "au").set(field("client", "dp").get(null), hidden(201, PLAYERS));
		addPlayers(true);
		Field unposed = field("cz", "af");
		assertEquals(true, unposed.get(walker));
		for (Player rider : riders)
		{
			assertEquals(false, unposed.get(rider));
		}
	}

	@Test
	public void hidingPlayersHidesRiders() throws Exception
	{
		Player[] riders = riders();
		when(callbacks.draw(riders[2], false)).thenReturn(false);
		addPlayers(true);
		Set<Renderable> expected = new HashSet<>(Arrays.asList(riders));
		expected.remove(riders[2]);
		assertEquals(expected, drawn());
	}
}
