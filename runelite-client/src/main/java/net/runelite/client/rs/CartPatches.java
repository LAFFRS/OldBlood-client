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

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Points revision 243's client classes at {@link CartSeats}, so all six riders of a horse and cart are drawn, named and
 * listed. Every change replaces instructions in a straight line by as many bytes, so nothing else in the method moves.
 * The instructions there are checked first; a class that is not what is expected is loaded unchanged.
 */
@Slf4j
final class CartPatches
{
	private static final String SEATS = "net/runelite/client/rs/CartSeats";
	private static final String ACTOR = "Lnet/runelite/api/Actor;", RENDERABLE = "Lnet/runelite/api/Renderable;", SCENE = "Lnet/runelite/api/Scene;";

	/**
	 * {@code find}: the bytes at {@code offset}, in hex, "??" for any (constants' places in the pool).
	 * {@code replace}: what goes there: hex, "=n" for the found byte n, "call" for {@code call}'s place in the pool,
	 * "call2" for {@code call2}'s; filled up with nops.
	 */
	@RequiredArgsConstructor
	static final class Patch
	{
		final String owner, method, descriptor;
		final int offset;
		final String find, replace;
		final String call, callDescriptor;
		final String call2, call2Descriptor;

		Patch(String owner, String method, String descriptor, int offset, String find, String replace, String call, String callDescriptor)
		{
			this(owner, method, descriptor, offset, find, replace, call, callDescriptor, null, null);
		}
	}

	static final List<Patch> PATCHES = List.of(
		// Adding players to the scene. In a crowd, "pose == idle pose" stands a player still; not a rider.
		new Patch("mc", "cs", "(Ldf;IZI)V", 136, "19 04 10 38 b6 ?? ?? 12 ?? 19 04 b4 ?? ?? 68 a0",
			"19 04 b8 call 04 00 00 00 00 00 00 00 00 00 =15", "standsStill", "(" + ACTOR + ")Z"),
		// "64 == (x & 127)", the start of the one-player-a-tile rule, and not in a cart.
		new Patch("mc", "cs", "(Ldf;IZI)V", 298, "10 40 19 04 b4 ?? ?? 12 ?? 68 10 7f 7e a0",
			"19 04 b4 =5 =6 12 =8 68 19 04 b8 call 99", "fillsTile", "(I" + ACTOR + ")Z"),
		new Patch("mc", "cs", "(Ldf;IZI)V", 366, "b8 ?? ??", "b8 call",
			"drawPlayer", "(" + SCENE + "IIIII" + RENDERABLE + "IJZ)Z"),
		// The player's spot animations: a cart's horse, and the cart, face their own ways.
		new Patch("mc", "cs", "(Ldf;IZI)V", 703, "b8 ?? ??", "b8 call",
			"drawSpot", "(" + SCENE + "IIII" + RENDERABLE + "IJ)Z"),
		// The software renderer's two passes draw a frame's temporary things if they are "instanceof" a spot animation.
		new Patch("eu", "rj", "(Lfx;I)V", 1112, "c1 ?? ?? 9a", "b8 call =3", "temporary", "(Ljava/lang/Object;)Z"),
		new Patch("eu", "ko", "(Lfx;IZ)V", 2952, "c1 ?? ?? 9a", "b8 call =3", "temporary", "(Ljava/lang/Object;)Z"),
		// The GPU plugin's zones: Math.ceil of the zone's radius.
		new Patch("eu", "nt", "(Lrl17;II)Z", 142, "b8 ?? ?? 8e", "b8 call =3", "zoneRadius", "(D)D"),
		// Adding a player's options to the menu: whether they are hidden.
		new Patch("xy", "ge", "(Lcz;IIIII)V", 0, "2a 03 b8 ?? ?? 36 06", "=0 =1 b8 call =5 =6", "inMenu", "(" + RENDERABLE + "Z)Z"),
		// What the game draws over a head: from the actor's x and y.
		new Patch("dw", "ak", "(Ldf;Lda;II)V", 0, "2a 2b b4 ?? ?? 12 ?? 68 12 ?? 2b b4 ?? ?? 68 1c",
			"2a 2b b8 call 2b b8 call2 00 00 00 00 00 00 1c", "drawnX", "(" + ACTOR + ")I", "drawnY", "(" + ACTOR + ")I"),
		// What plugins draw over a head: from the actor's local location.
		new Patch("da", "getCanvasTextLocation", "(Ljava/awt/Graphics2D;Ljava/lang/String;I)Lnet/runelite/api/Point;", 0,
			"2a b6 ?? ?? 3a 04", "2a b8 call =4 =5", "drawnAt", "(" + ACTOR + ")Lnet/runelite/api/coords/LocalPoint;"),
		new Patch("da", "getCanvasImageLocation", "(Ljava/awt/image/BufferedImage;I)Lnet/runelite/api/Point;", 0,
			"2a b6 ?? ??", "2a b8 call", "drawnAt", "(" + ACTOR + ")Lnet/runelite/api/coords/LocalPoint;"));

	private CartPatches()
	{
	}

