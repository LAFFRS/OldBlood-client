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

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * The particle textures as one array of {@link #SIZE} square RGBA layers, filled as emitters first need
 * them. Layer 0 is a soft white dot, what every particle drew before textures (and still draws when its
 * texture is missing). The 718 GL client modulates the texture by the particle's colour and alpha and
 * alpha-blends it, which ParticlePass718 copies. {@link #version()} changes when a layer is added. The
 * browser client's twin is render/particles/ParticleScene718.ts ParticleTextures718.
 */
public final class ParticleTextures718
{
	/** Side of every layer; a baked texture of another size is resampled. */
	public static final int SIZE = 64;
	/** Layers in the array (layer 0 is the soft dot). */
	public static final int MAX_LAYERS = 32;

	private final byte[] pixels = new byte[MAX_LAYERS * SIZE * SIZE * 4];
	private final Map<Integer, Integer> layers = new HashMap<>();
	private int count = 1;
	private int version = 1;

	public ParticleTextures718()
	{
		for (int y = 0; y < SIZE; y++)
		{
			for (int x = 0; x < SIZE; x++)
			{
				double u = (x + 0.5) / SIZE * 2 - 1;
				double v = (y + 0.5) / SIZE * 2 - 1;
				double d = u * u + v * v;
				int o = (y * SIZE + x) * 4;
				pixels[o] = pixels[o + 1] = pixels[o + 2] = (byte) 255;
				pixels[o + 3] = (byte) (d >= 1 ? 0 : Math.round((1 - d) * (1 - d) * 255));
			}
		}
	}

	/** The layer of texture {@code id} (adding it on first use), or 0: no texture, not in the cache, or no room. */
	public int layer(int id, IntFunction<Particle718Data.Texture> find)
	{
		if (id < 0)
		{
			return 0;
		}
		Integer known = layers.get(id);
		if (known != null)
		{
			return known;
		}
		int layer = 0;
		Particle718Data.Texture t = find.apply(id);
		if (t != null && count < MAX_LAYERS)
		{
			layer = count++;
			int base = layer * SIZE * SIZE * 4;
			for (int y = 0; y < SIZE; y++)
			{
				for (int x = 0; x < SIZE; x++)
				{
					int from = ((y * t.size / SIZE) * t.size + x * t.size / SIZE) * 4;
					System.arraycopy(t.rgba, from, pixels, base + (y * SIZE + x) * 4, 4);
				}
			}
			version++;
		}
		layers.put(id, layer);
		return layer;
	}

	/** All layers, RGBA, layer after layer. */
	public byte[] pixels()
	{
		return pixels;
	}

	public int count()
	{
		return count;
	}

	public int version()
	{
		return version;
	}
}
