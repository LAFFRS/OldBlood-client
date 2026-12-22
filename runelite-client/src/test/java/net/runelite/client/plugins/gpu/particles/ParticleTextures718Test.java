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
package net.runelite.client.plugins.gpu.particles;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import org.junit.Test;

/** The same checks as the browser client's particles718.test.ts "textures" block. */
public class ParticleTextures718Test
{
	private static final int S = ParticleTextures718.SIZE;

	private static byte[] texture(int size, int format)
	{
		byte[] b = new byte[2 + size * size * 4];
		b[0] = (byte) format;
		b[1] = (byte) size;
		for (int i = 2; i < b.length; i++)
		{
			b[i] = (byte) (i - 1);
		}
		return b;
	}

	@Test
	public void readsTextures()
	{
		Particle718Data.Texture t = Particle718Data.readTexture(texture(2, 1));
		assertEquals(2, t.size);
		assertEquals(16, t.rgba.length);
		assertEquals(1, t.rgba[0]);
	}

	@Test(expected = IllegalArgumentException.class)
	public void unknownTextureFormatThrows()
	{
		Particle718Data.readTexture(texture(2, 2));
	}

	@Test(expected = IllegalArgumentException.class)
	public void shortTextureThrows()
	{
		Particle718Data.readTexture(new byte[]{1, 2, 0, 0, 0, 0});
	}

	@Test
	public void libraryReadsGroup722AndMissingIsNone()
	{
		Particle718Data.Library lib = new Particle718Data.Library((group, file) -> group == Particle718Data.GROUP_TEXTURES && file == 649 ? texture(2, 1) : null);
		assertEquals(2, lib.texture(649).size);
		assertNull(lib.texture(650));
		assertNull(lib.texture(-1));
	}

	@Test
	public void layers()
	{
		ParticleTextures718 tex = new ParticleTextures718();
		byte[] px = tex.pixels();
		int centre = ((S / 2) * S + S / 2) * 4;
		assertTrue("layer 0 is the old soft dot", (px[centre + 3] & 0xff) > 240 && px[3] == 0);
		assertEquals("no texture: the dot", 0, tex.layer(-1, id -> null));
		assertEquals("missing texture: the dot", 0, tex.layer(5, id -> null));
		int version = tex.version();
		Particle718Data.Texture small = Particle718Data.readTexture(texture(2, 1));
		assertEquals(1, tex.layer(649, id -> small));
		assertEquals("a texture gets one layer", 1, tex.layer(649, id ->
		{
			fail("looked up twice");
			return null;
		}));
		assertNotEquals("a new layer bumps the version", version, tex.version());
		int base = S * S * 4;
		assertArrayEquals("resampled: top left", new byte[]{1, 2, 3, 4}, java.util.Arrays.copyOfRange(px, base, base + 4));
		int topRight = base + (S - 1) * 4;
		assertArrayEquals("resampled: top right", new byte[]{5, 6, 7, 8}, java.util.Arrays.copyOfRange(px, topRight, topRight + 4));
		for (int i = tex.count(); i < ParticleTextures718.MAX_LAYERS; i++)
		{
			tex.layer(1000 + i, id -> small);
		}
		assertEquals("a full array falls back to the dot", 0, tex.layer(5000, id -> small));
	}
}
