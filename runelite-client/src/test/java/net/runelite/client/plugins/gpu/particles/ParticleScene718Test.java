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

import net.runelite.client.plugins.gpu.particles.ParticleScene718.Vertices;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ParticleScene718Test
{
	/**
	 * A stand-in for graphic 820's model: some filler vertices, then the nine corners of its three emitting
	 * faces (slightly off, as a real model's vertices may be), in a shuffled order.
	 */
	private static Vertices model820(float dy)
	{
		int[][] g = Particle718Fixtures.GRAPHIC_820;
		int n = 5 + g.length * 3;
		float[] x = new float[n], y = new float[n], z = new float[n];
		for (int i = 0; i < 5; i++)
		{
			x[i] = 200 + i * 10;
			y[i] = 50;
			z[i] = -200;
		}
		for (int e = 0; e < g.length; e++)
		{
			for (int k = 0; k < 3; k++)
			{
				int i = n - 1 - (e * 3 + k); // reversed after the filler
				x[i] = g[e][1 + k * 3] + 0.4f;
				y[i] = g[e][2 + k * 3] - 0.3f + dy;
				z[i] = g[e][3 + k * 3];
			}
		}
		return new Vertices(n, x, y, z);
	}

	/** A scene drawing the 718 simulation itself; the subtle look is tested on its own (subtleLook). */
	private static ParticleScene718 scene(Vertices rest)
	{
		ParticleScene718 s = subtleScene(rest);
		s.subtle = false;
		return s;
	}

	private static ParticleScene718 subtleScene(Vertices rest)
	{
		return new ParticleScene718(Particle718Fixtures.library(), id -> id == 820 ? rest : null, Particle718Fixtures.mulberry32(42));
	}

	@Test
	public void nearestVertex()
	{
		Vertices v = new Vertices(3, new float[]{0, 10, 20}, new float[]{0, 0, 0}, new float[]{0, 0, 0});
		assertEquals(0, ParticleScene718.nearestVertex(v, -5, 0, 0));
		assertEquals(1, ParticleScene718.nearestVertex(v, 9, 1, -1));
		assertEquals(2, ParticleScene718.nearestVertex(v, 100, 0, 0));
		assertEquals(1, ParticleScene718.nearestVertex(v, 15, 0, 0)); // a tie keeps the first
	}

	@Test
	public void matchesEmitterCornersToTheModel()
	{
		Vertices m = model820(0);
		int[][] got = ParticleScene718.matchEmitterVertices(m, Particle718Data.readGraphic(Particle718Fixtures.graphic820()));
		// corner k of emitter e sits at n - 1 - (e * 3 + k); emitters 0 and 1 share two corners, and a corner
		// found twice matches the lower index (emitter 1's copy)
		int n = m.count;
		assertArrayEquals(new int[]{n - 4, n - 2, n - 5}, got[0]);
		assertArrayEquals(new int[]{n - 4, n - 5, n - 6}, got[1]);
		assertArrayEquals(new int[]{n - 7, n - 8, n - 9}, got[2]);
	}

	@Test
	public void cornersKeepTheirRestingOffset()
	{
		// a model whose nearest points are not the corners themselves (as OSRS's 820 is not 718's)
		Vertices m = new Vertices(2, new float[]{50, -50}, new float[]{-260, -10}, new float[]{-18, 11});
		Particle718Data.GraphicEmitter[] emitters = Particle718Data.readGraphic(Particle718Fixtures.graphic820());
		int[][] v = ParticleScene718.matchEmitterVertices(m, emitters);
		double[] off = ParticleScene718.cornerOffsets(m, emitters, v);
		for (int e = 0; e < emitters.length; e++)
		{
			for (int k = 0; k < 3; k++)
			{
				int o = e * 9 + k * 3;
				assertEquals(emitters[e].tri[k][0], m.x[v[e][k]] + off[o], 0);
				assertEquals(emitters[e].tri[k][1], m.y[v[e][k]] + off[o + 1], 0);
				assertEquals(emitters[e].tri[k][2], m.z[v[e][k]] + off[o + 2], 0);
			}
		}
	}

	@Test
	public void playsFollowsAndEnds()
	{
		ParticleScene718 s = scene(model820(0));
		assertTrue(s.hasParticles(820));
		assertFalse(s.hasParticles(821));
		Object key = new Object();
		double t = 1_000_000;

		s.begin(t);
		s.track(key, 820, 50, model820(0), 6400, 0, 3200, 512);
		assertEquals(0, s.finish()); // nothing simulated in the frame it starts
		assertEquals(1, s.effectCount());

		for (int f = 1; f <= 10; f++)
		{
			s.begin(t + f * 100);
			s.track(key, 820, 50, model820(-f), 6400, 0, 3200, 512);
			s.finish();
		}
		int n = s.count();
		assertTrue("particles " + n, n > 200); // emitter 69's prewarm
		assertTrue(n <= ParticleScene718.MAX_PARTICLES);

		// the chimney faces (emitter 68, speed 0) turned a quarter: x = 6400 + model z (0), z = 3200 - model x
		int faces = 0;
		for (int i = 0; i < n; i++)
		{
			int o = i * ParticleScene718.FLOATS_PER_PARTICLE;
			float x = s.data[o], y = s.data[o + 1], z = s.data[o + 2], half = s.data[o + 3], a = s.data[o + 7];
			assertTrue(half > 0);
			assertTrue(a >= 0 && a <= 1);
			if (y > -300)
			{
				faces++;
				assertEquals(6400, x, 1.5);
				assertTrue("z " + z, z >= 3200 - 58 && z <= 3200 + 58);
			}
		}
		assertTrue("face particles " + faces, faces > 0);

		// the graphic stops: no new particles, the old ones die out, then the effect is gone
		s.begin(t + 1200);
		s.finish();
		assertEquals(1, s.effectCount());
		for (int f = 0; f < 40 && s.effectCount() > 0; f++)
		{
			s.begin(t + 1300 + f * 500); // 25 cycles a frame at most
			s.finish();
		}
		assertEquals(0, s.effectCount());
		assertEquals(0, s.count());
	}

	@Test
	public void aRestartIsANewEffect()
	{
		ParticleScene718 s = scene(model820(0));
		Object key = new Object();
		for (int f = 0; f < 3; f++)
		{
			s.begin(f * 100);
			s.track(key, 820, 10, model820(0), 0, 0, 0, 0);
			s.finish();
		}
		assertTrue(s.count() > 0);
		s.begin(300);
		s.track(key, 820, 99, model820(0), 0, 0, 0, 0);
		s.finish();
		assertEquals(2, s.effectCount()); // the old one dying out, the new one playing
		s.clear();
		assertEquals(0, s.effectCount());
	}

	@Test
	public void withoutARestingModelTheFrameIsUsed()
	{
		ParticleScene718 s = scene(null);
		s.begin(0);
		s.track(new Object(), 820, 1, model820(0), 0, 0, 0, 0);
		s.finish();
		assertEquals(1, s.effectCount());
	}

	@Test
	public void graphicsWithoutParticlesAreIgnored()
	{
		ParticleScene718 s = scene(model820(0));
		s.begin(0);
		s.track(new Object(), 821, 1, model820(0), 0, 0, 0, 0);
		assertEquals(0, s.finish());
		assertEquals(0, s.effectCount());
	}

	@Test
	public void wornItemsTurnWithTheWearer()
	{
		ParticleScene718 s = scene(model820(0));
		// one face behind the wearer (+z in model space, y up is negative), emitter 68 (speed 0: particles stay on it)
		Particle718Data.GraphicEmitter[] cape = {new Particle718Data.GraphicEmitter(68, new int[][]{{-10, -50, 30}, {10, -50, 30}, {0, -60, 30}})};
		Object key = new Object();
		for (int f = 0; f < 10; f++)
		{
			s.begin(f * 100);
			s.trackStatic(key, -1 - 2 * 21295, cape, 6400, 0, 3200, 0);
			s.finish();
		}
		int n = s.count();
		assertTrue("particles " + n, n > 0);
		for (int i = 0; i < n; i++)
		{
			int o = i * ParticleScene718.FLOATS_PER_PARTICLE;
			assertEquals(3230, s.data[o + 2], 1.5);
			assertTrue("x " + s.data[o], Math.abs(s.data[o] - 6400) <= 10.5);
			assertTrue("y " + s.data[o + 1], s.data[o + 1] <= -49.5 && s.data[o + 1] >= -60.5);
		}

		// turned half round: new particles come from the other side
		for (int f = 10; f < 30; f++)
		{
			s.begin(f * 100);
			s.trackStatic(key, -1 - 2 * 21295, cape, 6400, 0, 3200, 1024);
			s.finish();
		}
		int behind = 0;
		for (int i = 0; i < s.count(); i++)
		{
			if (Math.abs(s.data[i * ParticleScene718.FLOATS_PER_PARTICLE + 2] - 3170) <= 1.5)
			{
				behind++;
			}
		}
		assertTrue("turned " + behind, behind > 0);
		assertEquals(1, s.effectCount());

		// another item: a new effect, the old one dies out
		s.begin(3000);
		s.trackStatic(key, -1 - 2 * 13280, cape, 6400, 0, 3200, 0);
		s.finish();
		assertEquals(2, s.effectCount());
		// taken off: nothing reported, everything dies out
		for (int f = 0; f < 40 && s.effectCount() > 0; f++)
		{
			s.begin(3100 + f * 500);
			s.finish();
		}
		assertEquals(0, s.effectCount());
	}

	@Test
	public void posedFacesMoveAndProjectilesEndAtOnce()
	{
		ParticleScene718 s = scene(model820(0));
		// emitter 68 (speed 0): particles stay where they are born, so they show where the face was
		Particle718Data.GraphicEmitter[] cape = {new Particle718Data.GraphicEmitter(68, new int[][]{{-10, -50, 30}, {10, -50, 30}, {0, -60, 30}})};
		double[] lifted = {-10, -90, 30, 10, -90, 30, 0, -100, 30}; // the animation has raised the cape 40 units
		Object key = new Object();
		for (int f = 0; f < 10; f++)
		{
			s.begin(f * 100);
			s.trackFaces(key, -1 - 2 * 21295, cape, lifted, 6400, 0, 3200, 0, false);
			s.finish();
		}
		int n = s.count();
		assertTrue("particles " + n, n > 0);
		for (int i = 0; i < n; i++)
		{
			float y = s.data[i * ParticleScene718.FLOATS_PER_PARTICLE + 1];
			assertTrue("y " + y, y <= -89.5 && y >= -100.5);
		}

		// a projectile: gone from one frame to the next, its effect ends then (no 600 ms of emitting on)
		ParticleScene718 p = scene(model820(0));
		Object proj = new Object();
		for (int f = 0; f < 5; f++)
		{
			p.begin(f * 20);
			p.trackFaces(proj, 820, cape, null, 6400 + f * 32, -200, 3200, 0, true);
			p.finish();
		}
		int before = p.count();
		p.begin(120);
		p.finish();
		p.begin(140);
		assertTrue("ended at once", p.finish() <= before);
		for (int f = 0; f < 40 && p.effectCount() > 0; f++)
		{
			p.begin(200 + f * 500);
			p.finish();
		}
		assertEquals(0, p.effectCount());
	}

	@Test
	public void subtleFactor()
	{
		assertEquals(ParticleScene718.SUBTLE_ALPHA, ParticleScene718.subtleFactor(0, 100, 100), 0);
		for (int seq = 1; seq < ParticleScene718.SUBTLE_KEEP_EVERY; seq++)
		{
			assertEquals(0, ParticleScene718.subtleFactor(seq, 100, 100), 0);
		}
		double half = ParticleScene718.subtleFactor(ParticleScene718.SUBTLE_KEEP_EVERY, 50, 100);
		assertTrue("fading at half its life " + half, half > 0 && half < ParticleScene718.SUBTLE_ALPHA);
		assertEquals("gone before its 718 life ends", 0, ParticleScene718.subtleFactor(0, 30, 100), 0);
	}

	/** The same effect plain and subtle (owner 2026-12-23: HD only, toned down hugely): a quarter or fewer, fainter. */
	@Test
	public void subtleLook()
	{
		int[] plainN = new int[1], subtleN = new int[1];
		double[] plainA = new double[1], subtleA = new double[1];
		for (int pass = 0; pass < 2; pass++)
		{
			ParticleScene718 s = pass == 0 ? scene(model820(0)) : subtleScene(model820(0));
			Object key = new Object();
			double t = 1_000_000;
			for (int f = 0; f <= 10; f++)
			{
				s.begin(t + f * 100);
				s.track(key, 820, 50, model820(-f), 6400, 0, 3200, 512);
				s.finish();
			}
			int n = s.count();
			double a = 0;
			for (int i = 0; i < n; i++)
			{
				a += s.data[i * ParticleScene718.FLOATS_PER_PARTICLE + 7];
			}
			(pass == 0 ? plainN : subtleN)[0] = n;
			(pass == 0 ? plainA : subtleA)[0] = a;
		}
		assertTrue("plain " + plainN[0], plainN[0] > 200);
		assertTrue("subtle " + subtleN[0] + " of " + plainN[0], subtleN[0] > 0 && subtleN[0] <= plainN[0] / ParticleScene718.SUBTLE_KEEP_EVERY + 1);
		assertTrue("a quarter of the light or less " + subtleA[0] + " vs " + plainA[0], subtleA[0] <= plainA[0] / 4);
	}
}