	/** The class with its patches in, or {@code b} itself when it has none or isn't what is expected. */
	static byte[] patch(String name, byte[] b)
	{
		List<Patch> patches = PATCHES.stream().filter(p -> p.owner.equals(name)).collect(Collectors.toList());
		if (patches.isEmpty())
		{
			return b;
		}
		try
		{
			return apply(b, patches);
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("unable to patch client class {} for the horse and cart, loading it without", name, e);
			return b;
		}
	}

	private static byte[] apply(byte[] b, List<Patch> patches) throws IOException
	{
		int count = u2(b, 8);
		String[] utf8 = new String[count];
		int end = 10;
		for (int i = 1; i < count; i++)
		{
			int tag = b[end];
			switch (tag)
			{
				case 1:
					utf8[i] = new String(b, end + 3, u2(b, end + 1), StandardCharsets.UTF_8);
					end += 3 + u2(b, end + 1);
					break;
				case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18:
					end += 5;
					break;
				case 5: case 6:
					end += 9;
					i++; // takes two slots
					break;
				case 7: case 8: case 16: case 19: case 20:
					end += 3;
					break;
				case 15:
					end += 4;
					break;
				default:
					throw new IllegalStateException("unknown constant pool tag " + tag);
			}
		}

		byte[] code = b.clone();
		ByteArrayOutputStream pool = new ByteArrayOutputStream();
		DataOutputStream out = new DataOutputStream(pool);
		int next = count;
		for (Patch p : patches)
		{
			int call = next + 5;
			next = addMethod(out, next, p.call, p.callDescriptor);
			int call2 = next + 5;
			if (p.call2 != null)
			{
				next = addMethod(out, next, p.call2, p.call2Descriptor);
			}
			int at = codeOf(b, end, utf8, p) + p.offset;
			String[] find = p.find.split(" ");
			byte[] found = new byte[find.length];
			for (int i = 0; i < find.length; i++)
			{
				found[i] = b[at + i];
				if (!find[i].equals("??") && (found[i] & 0xff) != Integer.parseInt(find[i], 16))
				{
					throw new IllegalStateException(p.owner + "." + p.method + " is not the one expected at " + (p.offset + i));
				}
			}
			int to = at;
			for (String r : p.replace.split(" "))
			{
				if (r.startsWith("call"))
				{
					int index = r.equals("call") ? call : call2;
					code[to++] = (byte) (index >> 8);
					code[to++] = (byte) index;
				}
				else
				{
					code[to++] = r.charAt(0) == '=' ? found[Integer.parseInt(r.substring(1))] : (byte) Integer.parseInt(r, 16);
				}
			}
			if (to != at + find.length)
			{
				throw new IllegalStateException("the patch of " + p.owner + "." + p.method + " at " + p.offset + " changes its length");
			}
		}

		ByteArrayOutputStream patched = new ByteArrayOutputStream(b.length + pool.size());
		patched.write(code, 0, 8);
		patched.write(next >> 8);
		patched.write(next);
		patched.write(code, 10, end - 10);
		pool.writeTo(patched);
		patched.write(code, end, code.length - end);
		return patched.toByteArray();
	}

	/** Adds six constants, the last of them the method of {@link CartSeats}; returns the next free place. */
	private static int addMethod(DataOutputStream out, int at, String name, String descriptor) throws IOException
	{
		if (at + 6 > 0xffff)
		{
			throw new IllegalStateException("the constant pool is full");
		}
		for (String text : new String[]{SEATS, name, descriptor})
		{
			out.writeByte(1);
			out.writeUTF(text);
		}
		out.writeByte(7);
		out.writeShort(at);
		out.writeByte(12);
		out.writeShort(at + 1);
		out.writeShort(at + 2);
		out.writeByte(10);
		out.writeShort(at + 3);
		out.writeShort(at + 4);
		return at + 6;
	}

	/** Where the instructions of a patch's method start. */
	private static int codeOf(byte[] b, int poolEnd, String[] utf8, Patch p)
	{
		int at = poolEnd + 6; // access, this, super
		at += 2 + 2 * u2(b, at); // interfaces
		for (int kind = 0; kind < 2; kind++) // fields, then methods
		{
			int members = u2(b, at);
			at += 2;
			for (int m = 0; m < members; m++)
			{
				boolean wanted = kind == 1 && p.method.equals(utf8[u2(b, at + 2)]) && p.descriptor.equals(utf8[u2(b, at + 4)]);
				int attributes = u2(b, at + 6);
				at += 8;
				for (int a = 0; a < attributes; a++)
				{
					if (wanted && "Code".equals(utf8[u2(b, at)]))
					{
						return at + 14; // name, length, max stack, max locals, code length
					}
					at += 6 + (u2(b, at + 2) << 16 | u2(b, at + 4));
				}
			}
		}
		throw new IllegalStateException(p.owner + " has no " + p.method + p.descriptor);
	}

	private static int u2(byte[] b, int off)
	{
		return (b[off] & 0xff) << 8 | b[off + 1] & 0xff;
	}
}
