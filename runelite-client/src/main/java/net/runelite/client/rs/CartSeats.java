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

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.coords.LocalPoint;

/**
 * Riders of a horse and cart (server/plugins/oldblood/cart). Up to six players stand on ONE tile and take the same
 * steps; each one's render sequences move the body to their own seat, up to two and a half tiles from the middle of the
 * tile. The game draws one player per tile, at most five things per tile, and stands idle players still in a big crowd;
 * none of that may happen to a cart. What belongs over a head goes over the seat, and a rider is in the menu once.
 * <p>
 * The game's classes call these methods where {@link CartPatches} points them here. For everybody who is not in a cart
 * they do what the game did.
 * <p>
 * A rider is known by the idle render sequence alone: {@link #SEQ_FIRST} + 3 * seat + gait (0 stand, 1 walk, 2 run), as
 * tools/oldblood/cart/ids.json hands them out. The browser client has the same numbers in cartSeats.ts.
 */
@Slf4j
public final class CartSeats
{
	static final int SEQ_FIRST = 50120;
	static final int SEQ_LAST = 50137;
	/**
	 * Where each seat is, in 128ths of a tile, for a cart facing south: x east, then y north, which is behind the
	 * horse. The driver, the seat beside them, the middle bench, the back bench.
	 */
	static final int[][] SEATS = {{-41, 104}, {41, 104}, {-41, 200}, {41, 200}, {-41, 300}, {41, 300}};
	/** How far the cart reaches past the middle of its tile (its back wheels and tailgate), with a little to spare. */
	static final int REACH = 480;
	private static final long SEEN_NANOS = 1_000_000_000L;

	private static final MethodType DRAW = MethodType.methodType(boolean.class, Scene.class, int.class, int.class,
		int.class, int.class, int.class, Renderable.class, int.class, long.class, boolean.class);
	private static final MethodType DRAW_TEMPORARY = MethodType.methodType(boolean.class, Scene.class, int.class, int.class,
		int.class, int.class, Renderable.class, int.class, long.class);

	private static Client client;
	/** The game's own ways of adding something to the scene for this frame: a tile's object, and a spot animation. */
	private static MethodHandle draw;
	private static MethodHandle drawTemporary;
	private static boolean seen;
	private static long seenAt;

	private CartSeats()
	{
	}

	static void setClient(Client c)
	{
		client = c;
		draw = drawTemporary = null; // another client has classes of its own
		seen = false;
	}

	/** The seat (0 the driver) an actor sits in, or -1 for everybody who is not in a cart. */
	static int seatOf(Actor actor)
	{
		int idle = actor.getIdlePoseAnimation();
		return idle >= SEQ_FIRST && idle <= SEQ_LAST ? (idle - SEQ_FIRST) / 3 : -1;
	}

	/** Whether an idle player in a big crowd is drawn without their pose. A rider would then stand in the road. */
	public static boolean standsStill(Actor actor)
	{
		return actor.getPoseAnimation() == actor.getIdlePoseAnimation() && seatOf(actor) < 0;
	}

	/** Whether the one-player-a-tile rule is for this player: on the middle of a tile (across), and not in a cart. */
	public static boolean fillsTile(int x, Actor actor)
	{
		return (x & 127) == 64 && seatOf(actor) < 0;
	}

	/**
	 * Adds a player to the scene. A rider goes in the way spot animations do, for a tile holds five objects at most and
	 * a cart has six riders. The horse and cart are the driver's spot animations, drawn when this says they were.
	 */
	public static boolean drawPlayer(Scene scene, int plane, int x, int y, int height, int radius, Renderable player,
		int orientation, long tag, boolean moving) throws Throwable
	{
		if (draw == null)
		{
			findMethods(scene.getClass());
		}
		int seat = player instanceof Actor ? seatOf((Actor) player) : -1;
		if (seat < 0)
		{
			return (boolean) draw.invokeExact(scene, plane, x, y, height, radius, player, orientation, tag, moving);
		}
		seen = true;
		seenAt = System.nanoTime();
		boolean drawn = (boolean) drawTemporary.invokeExact(scene, plane, x, y, height, player, orientation, tag);
		// Hiding other players must not leave you riding on thin air.
		return drawn || seat == 0 && localPlayerRides();
	}

	private static boolean localPlayerRides()
	{
		Player local = client == null ? null : client.getLocalPlayer();
		return local != null && seatOf(local) >= 0;
	}

	/** The renderables the game keeps only for the frame, which the software renderer looks for by their type. */
	public static boolean temporary(Object renderable)
	{
		return renderable instanceof ActorSpotAnim || renderable instanceof Player && seatOf((Player) renderable) >= 0;
	}

	/** The radius the game checks an 8x8 zone against the screen with: a cart reaches out of its zone. */
	public static double zoneRadius(double radius)
	{
		if (seen && System.nanoTime() - seenAt > SEEN_NANOS)
		{
			seen = false;
		}
		return Math.ceil(radius) + (seen ? REACH : 0);
	}

	/**
	 * Whether a player's options go in the menu. A stack is listed through each rider under the mouse, and the horse and
	 * cart count as their driver, so a rider already in the menu is left out.
	 */
	public static boolean inMenu(Renderable player, boolean ui)
	{
		if (client == null)
		{
			return true;
		}
		if (!client.getCallbacks().draw(player, ui))
		{
			return false;
		}
		if (player instanceof Player && seatOf((Player) player) >= 0)
		{
			for (MenuEntry entry : client.getMenu().getMenuEntries())
			{
				if (entry.getPlayer() == player)
				{
					return false;
				}
			}
		}
		return true;
	}

	/** Where an actor is drawn: their place, or their seat when they are in a cart. */
	public static LocalPoint drawnAt(Actor actor)
	{
		LocalPoint at = actor.getLocalLocation();
		int seat = seatOf(actor);
		if (seat < 0)
		{
			return at;
		}
		int side = SEATS[seat][0], back = SEATS[seat][1];
		int angle = actor.getCurrentOrientation() & 2047;
		int sin = Perspective.SINE[angle], cos = Perspective.COSINE[angle];
		return new LocalPoint(at.getX() + (side * cos + back * sin >> 16), at.getY() + (back * cos - side * sin >> 16),
			at.getWorldView());
	}

	public static int drawnX(Actor actor)
	{
		return drawnAt(actor).getX();
	}

	public static int drawnY(Actor actor)
	{
		return drawnAt(actor).getY();
	}

	private static synchronized void findMethods(Class<?> scene) throws IllegalAccessException
	{
		drawTemporary = find(scene, "gi", DRAW_TEMPORARY);
		draw = find(scene, "cw", DRAW);
	}

	/** The scene's public static method of this name, taking what {@code as} gives it. */
	private static MethodHandle find(Class<?> scene, String name, MethodType as) throws IllegalAccessException
	{
		List<Class<?>> parameters = as.parameterList();
		for (Method method : scene.getMethods())
		{
			Class<?>[] types = method.getParameterTypes();
			if (method.getName().equals(name) && Modifier.isStatic(method.getModifiers()) && types.length == parameters.size()
				&& types[0] == scene && Arrays.stream(types).filter(Class::isPrimitive).count() == parameters.stream().filter(Class::isPrimitive).count())
			{
				return MethodHandles.publicLookup().unreflect(method).asType(as);
			}
		}
		throw new IllegalStateException("the game's scene has no " + name);
	}
}
