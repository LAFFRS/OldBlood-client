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
import java.util.Set;
import java.util.TreeSet;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.Menu;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.hooks.Callbacks;
import org.junit.After;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class CartSeatsTest
{
	private static final int STANDING = 808;

	@After
	public void after()
	{
		CartSeats.setClient(null);
	}

	private static byte[] original(String name) throws IOException
	{
		try (InputStream in = CartSeatsTest.class.getClassLoader().getResourceAsStream(name + ".class"))
		{
			return in.readAllBytes();
		}
	}

	private static Player player(int idle)
	{
		Player player = mock(Player.class);
		when(player.getIdlePoseAnimation()).thenReturn(idle);
		when(player.getPoseAnimation()).thenReturn(idle);
		when(player.getLocalLocation()).thenReturn(new LocalPoint(6464, 6464, -1));
		return player;
	}

	private static Player rider(int seat)
	{
		return player(CartSeats.SEQ_FIRST + 3 * seat);
	}

	/** The real game classes, patched: each patch finds its place, and Java's verifier accepts the result. */
	@Test
	public void patchesTheGame() throws Exception
	{
		OldBloodClassLoader loader = new OldBloodClassLoader(CartSeatsTest.class.getClassLoader(), "ab".repeat(128), 43594);
		Set<String> classes = new TreeSet<>();
		CartPatches.PATCHES.forEach(p -> classes.add(p.owner));
		for (String name : classes)
		{
			byte[] before = original(name);
			assertNotSame(name, before, CartPatches.patch(name, before));
			Class.forName(name, true, loader);
		}
		byte[] other = original("sd");
		assertSame(other, CartPatches.patch("sd", other));
	}

	/** Anything but the class that is expected is left alone. */
	@Test
	public void leavesAnUnexpectedClassAlone() throws Exception
	{
		byte[] scene = original("eu");
		assertSame(scene, CartPatches.patch("mc", scene));
	}

	@Test
	public void theMethodsPatchedInExist()
	{
		for (CartPatches.Patch patch : CartPatches.PATCHES)
		{
			for (String name : new String[]{patch.call, patch.call2})
			{
				assertTrue(name, name == null || java.util.Arrays.stream(CartSeats.class.getMethods()).anyMatch(m -> m.getName().equals(name)));
			}
		}
	}

	@Test
	public void onlyRidersAreRiders()
	{
		for (int seq = CartSeats.SEQ_FIRST; seq <= CartSeats.SEQ_LAST; seq++)
		{
			assertEquals((seq - CartSeats.SEQ_FIRST) / 3, CartSeats.seatOf(player(seq)));
		}
		for (int seq : new int[]{-1, 0, STANDING, CartSeats.SEQ_FIRST - 1, CartSeats.SEQ_LAST + 1})
		{
			assertEquals(-1, CartSeats.seatOf(player(seq)));
		}
		Player walker = player(STANDING), rider = rider(2);
		assertTrue(CartSeats.fillsTile(6464, walker));
		assertFalse(CartSeats.fillsTile(6465, walker));
		assertFalse(CartSeats.fillsTile(6464, rider));
		assertTrue(CartSeats.standsStill(walker));
		assertFalse(CartSeats.standsStill(rider));
		assertTrue(CartSeats.temporary(rider));
		assertTrue(CartSeats.temporary(mock(ActorSpotAnim.class)));
		assertFalse(CartSeats.temporary(walker));
		assertFalse(CartSeats.temporary(null));
	}

	/** As the browser client's cart-seats.test.ts has it. */
	@Test
	public void aRiderIsDrawnAtTheirSeat()
	{
		Player rider = rider(5);
		int[][] facings = {{0, 41, 300}, {512, 300, -41}, {1024, -41, -300}, {1536, -300, 41}};
		for (int[] f : facings)
		{
			when(rider.getCurrentOrientation()).thenReturn(f[0]);
			assertEquals(6464 + f[1], CartSeats.drawnX(rider), 1);
			assertEquals(6464 + f[2], CartSeats.drawnY(rider), 1);
		}
		Player walker = player(STANDING);
		assertSame(walker.getLocalLocation(), CartSeats.drawnAt(walker));
	}

	/** The cart is seen by drawing a rider, and only then are zones just off the screen drawn. */
	@Test
	public void zonesReachAsFarAsACart() throws Throwable
	{
		assertEquals(725, CartSeats.zoneRadius(724.1), 0);
	}

	@Test
	public void aRiderIsInTheMenuOnce()
	{
		Player rider = rider(1), other = rider(3), walker = player(STANDING);
		Client client = mock(Client.class);
		Callbacks callbacks = mock(Callbacks.class);
		Menu menu = mock(Menu.class);
		MenuEntry entry = mock(MenuEntry.class), walkersEntry = mock(MenuEntry.class);
		when(client.getCallbacks()).thenReturn(callbacks);
		when(callbacks.draw(any(Renderable.class), anyBoolean())).thenReturn(true);
		when(client.getMenu()).thenReturn(menu);
		when(entry.getPlayer()).thenReturn(rider);
		when(walkersEntry.getPlayer()).thenReturn(walker);
		when(menu.getMenuEntries()).thenReturn(new MenuEntry[]{mock(MenuEntry.class), entry, walkersEntry});
		CartSeats.setClient(client);
		assertFalse(CartSeats.inMenu(rider, false));
		assertTrue(CartSeats.inMenu(other, false));
		assertTrue("as the game has it", CartSeats.inMenu(walker, false));
		when(callbacks.draw(other, false)).thenReturn(false);
		assertFalse("hidden", CartSeats.inMenu(other, false));
	}
}
