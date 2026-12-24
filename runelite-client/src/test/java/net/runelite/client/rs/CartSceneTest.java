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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.api.hooks.Callbacks;
import org.junit.After;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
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
		OPAQUE = 592685589, FACING = -1958566375, CYCLE = -767046959;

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
		for (Class<?> c = client.getClass(); c != null; c = c.getSuperclass())
		{
			for (Field f : c.getDeclaredFields())
			{
				if (f.getType() == Thread.class && f.getName().equals("rj")) // there is another "rj"
				{
					f.setAccessible(true);
					f.set(client, Thread.currentThread());
				}
			}
		}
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
			if (c.getParameterCount() == args.length && (args.length != 1 || !(args[0] instanceof byte[]) || c.getParameterTypes()[0] == byte[].class))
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
		return places().keySet();
	}

	/** What is in the scene: where, and which way it faces. */
	private Map<Renderable, int[]> places() throws Exception
	{
		Map<Renderable, int[]> drawn = new HashMap<>();
		for (Object object : (Object[]) field("eu", "kx").get(scene))
		{
			if (object != null)
			{
				add(drawn, (GameObject) object);
			}
		}
		for (Object[] zones : (Object[][]) field("eu", "xd").get(scene))
		{
			for (Object zone : zones)
			{
				for (Object object : (List<?>) field("rl17", "ej").get(zone))
				{
					add(drawn, (GameObject) object);
				}
			}
		}
		return drawn;
	}

	private static void add(Map<Renderable, int[]> drawn, GameObject object)
	{
		drawn.put(object.getRenderable(), new int[]{object.getX(), object.getY(), object.getModelOrientation()});
	}

	/** Moves players, all alike, and starts the next frame, `cycle` client cycles into the game. */
	private void place(int cycle, int x, int y, int facing, Player... moved) throws Exception
	{
		for (Player player : moved)
		{
			field("da", "ba").set(player, hidden(x, X));
			field("da", "bv").set(player, hidden(y, Y));
			field("da", "bc").set(player, hidden(facing, FACING));
		}
		field("client", "cx").set(null, hidden(cycle, CYCLE));
		field("client", "mu").set(null, hidden(7 + cycle, FRAME));
		for (Object[] zones : (Object[][]) field("eu", "xd").get(scene))
		{
			for (Object zone : zones)
			{
				((List<?>) field("rl17", "ej").get(zone)).clear();
			}
		}
	}

	/** A spot animation on a player, by the game's own code, from a definition with nothing in it. */
	private ActorSpotAnim spot(Player player, int key, int id) throws Exception
	{
		Object definitions = field("ol", "ae").get(null);
		Object definition = make("ol", make("ze", (Object) new byte[]{0}), id);
		Method put = definitions.getClass().getDeclaredMethod("jc", definitions.getClass(), Class.forName("we", true, game), long.class);
		put.setAccessible(true);
		put.invoke(null, definitions, definition, (long) id);
		player.createSpotAnim(key, id, 0, 0);
		for (ActorSpotAnim spot : player.getSpotAnims())
		{
			if (spot.getId() == id)
			{
				return spot;
			}
		}
		throw new AssertionError(id);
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

	/** A tile north and round to the east, a frame a cycle, the riders first in the list one time and last the next. */
	@Test
	public void theHorseTurnsFirstAndTheCartFollowsWithEveryoneInIt() throws Exception
	{
		Player[] riders = riders();
		ActorSpotAnim horse = spot(riders[0], 20, 58101), cart = spot(riders[0], 21, 58104), splash = spot(riders[4], 1, 100);
		int x = MIDDLE, y = MIDDLE, facing = 1024, bent = 0;
		for (int cycle = 1; cycle <= 200; cycle++)
		{
			x += cycle > 32 && cycle <= 160 ? 4 : 0;
			y += cycle <= 32 ? 4 : 0;
			facing = cycle <= 32 ? 1024 : Math.min(1536, facing + 32);
			place(cycle, x, y, facing, riders);
			addPlayers(true);

			Map<Renderable, int[]> at = places();
			int[] h = at.get(horse), c = at.get(cart);
			for (Player rider : riders)
			{
				assertArrayEquals("cycle " + cycle, c, at.get(rider));
			}
			assertArrayEquals(c, at.get(splash));
			assertArrayEquals(new int[]{x, y}, new int[]{h[0], h[1]});
			double bend = CartTrailer.turn(h[2] - c[2]);
			bent = Math.max(bent, (int) bend);
			// Both are on the hinge, behind the horse and at the front of the cart.
			for (int axis = 0; axis < 2; axis++)
			{
				assertEquals(h[axis] + hinge(h[2], axis), c[axis] + hinge(c[2], axis), 1.5);
			}
			// Names and hits go to the seat where it is now.
			double turned = c[2] * Math.PI / 1024;
			assertEquals(c[0] + 41 * Math.cos(turned) + 300 * Math.sin(turned), CartSeats.drawnX(riders[5]), 2);
			assertEquals(c[1] + 300 * Math.cos(turned) - 41 * Math.sin(turned), CartSeats.drawnY(riders[5]), 2);
		}
		assertTrue("bent " + bent, bent > 150 && bent <= CartTrailer.MAX_BEND + 1);
		assertEquals(1536, places().get(horse)[2]);

		// Put down elsewhere: straight at once.
		place(201, MIDDLE + 20 * 128, MIDDLE, 512, riders);
		addPlayers(true);
		assertArrayEquals(new int[]{MIDDLE + 20 * 128, MIDDLE, 512}, places().get(cart));
		assertArrayEquals(new int[]{MIDDLE + 20 * 128, MIDDLE, 512}, places().get(horse));
	}

	private static double hinge(int angle, int axis)
	{
		return CartTrailer.HINGE * (axis == 0 ? Math.sin(angle * Math.PI / 1024) : Math.cos(angle * Math.PI / 1024));
	}

	@Test
	public void twoCartsKeepTheirOwnPassengers() throws Exception
	{
		Player[] a = riders(), b = riders();
		place(1, MIDDLE - 256, MIDDLE, 1536, a);
		place(1, MIDDLE + 256, MIDDLE, 512, b);
		addPlayers(true);
		for (int cycle = 2; cycle <= 130; cycle++)
		{
			place(cycle, MIDDLE - 256 + 4 * cycle, MIDDLE, 1536, a);
			place(cycle, MIDDLE + 256 - 4 * cycle, MIDDLE, 512, b);
			addPlayers(true);
			for (int seat = 0; seat < a.length; seat++)
			{
				assertEquals(a[0], CartSeats.driverOf(a[seat]));
				assertEquals(b[0], CartSeats.driverOf(b[seat]));
			}
		}
	}

	@Test
	public void otherPlayersSpotAnimationsAreWhereTheyWere() throws Exception
	{
		Player walker = player(STANDING, MIDDLE + 4, MIDDLE);
		ActorSpotAnim spot = spot(walker, 1, 100);
		riders();
		place(1, MIDDLE + 4, MIDDLE, 700, walker);
		addPlayers(true);
		assertArrayEquals(new int[]{MIDDLE + 4, MIDDLE, 700}, places().get(spot));
	}
}
