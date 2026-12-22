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

import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.function.DoubleSupplier;

/** The real cache bytes the tests use (server repo tools/oldblood/particles/assets/particles718.json). */
final class Particle718Fixtures
{
	/** Emitter 68: graphic 820's chimney faces (the smoke puffs). */
	static final byte[] EMITTER_68 = Base64.getDecoder().decode(
		"AQAAAAAAAAAAAwAAAAAAAAAAHwAOAAcbAAgcZAcAHgAoCACAAMAM/w4AAA8DMRABf/9//wETARRkGBgeGhU8FgAAAAAXAAY8////ZP//zBIA////AA==");
	/** Emitter 69: graphic 820's chimney top (the rising smoke column, prewarmed). */
	static final byte[] EMITTER_69 = Base64.getDecoder().decode(
		"AQAAB/8CDwIoAwAGZmYACZmZBAEGHwAPABkbAFAcZAcBLAJYCAAgAEAOAfQPAywQAX//f/8BEwEUPBoVZAYeMzMzFJmZmRIAZmZmAA==");
	/** Effector 6 (in the asset file; graphic 820 does not use it). */
	static final byte[] EFFECTOR_6 = Base64.getDecoder().decode("AQAABgIDAAAAAAAAA9gAAAAAAA==");

	/** graphics."820" of the asset file: type, then the three corners. */
	static final int[][] GRAPHIC_820 = {
		{68, 57, -271, 0, -57, -271, 0, -57, -1, 0},
		{68, 57, -271, 0, -57, -1, 0, 57, -1, 0},
		{69, 0, -366, 6, -6, -366, -6, 6, -366, -6},
	};

	private Particle718Fixtures()
	{
	}

	/** Group 720 bytes for graphic 820, as build_particles_718.cjs writes them. */
	static byte[] graphic820()
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(1);
		out.write(GRAPHIC_820.length);
		for (int[] e : GRAPHIC_820)
		{
			for (int v : e)
			{
				out.write((v >> 8) & 0xff);
				out.write(v & 0xff);
			}
		}
		return out.toByteArray();
	}

	/** A config source holding graphic 820, emitters 68 and 69 and effector 6. */
	static Particle718Data.Library library()
	{
		byte[] g820 = graphic820();
		return new Particle718Data.Library((group, file) ->
		{
			if (group == Particle718Data.GROUP_GRAPHICS && file == 820)
			{
				return g820;
			}
			if (group == Particle718Data.GROUP_EMITTERS && file == 68)
			{
				return EMITTER_68;
			}
			if (group == Particle718Data.GROUP_EMITTERS && file == 69)
			{
				return EMITTER_69;
			}
			if (group == Particle718Data.GROUP_EFFECTORS && file == 6)
			{
				return EFFECTOR_6;
			}
			return null;
		});
	}

	/** mulberry32, the same seeded source the browser numbers below were made with. */
	static DoubleSupplier mulberry32(int seed)
	{
		int[] a = {seed};
		return () ->
		{
			a[0] = a[0] + 0x6D2B79F5;
			int x = a[0];
			int t = (x ^ (x >>> 15)) * (1 | x);
			t = (t + ((t ^ (t >>> 7)) * (61 | t))) ^ t;
			return ((t ^ (t >>> 14)) & 0xffffffffL) / 4294967296.0;
		};
	}
}
