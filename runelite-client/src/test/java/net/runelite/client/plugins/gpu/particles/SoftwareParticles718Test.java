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
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class SoftwareParticles718Test
{
	private static final int F = ParticleScene718.FLOATS_PER_PARTICLE;

	@Test
	public void underTheCapEveryParticleIsKeptBackToFront()
	{
		float[] radius = {3, 1, 2};
		float[] depth = {100, 300, 200};
		long[] keys = new long[3];
		int[] order = new int[3];
		assertEquals(3, SoftwareParticles718.select(radius, depth, 3, 800, 1e9, keys, order));
		assertArrayEquals(new int[]{1, 2, 0}, order);
	}

	@Test
	public void overTheCapTheSmallestOnScreenAreLeftOut()
	{
		// sizes on screen 5, 1, 4, 2, 3; keep 3: particles 0, 2 and 4
		float[] radius = {5, 1, 4, 2, 3};
		float[] depth = {500, 400, 100, 300, 200};
		long[] keys = new long[5];
		int[] order = new int[5];
		int kept = SoftwareParticles718.select(radius, depth, 5, 3, 1e9, keys, order);
		assertEquals(3, kept);
		// furthest first
		assertArrayEquals(new int[]{0, 4, 2}, java.util.Arrays.copyOf(order, kept));
	}

	@Test
	public void pastThePixelBudgetTheSmallestAreLeftOut()
	{
		// squares of 10, 2, 8, 4 and 6 pixels: 100 + 4 + 64 + 16 + 36; a budget of 180 keeps the 10, the 8 and the 4
		float[] radius = {5, 1, 4, 2, 3};
		float[] depth = {500, 400, 100, 300, 200};
		long[] keys = new long[5];
		int[] order = new int[5];
		int kept = SoftwareParticles718.select(radius, depth, 5, 800, 180, keys, order);
		assertEquals(3, kept);
		assertArrayEquals(new int[]{0, 3, 2}, java.util.Arrays.copyOf(order, kept));
	}

	/** A camera at the origin, looking straight down the local y axis (no pitch, no yaw). */
	private static SoftwareParticles718.Camera camera()
	{
		SoftwareParticles718.Camera c = new SoftwareParticles718.Camera();
		c.pitchCos = 1;
		c.yawCos = 1;
		c.scale = 512;
		c.viewWidth = 200;
		c.viewHeight = 100;
		return c;
	}

	private static void put(float[] data, int i, float x, float height, float y, float half, float r, float g, float b, float a)
	{
		int o = i * F;
		data[o] = x;
		data[o + 1] = height;
		data[o + 2] = y;
		data[o + 3] = half;
		data[o + 4] = r;
		data[o + 5] = g;
		data[o + 6] = b;
		data[o + 7] = a;
		data[o + 8] = 0;
	}

	@Test
	public void aParticleInFrontIsDrawnAtItsProjectedSpot()
	{
		float[] data = new float[F];
		put(data, 0, 0, 0, 512, 8, 1, 0, 0, 1); // 512 ahead, 8 units: 8 pixels across each way at scale 512
		int[] pixels = new int[200 * 100];
		SoftwareParticles718 sp = new SoftwareParticles718();
		sp.draw(data, 1, new ParticleTextures718(), camera(), pixels, 200);
		assertEquals(1, sp.drawn());
		int centre = pixels[50 * 200 + 100];
		assertTrue("red at the centre", ((centre >> 16) & 0xff) > 200);
		assertEquals(0, centre & 0xffff);
		assertEquals("nothing far from it", 0, pixels[50 * 200 + 120]);
	}

	@Test
	public void aParticleBehindTheCameraIsNotDrawn()
	{
		float[] data = new float[F];
		put(data, 0, 0, 0, -512, 8, 1, 1, 1, 1);
		int[] pixels = new int[200 * 100];
		SoftwareParticles718 sp = new SoftwareParticles718();
		sp.draw(data, 1, new ParticleTextures718(), camera(), pixels, 200);
		assertEquals(0, sp.drawn());
		for (int p : pixels)
		{
			assertEquals(0, p);
		}
	}

	@Test
	public void atMost800AreDrawnAndTheNearerOneIsOnTop()
	{
		int n = 1000;
		float[] data = new float[n * F];
		for (int i = 0; i < n; i++)
		{
			put(data, i, 0, 0, 1000 + i, 4, 0, 0, 1, 1); // blue, further and further
		}
		put(data, 0, 0, 0, 600, 4, 0, 1, 0, 1); // the nearest is green
		int[] pixels = new int[200 * 100];
		SoftwareParticles718 sp = new SoftwareParticles718();
		sp.draw(data, n, new ParticleTextures718(), camera(), pixels, 200);
		assertEquals(SoftwareParticles718.DEFAULT_CAP, sp.drawn());
		int centre = pixels[50 * 200 + 100];
		assertTrue("the nearest particle is drawn last", ((centre >> 8) & 0xff) > 200);
		assertNotEquals(0, centre);
	}
}
