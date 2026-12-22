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

import net.runelite.client.plugins.gpu.particles.Particle718Data.EmitterType;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class Emitter718Test
{
	private static EmitterType type(int id)
	{
		return Particle718Data.readEmitter(id, id == 68 ? Particle718Fixtures.EMITTER_68 : Particle718Fixtures.EMITTER_69);
	}

	/** Graphic 820's emitter {@code index}, placed at (6400, -300, 3200) OSRS units and turned a quarter, as the scene does. */
	private static Emitter718 placed(int id, int index, int seed)
	{
		Emitter718 em = new Emitter718(type(id), 1000, n -> null, Particle718Fixtures.mulberry32(seed));
		int[] g = Particle718Fixtures.GRAPHIC_820[index];
		double a = 512 * Math.PI * 2 / 2048;
		double sin = StrictMath.sin(a), cos = StrictMath.cos(a);
		for (int k = 0; k < 3; k++)
		{
			double mx = g[1 + k * 3], my = g[2 + k * 3], mz = g[3 + k * 3];
			em.corners[k * 3] = (6400 + mz * sin + mx * cos) * 4;
			em.corners[k * 3 + 1] = (-300 + my) * 4;
			em.corners[k * 3 + 2] = (3200 + mz * cos - mx * sin) * 4;
		}
		return em;
	}

	private static String snap(Emitter718 em)
	{
		double sx = 0, sy = 0, sz = 0, ss = 0, sc = 0, sp = 0;
		for (Particle718 p : em.particles)
		{
			sx += p.x;
			sy += p.y;
			sz += p.z;
			ss += p.size;
			sc += p.colour & 0xffffffffL;
			sp += p.speed;
		}
		String s = "n=" + em.particles.size() + " sx=" + (long) sx + " sy=" + (long) sy + " sz=" + (long) sz
			+ " ss=" + (long) ss + " sc=" + (long) sc + " sp=" + (long) sp;
		if (!em.particles.isEmpty())
		{
			Particle718 p = em.particles.get(em.particles.size() >> 1);
			s += " | x=" + (long) p.x + " y=" + (long) p.y + " z=" + (long) p.z + " dx=" + p.dx + " dy=" + p.dy + " dz=" + p.dz
				+ " speed=" + (long) p.speed + " size=" + (long) p.size + " life=" + p.life
				+ " colour=" + (p.colour & 0xffffffffL) + " fraction=" + (p.fraction & 0xffffffffL);
		}
		return s;
	}

	/** Steps the browser's golden run did: 30 single cycles, one of 5, then 20 without emitting. */
	private static String[] run(Emitter718 em)
	{
		String[] out = new String[3];
		int c = 1000;
		for (int i = 0; i < 30; i++)
		{
			em.step(++c, 1, true);
		}
		out[0] = snap(em);
		em.step(c += 5, 5, true);
		out[1] = snap(em);
		for (int i = 0; i < 20; i++)
		{
			em.step(++c, 1, false);
		}
		out[2] = snap(em);
		return out;
	}

	/**
	 * The same seed, corners and steps through the browser client's ParticleSim718.ts give these numbers
	 * (cb949cd315, Node 24): the port does the same maths in the same order.
	 */
	@Test
	public void matchesBrowserSimulation68()
	{
		String[] got = run(placed(68, 0, 12345));
		assertEquals("n=76 sx=7969177600 sy=-606818304 sz=4008722432 ss=11833011 sc=42211473990 sp=0"
			+ " | x=104857600 y=-9121792 z=52899840 dx=-32767 dy=0 dz=0 speed=0 size=161727 life=23 colour=352321528 fraction=1094466686", got[0]);
		assertEquals("n=84 sx=8808038400 sy=-668889088 sz=4430024704 ss=12701893 sc=42781899323 sp=0"
			+ " | x=104857600 y=-6524928 z=53039104 dx=-32767 dy=0 dz=0 speed=0 size=114722 life=13 colour=184549334 fraction=2672051394", got[1]);
		assertEquals("n=36 sx=3774873600 sy=-282513408 sz=1896415232 ss=5041852 sc=3741318772 sp=0"
			+ " | x=104857600 y=-8515584 z=51920896 dx=-32767 dy=0 dz=0 speed=0 size=170904 life=10 colour=134217697 fraction=1751936022", got[2]);
	}

	@Test
	public void matchesBrowserSimulation69()
	{
		String[] got = run(placed(69, 2, 12345));
		assertEquals("n=318 sx=33331968225 sy=-3953020574 sz=16670043542 ss=217973271 sc=101627558136 sp=124746233"
			+ " | x=104780153 y=-12633754 z=52407485 dx=165 dy=-32766 dz=220 speed=447756 size=679229 life=137 colour=390613064 fraction=641481788", got[0]);
		assertEquals("n=318 sx=33332042062 sy=-3957798292 sz=16670066001 ss=219536828 sc=101349253729 sp=124101791"
			+ " | x=104736241 y=-12463406 z=52435015 dx=-1779 dy=-32710 dz=824 speed=404713 size=695294 life=333 colour=327385987 fraction=340281416", got[1]);
		assertEquals("n=302 sx=31654638634 sy=-3778067448 sz=15831945227 ss=213043070 sc=95223596105 sp=116136944"
			+ " | x=104878386 y=-12379805 z=52458563 dx=649 dy=-32760 dz=301 speed=367434 size=664053 life=86 colour=274685791 fraction=3731647596", got[2]);
	}

	@Test
	public void particlesEmitFromTheFace()
	{
		Emitter718 em = placed(68, 0, 7);
		em.step(1001, 1, true);
		em.step(1002, 1, true);
		assertTrue(em.particles.size() > 0);
		double[] c = em.corners;
		for (Particle718 p : em.particles)
		{
			// speed 0: they stay where they were made, on the (flat, x = const) face
			double x = p.x / 4096, y = p.y / 4096, z = p.z / 4096;
			assertEquals(c[0], x, 1);
			assertTrue(y >= Math.min(c[1], c[7]) - 1 && y <= Math.max(c[1], c[7]) + 1);
			assertTrue(z >= Math.min(c[2], c[5]) - 1 && z <= Math.max(c[2], c[5]) + 1);
		}
	}

	@Test
	public void particlesDieAfterTheirLife()
	{
		Emitter718 em = placed(68, 0, 9);
		int c = 1000;
		for (int i = 0; i < 10; i++)
		{
			em.step(++c, 1, true);
		}
		assertTrue(em.particles.size() > 0);
		for (Particle718 p : em.particles)
		{
			assertTrue(p.lifespan >= 30 && p.lifespan < 40);
		}
		// life is 30..39 cycles: 40 more without emitting and every one is gone
		for (int i = 0; i < 39; i++)
		{
			em.step(++c, 1, false);
		}
		em.step(++c, 1, false);
		assertEquals(0, em.particles.size());
	}

	@Test
	public void prewarmFillsEmitter69()
	{
		Emitter718 em = placed(69, 2, 3);
		em.step(1001, 1, true);
		// 500 cycles of prewarm at 32..64/64 a cycle, lives of 300..600: hundreds already in the air
		assertTrue("got " + em.particles.size(), em.particles.size() > 200);
		double top = em.corners[1];
		int above = 0;
		for (Particle718 p : em.particles)
		{
			if (p.y / 4096 < top - 4 * 64)
			{
				above++; // risen more than half a tile (y is down)
			}
		}
		assertTrue("risen " + above, above > em.particles.size() / 2);

		Emitter718 cold = placed(68, 0, 3);
		cold.step(1001, 1, true);
		assertTrue(cold.particles.size() < 10); // 68 has no prewarm
	}

	@Test
	public void coloursAndSizesFade()
	{
		Emitter718 em = placed(68, 0, 11);
		em.step(1001, 1, true);
		em.step(1002, 1, true);
		Particle718 p = em.particles.get(em.particles.size() - 1);
		int alpha0 = p.colour >>> 24;
		double size0 = p.size;
		int r0 = (p.colour >> 16) & 0xff;
		for (int i = 0; i < 20 && p.alive; i++)
		{
			em.step(1003 + i, 1, false);
		}
		assertTrue(p.alive);
		// fade colour 0x00ffffff: alpha falls towards 0 over 60% of the longest life, colour towards white
		int alpha = p.colour >>> 24;
		assertTrue(alpha0 + " -> " + alpha, alpha < alpha0 && alpha < 40);
		int r = (p.colour >> 16) & 0xff;
		assertTrue(r0 + " -> " + r, r >= r0);
		// end size 8 << 14 from a middle of 172032 over the longest life (40): 1024 smaller every cycle
		assertEquals(size0 - 1024 * 20, p.size, 0);
	}
}
