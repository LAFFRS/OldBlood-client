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

import net.runelite.client.plugins.gpu.particles.Particle718Data.Effector;
import net.runelite.client.plugins.gpu.particles.Particle718Data.EmitterType;
import net.runelite.client.plugins.gpu.particles.Particle718Data.GraphicEmitter;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** Expected values are what the browser client's Particle718Data.ts decodes from the same bytes. */
public class Particle718DataTest
{
	@Test
	public void emitter68()
	{
		EmitterType e = Particle718Data.readEmitter(68, Particle718Fixtures.EMITTER_68);
		assertEquals(68, e.id);
		assertArrayEquals(new int[]{0, 0}, e.angleH);
		assertArrayEquals(new int[]{0, 0}, e.angleV);
		assertArrayEquals(new int[]{0, 0}, e.speed);
		assertArrayEquals(new int[]{229376, 114688}, e.size);
		assertArrayEquals(new int[]{1023410175, 1694498764}, e.colour);
		assertArrayEquals(new int[]{30, 40}, e.life);
		assertArrayEquals(new int[]{128, 192}, e.rate);
		assertNull(e.globalEffectors);
		assertEquals(-1, e.floorKill);
		assertEquals(-2, e.ceilKill);
		assertEquals(0, e.prewarm);
		assertEquals(817, e.texture);
		assertNotNull(e.cycle);
		assertTrue(e.cycle.activeFirst);
		assertEquals(32767, e.cycle.switchAt);
		assertEquals(32767, e.cycle.length);
		assertTrue(e.cycle.periodic);
		assertEquals(16777215, e.fadeColour);
		assertEquals(1, e.minSetting);
		assertEquals(100, e.colourFade);
		assertEquals(60, e.alphaFade);
		assertEquals(0, e.endSpeed);
		assertEquals(0, e.speedChange);
		assertFalse(e.uniformColour);
		assertEquals(131072, e.endSize);
		assertEquals(100, e.sizeChange);
		assertTrue(e.textureAlways);
	}

	@Test
	public void emitter69()
	{
		EmitterType e = Particle718Data.readEmitter(69, Particle718Fixtures.EMITTER_69);
		assertArrayEquals(new int[]{0, 16376}, e.angleH);
		assertArrayEquals(new int[]{4216, 4416}, e.angleV);
		assertArrayEquals(new int[]{419430, 629145}, e.speed);
		assertArrayEquals(new int[]{1, 6}, e.drag);
		assertArrayEquals(new int[]{245760, 409600}, e.size);
		assertArrayEquals(new int[]{506671923, 345610649}, e.colour);
		assertArrayEquals(new int[]{300, 600}, e.life);
		assertArrayEquals(new int[]{32, 64}, e.rate);
		assertEquals(-2, e.floorKill);
		assertEquals(500, e.prewarm);
		assertEquals(812, e.texture);
		assertEquals(6710886, e.fadeColour);
		assertEquals(60, e.colourFade);
		assertEquals(100, e.alphaFade);
		assertEquals(-1, e.endSpeed);
		assertTrue(e.uniformColour);
		assertEquals(1310720, e.endSize);
		assertFalse(e.textureAlways);
	}

	@Test
	public void effector6()
	{
		Effector f = Particle718Data.readEffector(6, Particle718Fixtures.EFFECTOR_6);
		assertEquals(0, f.kind);
		assertArrayEquals(new int[]{0, 984, 0}, f.force);
		assertEquals(2, f.scope);
		assertFalse(f.moveDirect);
	}

	@Test
	public void graphic820()
	{
		GraphicEmitter[] g = Particle718Data.readGraphic(Particle718Fixtures.graphic820());
		assertEquals(3, g.length);
		assertEquals(68, g[0].type);
		assertEquals(68, g[1].type);
		assertEquals(69, g[2].type);
		assertArrayEquals(new int[]{57, -271, 0}, g[0].tri[0]);
		assertArrayEquals(new int[]{-57, -1, 0}, g[0].tri[2]);
		assertArrayEquals(new int[]{57, -1, 0}, g[1].tri[2]);
		assertArrayEquals(new int[]{0, -366, 6}, g[2].tri[0]);
		assertArrayEquals(new int[]{6, -366, -6}, g[2].tri[2]);
	}

	@Test(expected = IllegalArgumentException.class)
	public void unknownEmitterOpcodeThrows()
	{
		Particle718Data.readEmitter(1, new byte[]{11, 0});
	}

	@Test(expected = IllegalArgumentException.class)
	public void unknownGraphicFormatThrows()
	{
		Particle718Data.readGraphic(new byte[]{2, 0});
	}

	@Test(expected = IllegalArgumentException.class)
	public void truncatedEmitterThrows()
	{
		Particle718Data.readEmitter(1, new byte[]{3, 0, 0});
	}

	@Test
	public void libraryReadsAndForgivesBadEntries()
	{
		byte[] bad = {11, 0};
		Particle718Data.Library lib = new Particle718Data.Library((group, file) ->
		{
			if (group == Particle718Data.GROUP_EMITTERS && file == 5)
			{
				return bad;
			}
			if (group == Particle718Data.GROUP_EMITTERS && file == 68)
			{
				return Particle718Fixtures.EMITTER_68;
			}
			if (group == Particle718Data.GROUP_EFFECTORS)
			{
				throw new IllegalStateException("no such group");
			}
			return null;
		});
		assertNull(lib.emitter(5)); // broken: none, no exception
		assertNull(lib.effector(1)); // missing group: none
		assertNull(lib.graphic(820)); // missing file: none
		assertNotNull(lib.emitter(68));
		assertTrue(lib.emitter(68) == lib.emitter(68)); // decoded once
		assertNotNull(Particle718Fixtures.library().graphic(820));
	}

	@Test
	public void wornTable()
	{
		// format 1, no male emitters, one female emitter: type 705 and its corners (same bytes as the browser test)
		Particle718Data.WornEmitters w = Particle718Data.readWorn(new byte[]{1, 0, 1, 2, (byte) 193, 0, 1, 0, 2, 0, 3, 0, 4, 0, 5, 0, 6, 0, 7, 0, 8, 0, 9});
		assertEquals(0, w.male.length);
		assertEquals(1, w.female.length);
		assertEquals(705, w.female[0].type);
		assertArrayEquals(new int[]{1, 2, 3}, w.female[0].tri[0]);
		assertArrayEquals(new int[]{7, 8, 9}, w.female[0].tri[2]);
	}

	@Test(expected = IllegalArgumentException.class)
	public void unknownWornFormatThrows()
	{
		Particle718Data.readWorn(new byte[]{2, 0, 0});
	}

	@Test
	public void libraryWorn()
	{
		byte[] cape = {1, 1, 0, 68, 0, 1, 0, 2, 0, 3, 0, 4, 0, 5, 0, 6, 0, 7, 0, 8, 0, 9, 0};
		Particle718Data.Library lib = new Particle718Data.Library((group, file) ->
			group == Particle718Data.GROUP_WORN && file == 21295 ? cape : null);
		assertEquals(721, Particle718Data.GROUP_WORN);
		assertEquals(68, lib.worn(21295).male[0].type);
		assertEquals(0, lib.worn(21295).female.length);
		assertNull(lib.worn(6570)); // no particles
		assertNull(lib.worn(-1)); // nothing worn
	}
}
