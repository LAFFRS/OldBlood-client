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

import java.util.Arrays;

/**
 * Draws the 718 particles ({@link ParticleScene718#data}) without a GPU: into the software renderer's pixel
 * buffer, for the plain mode where neither the GPU plugin nor HD is on. The same particles as
 * ParticlePass718 (same positions, sizes, colours, textures), each a camera-facing square of its 718 texture
 * times its colour, alpha blended as the 718 GL client and the browser client draw them.
 *
 * To stay cheap on weak computers at most {@link #DEFAULT_CAP} are drawn, covering at most
 * {@link #FILL_SCREENS} viewports of pixels between them: past either, the ones smallest on screen (small or
 * far away) are left out. The rest are drawn back to front. The software
 * renderer keeps no depth buffer, so particles are not hidden by walls in front of them (they are drawn over
 * the finished scene, under the interfaces); particles behind the camera or off the viewport are skipped.
 */
public final class SoftwareParticles718
{
	/** At most this many particles a frame in this mode. */
	public static final int DEFAULT_CAP = 800;
	/** The near plane of the software renderer (Perspective.localToCanvas). */
	static final float NEAR = 50;
	/** A particle is never drawn wider than this many pixels across (a spark right against the camera). */
	static final float MAX_RADIUS = 160;
	/**
	 * At most this many viewports' worth of pixels are blended a frame (smoke right in front of the camera):
	 * past it the particles smallest on screen are left out, as past the cap.
	 */
	static final int FILL_SCREENS = 6;

	private final float[] sx = new float[ParticleScene718.MAX_PARTICLES];
	private final float[] sy = new float[ParticleScene718.MAX_PARTICLES];
	private final float[] radius = new float[ParticleScene718.MAX_PARTICLES];
	private final float[] depth = new float[ParticleScene718.MAX_PARTICLES];
	private final int[] source = new int[ParticleScene718.MAX_PARTICLES];
	private final int[] order = new int[ParticleScene718.MAX_PARTICLES];
	private final long[] keys = new long[ParticleScene718.MAX_PARTICLES];
	private final int[] texelX = new int[(int) (MAX_RADIUS * 2) + 4];
	private int cap = DEFAULT_CAP;
	private int drawn;

	/** The software camera, as Perspective.localToCanvas reads it from the client. */
	public static final class Camera
	{
		public float x, y, z;
		public float pitchSin, pitchCos, yawSin, yawCos;
		public int scale;
		/** The viewport in the pixel buffer. */
		public int viewX, viewY, viewWidth, viewHeight;
	}

	public void setCap(int cap)
	{
		this.cap = Math.max(0, Math.min(ParticleScene718.MAX_PARTICLES, cap));
	}

	/** Particles drawn by the last {@link #draw}. */
	public int drawn()
	{
		return drawn;
	}

	/**
	 * Picks at most {@code cap} of the {@code n} particles, covering at most {@code fillBudget} pixels between
	 * them, leaving out those with the smallest {@code radius} (on screen) first, and orders them back to front
	 * (largest {@code depth} first) into {@code order}. Radius and depth must be positive. Returns how many are
	 * in {@code order}.
	 */
	static int select(float[] radius, float[] depth, int n, int cap, double fillBudget, long[] keys, int[] order)
	{
		double fill = 0;
		for (int i = 0; i < n; i++)
		{
			fill += area(radius[i]);
		}
		int keep = 0;
		if (n > cap || fill > fillBudget)
		{
			// largest first: the key of a positive float sorts as the float does
			for (int i = 0; i < n; i++)
			{
				keys[i] = ((long) Float.floatToRawIntBits(radius[i]) << 32) | i;
			}
			Arrays.sort(keys, 0, n);
			fill = 0;
			for (int k = n - 1; k >= 0 && keep < cap; k--)
			{
				int i = (int) keys[k];
				double a = area(radius[i]);
				if (fill + a > fillBudget)
				{
					continue; // too big for what is left: a smaller one may still fit
				}
				fill += a;
				order[keep++] = i;
			}
		}
		else
		{
			for (int i = 0; i < n; i++)
			{
				order[keep++] = i;
			}
		}
		for (int k = 0; k < keep; k++)
		{
			int i = order[k];
			keys[k] = ((long) Float.floatToRawIntBits(depth[i]) << 32) | i;
		}
		Arrays.sort(keys, 0, keep);
		for (int k = 0; k < keep; k++)
		{
			order[k] = (int) keys[keep - 1 - k]; // furthest first
		}
		return keep;
	}

	/** The pixels a particle of this radius covers. */
	private static double area(float r)
	{
		float side = Math.max(1, 2 * r);
		return side * side;
	}

	/**
	 * Draws {@code count} particles of {@code data} (ParticleScene718's layout) into {@code pixels} (RGB, one
	 * int a pixel, {@code stride} pixels a row), inside the camera's viewport.
	 */
	public void draw(float[] data, int count, ParticleTextures718 textures, Camera cam, int[] pixels, int stride)
	{
		drawn = 0;
		int vx0 = Math.max(0, cam.viewX), vy0 = Math.max(0, cam.viewY);
		int vx1 = Math.min(stride, cam.viewX + cam.viewWidth);
		int vy1 = Math.min(pixels.length / Math.max(1, stride), cam.viewY + cam.viewHeight);
		if (count <= 0 || vx1 <= vx0 || vy1 <= vy0 || cap == 0)
		{
			return;
		}
		float halfW = cam.viewWidth / 2f, halfH = cam.viewHeight / 2f;
		int n = 0;
		for (int p = 0; p < count; p++)
		{
			int o = p * ParticleScene718.FLOATS_PER_PARTICLE;
			if (data[o + 7] <= 0.004f)
			{
				continue;
			}
			// scene units: x, height (y down), local y; as localToCanvasCpu
			float dx = data[o] - cam.x, dy = data[o + 2] - cam.y, dz = data[o + 1] - cam.z;
			float x1 = dx * cam.yawCos + dy * cam.yawSin;
			float y1 = dy * cam.yawCos - dx * cam.yawSin;
			float y2 = dz * cam.pitchCos - y1 * cam.pitchSin;
			float z1 = y1 * cam.pitchCos + dz * cam.pitchSin;
			if (z1 < NEAR)
			{
				continue;
			}
			float r = Math.min(MAX_RADIUS, data[o + 3] * cam.scale / z1);
			float x = halfW + x1 * cam.scale / z1 + cam.viewX;
			float y = halfH + y2 * cam.scale / z1 + cam.viewY;
			if (x + r < vx0 || x - r >= vx1 || y + r < vy0 || y - r >= vy1)
			{
				continue;
			}
			sx[n] = x;
			sy[n] = y;
			radius[n] = Math.max(r, 0.01f);
			depth[n] = z1;
			source[n] = o;
			n++;
		}
		double budget = (double) FILL_SCREENS * (vx1 - vx0) * (vy1 - vy0);
		int keep = select(radius, depth, n, cap, budget, keys, order);
		byte[] tex = textures.pixels();
		for (int k = 0; k < keep; k++)
		{
			int i = order[k];
			drawOne(data, source[i], sx[i], sy[i], radius[i], tex, pixels, stride, vx0, vy0, vx1, vy1);
		}
		drawn = keep;
	}

	private void drawOne(float[] data, int o, float cx, float cy, float r, byte[] tex, int[] pixels, int stride,
		int vx0, int vy0, int vx1, int vy1)
	{
		int cr = (int) (data[o + 4] * 256), cg = (int) (data[o + 5] * 256), cb = (int) (data[o + 6] * 256);
		int ca = (int) (data[o + 7] * 256);
		cr = Math.min(256, cr);
		cg = Math.min(256, cg);
		cb = Math.min(256, cb);
		ca = Math.min(256, ca);
		int layer = (int) data[o + 8];
		if (layer < 0 || layer >= ParticleTextures718.MAX_LAYERS)
		{
			layer = 0;
		}
		int size = ParticleTextures718.SIZE;
		int base = layer * size * size * 4;
		if (r < 1f)
		{
			// under a pixel across: one pixel, the texture's centre, faded by how much of the pixel it covers
			int px = (int) cx, py = (int) cy;
			if (px < vx0 || px >= vx1 || py < vy0 || py >= vy1)
			{
				return;
			}
			int t = base + ((size / 2) * size + size / 2) * 4;
			int cover = (int) (r * r * 4 * 256);
			blend(pixels, py * stride + px, tex, t, cr, cg, cb, ca * Math.min(256, cover) >> 8);
			return;
		}
		int left = (int) Math.floor(cx - r), right = (int) Math.ceil(cx + r);
		int top = (int) Math.floor(cy - r), bottom = (int) Math.ceil(cy + r);
		int x0 = Math.max(left, vx0), x1 = Math.min(right, vx1);
		int y0 = Math.max(top, vy0), y1 = Math.min(bottom, vy1);
		if (x0 >= x1 || y0 >= y1)
		{
			return;
		}
		float scale = size / (2 * r);
		float u0 = cx - r;
		for (int x = x0; x < x1; x++)
		{
			int tx = (int) ((x + 0.5f - u0) * scale);
			texelX[x - x0] = tx < 0 ? -1 : tx >= size ? -1 : tx;
		}
		float v0 = cy - r;
		for (int y = y0; y < y1; y++)
		{
			int ty = (int) ((y + 0.5f - v0) * scale);
			if (ty < 0 || ty >= size)
			{
				continue;
			}
			// texture row 0 at the quad's top, as ParticlePass718's quads come out on screen
			int row = base + ty * size * 4;
			int at = y * stride;
			for (int x = x0; x < x1; x++)
			{
				int tx = texelX[x - x0];
				if (tx >= 0)
				{
					blend(pixels, at + x, tex, row + tx * 4, cr, cg, cb, ca);
				}
			}
		}
	}

	/**
	 * dst = colour x texel, alpha blended by colour alpha x texel alpha (as particle_frag.glsl). Colours are
	 * 0..256 here (255 read as 256) so every divide is a shift; red and blue blend together in one int.
	 */
	private static void blend(int[] pixels, int at, byte[] tex, int t, int cr, int cg, int cb, int ca)
	{
		int a = ca * (tex[t + 3] & 0xff) >> 8;
		if (a <= 0)
		{
			return;
		}
		int srb = (cr * (tex[t] & 0xff) >> 8) << 16 | cb * (tex[t + 2] & 0xff) >> 8;
		int sg = (cg * (tex[t + 1] & 0xff) >> 8) << 8;
		int d = pixels[at];
		int ia = 256 - a;
		pixels[at] = ((srb * a + (d & 0xff00ff) * ia) >>> 8) & 0xff00ff | ((sg * a + (d & 0xff00) * ia) >>> 8) & 0xff00;
	}
}
