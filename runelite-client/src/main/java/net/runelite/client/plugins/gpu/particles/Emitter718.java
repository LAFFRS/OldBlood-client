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

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.IntFunction;
import net.runelite.client.plugins.gpu.particles.Particle718Data.Effector;
import net.runelite.client.plugins.gpu.particles.Particle718Data.EmitterType;

/**
 * One emitter on one face of one playing graphic: the 718-era particle simulation, ported from a
 * deobfuscated rev 727 client (ParticleProducer, Particle) by way of the browser client's
 * client/render/particles/ParticleSim718.ts. Keep the two alike: same integer and fixed-point maths, same
 * order of random draws.
 *
 * Everything runs in the 718 client's own units so the cache numbers mean what they meant there:
 * positions in 718 world units (a tile is 512; OSRS models are 128 a tile, so 4 per OSRS unit) kept
 * 12 bits fixed point, time in client cycles (20 ms), directions as vectors of length about 32767, angles in
 * 14-bit turns. y points down, as in the models.
 *
 * Scope (as the browser): emission from a face, speed / size / colour / alpha fades, drag and global
 * effectors. Not yet: local effectors on models, floor/ceiling kill, the low-detail substitute emitter,
 * textures (drawn as a soft dot instead).
 */
public final class Emitter718
{
	/** Values the 718 client works out once per emitter type (ParticleProducerDefinition.init). */
	static final class Derived
	{
		int r0, dr, g0, dg, b0, db, a0, da;
		int colourFadeStart, alphaFadeStart;
		int fadeR, fadeG, fadeB, fadeA;
		int speedChangeStart, speedStep;
		int sizeChangeStart, sizeStep;
	}

	private static final int[] SIN14 = new int[16384];
	private static final int[] COS14 = new int[16384];

	static
	{
		double unit = Math.PI * 2 / 16384;
		for (int a = 0; a < 16384; a++)
		{
			SIN14[a] = (int) Math.round(16384 * StrictMath.sin(a * unit));
			COS14[a] = (int) Math.round(16384 * StrictMath.cos(a * unit));
		}
	}

	static int sin14(int a)
	{
		return SIN14[a & 0x3fff];
	}

	static int cos14(int a)
	{
		return COS14[a & 0x3fff];
	}

	/** JavaScript's ToInt32 of an already whole number (wraps like `x | 0`). */
	private static int toInt32(double v)
	{
		return (int) (long) v;
	}

	private static int fadeStep(int to, int from, int len)
	{
		int s = ((to - from) << 8) / len;
		return s + (s > 0 ? -4 : 4);
	}

	static Derived derive(EmitterType t)
	{
		Derived d = t.derived;
		if (d != null)
		{
			return d;
		}
		d = new Derived();
		int c0 = t.colour[0], c1 = t.colour[1];
		d.r0 = (c0 >> 16) & 0xff;
		d.g0 = (c0 >> 8) & 0xff;
		d.b0 = c0 & 0xff;
		d.a0 = (c0 >>> 24) & 0xff;
		d.dr = ((c1 >> 16) & 0xff) - d.r0;
		d.dg = ((c1 >> 8) & 0xff) - d.g0;
		d.db = (c1 & 0xff) - d.b0;
		d.da = ((c1 >>> 24) & 0xff) - d.a0;
		int maxLife = t.life[1];
		if (t.fadeColour != 0)
		{
			int f = t.fadeColour;
			d.colourFadeStart = Math.max(1, t.colourFade * maxLife / 100);
			d.alphaFadeStart = Math.max(1, t.alphaFade * maxLife / 100);
			d.fadeR = fadeStep((f >> 16) & 0xff, (d.dr >> 1) + d.r0, d.colourFadeStart);
			d.fadeG = fadeStep((f >> 8) & 0xff, (d.dg >> 1) + d.g0, d.colourFadeStart);
			d.fadeB = fadeStep(f & 0xff, (d.db >> 1) + d.b0, d.colourFadeStart);
			d.fadeA = fadeStep((f >>> 24) & 0xff, (d.da >> 1) + d.a0, d.alphaFadeStart);
		}
		if (t.endSpeed != -1)
		{
			d.speedChangeStart = Math.max(1, maxLife * t.speedChange / 100);
			double mid = (double) ((t.speed[1] - t.speed[0]) >> 1) + t.speed[0];
			d.speedStep = toInt32((long) ((t.endSpeed - mid) / d.speedChangeStart));
		}
		if (t.endSize != -1)
		{
			d.sizeChangeStart = Math.max(1, t.sizeChange * maxLife / 100);
			double mid = (double) ((t.size[1] - t.size[0]) >> 1) + t.size[0];
			d.sizeStep = toInt32((long) ((t.endSize - mid) / d.sizeChangeStart));
		}
		t.derived = d;
		return d;
	}

	public final EmitterType type;
	public final List<Particle718> particles = new ArrayList<>();
	/** The face's corners in 718 world units, set every frame by the caller. */
	public final double[] corners = new double[9];

	private final IntFunction<Effector> effector;
	private final DoubleSupplier random;
	private final int startCycle;
	private int accumulator;
	private int nx, ny, nz;
	private int hBase, hRange, vBase, vRange;
	private boolean prewarmed;
	private int spawned;

	/**
	 * @param effector looks up the global effectors the type names (may return null)
	 * @param random the source of randomness in [0, 1) (Math::random, or a seeded one in tests)
	 */
	public Emitter718(EmitterType type, int startCycle, IntFunction<Effector> effector, DoubleSupplier random)
	{
		this.type = type;
		this.startCycle = startCycle;
		this.effector = effector != null ? effector : id -> null;
		this.random = random != null ? random : Math::random;
		this.accumulator = (int) Math.floor(this.random.getAsDouble() * 64);
	}

	/** Advances by {@code delta} cycles; {@code emit} false lets the live particles finish without new ones. */
	public void step(int cycle, int delta, boolean emit)
	{
		EmitterType t = type;
		if (!prewarmed)
		{
			prewarmed = true;
			for (int i = 0; i < t.prewarm; i++)
			{
				step(cycle, 1, emit);
			}
		}
		for (int i = 0, n = particles.size(); i < n; i++)
		{
			Particle718 p = particles.get(i);
			if (p.alive)
			{
				update(p, delta);
			}
		}
		int k = 0;
		for (int i = 0, n = particles.size(); i < n; i++)
		{
			Particle718 p = particles.get(i);
			if (p.alive)
			{
				particles.set(k++, p);
			}
		}
		for (int i = particles.size() - 1; i >= k; i--)
		{
			particles.remove(i);
		}

		if (emit && t.cycle != null)
		{
			int age = cycle - startCycle;
			if (!t.cycle.periodic && age > t.cycle.length)
			{
				emit = false;
			}
			else
			{
				age %= Math.max(1, t.cycle.length);
			}
			if (!t.cycle.activeFirst && age < t.cycle.switchAt)
			{
				emit = false;
			}
			if (t.cycle.activeFirst && age >= t.cycle.switchAt)
			{
				emit = false;
			}
		}
		if (!emit || delta <= 0)
		{
			return;
		}
		updateNormal();
		accumulator += (int) Math.floor(delta * (t.rate[0] + random.getAsDouble() * (t.rate[1] - t.rate[0])));
		if (accumulator <= 63)
		{
			return;
		}
		int count = accumulator >> 6;
		accumulator &= 0x3f;
		int spacing = (int) Math.floor((double) (delta << 8) / count);
		int lag = 0;
		Derived d = derive(t);
		double[] c = corners;
		for (int i = 0; i < count; i++, lag += spacing)
		{
			int dx, dy, dz;
			if (t.angleH[1] <= 0 && t.angleV[1] <= 0)
			{
				dx = nx;
				dy = ny;
				dz = nz;
			}
			else
			{
				int h = (hBase + (int) Math.floor(hRange * random.getAsDouble())) & 0x3fff;
				int v = (vBase + (int) Math.floor(vRange * random.getAsDouble())) & 0x1fff;
				dx = (cos14(h) * sin14(v)) >> 13;
				dy = -(cos14(v) << 1);
				dz = (sin14(v) * sin14(h)) >> 13;
			}
			double u = random.getAsDouble(), w = random.getAsDouble();
			if (u + w > 1)
			{
				u = 1 - u;
				w = 1 - w;
			}
			double s = 1 - (u + w);
			Particle718 p = new Particle718();
			p.seq = spawned++;
			p.x = Math.floor(w * c[3] + u * c[0] + s * c[6]) * 4096;
			p.y = Math.floor(w * c[4] + u * c[1] + s * c[7]) * 4096;
			p.z = Math.floor(w * c[5] + u * c[2] + s * c[8]) * 4096;
			p.dx = dx;
			p.dy = dy;
			p.dz = dz;
			p.speed = t.speed[0] + Math.floor(random.getAsDouble() * ((double) t.speed[1] - t.speed[0]));
			p.life = p.lifespan = t.life[0] + (int) Math.floor(random.getAsDouble() * (t.life[1] - t.life[0]));
			p.size = t.size[0] + Math.floor(random.getAsDouble() * ((double) t.size[1] - t.size[0]));
			double q = random.getAsDouble();
			double r = t.uniformColour ? q : random.getAsDouble();
			double g = t.uniformColour ? q : random.getAsDouble();
			double b = t.uniformColour ? q : random.getAsDouble();
			p.colour = ((int) (d.a0 + random.getAsDouble() * d.da) << 24)
				| ((int) (d.r0 + r * d.dr) << 16)
				| ((int) (d.g0 + g * d.dg) << 8)
				| (int) (d.b0 + b * d.db);
			particles.add(p);
			if (lag > 256)
			{
				update(p, lag >> 8);
			}
		}
	}

	/** The face normal and the emission cone around it (ParticleProducer.method11493). */
	private void updateNormal()
	{
		double[] c = corners;
		EmitterType t = type;
		double ax = c[3] - c[0], ay = c[4] - c[1], az = c[5] - c[2];
		double bx = c[6] - c[0], by = c[7] - c[1], bz = c[8] - c[2];
		double x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - bx * ay;
		double len = Math.max(1, Math.sqrt(x * x + y * y + z * z));
		x = (x * 32767) / len;
		y = (y * 32767) / len;
		z = (z * 32767) / len;
		nx = (int) x;
		ny = (int) y;
		nz = (int) z;
		if (t.angleH[1] > 0 || t.angleV[1] > 0)
		{
			int yaw = (int) Math.floor(StrictMath.atan2(z, x) * 2607.5945876176133);
			int pitch = (int) Math.floor(StrictMath.atan2(y, Math.sqrt(x * x + z * z)) * 2607.5945876176133);
			hRange = t.angleH[1] - t.angleH[0];
			hBase = t.angleH[0] + yaw - (hRange >> 1);
			vRange = t.angleV[1] - t.angleV[0];
			vBase = t.angleV[0] + pitch - (vRange >> 1);
		}
	}

	private static int clamp16(int v)
	{
		return v < 0 ? 0 : Math.min(v, 65535);
	}

	private void update(Particle718 p, int delta)
	{
		p.life -= delta;
		if (p.life <= 0)
		{
			p.alive = false;
			return;
		}
		EmitterType t = type;
		Derived d = derive(t);
		int age = p.lifespan - p.life;
		if (t.fadeColour != 0)
		{
			if (age <= d.colourFadeStart)
			{
				int r = clamp16(delta * d.fadeR + ((p.fraction >> 16) & 0xff) + ((p.colour >> 8) & 0xff00));
				int g = clamp16(delta * d.fadeG + (p.colour & 0xff00) + ((p.fraction >> 8) & 0xff));
				int b = clamp16(delta * d.fadeB + ((p.colour << 8) & 0xff00) + (p.fraction & 0xff));
				p.colour = (p.colour & 0xff000000) | ((r & 0xff00) << 8) | (g & 0xff00) | ((b & 0xff00) >> 8);
				p.fraction = (p.fraction & 0xff000000) | ((r & 0xff) << 16) | ((g & 0xff) << 8) | (b & 0xff);
			}
			if (age <= d.alphaFadeStart)
			{
				int a = clamp16(delta * d.fadeA + ((p.fraction >>> 24) & 0xff) + ((p.colour >>> 16) & 0xff00));
				p.colour = (p.colour & 0xffffff) | ((a & 0xff00) << 16);
				p.fraction = (p.fraction & 0xffffff) | ((a & 0xff) << 24);
			}
		}
		if (t.endSpeed != -1 && age <= d.speedChangeStart)
		{
			p.speed += (double) d.speedStep * delta;
		}
		if (t.endSize != -1 && age <= d.sizeChangeStart)
		{
			p.size += (double) d.sizeStep * delta;
		}
		if (t.drag[0] == 1 || t.drag[0] == 2)
		{
			double ex = Math.floor(p.x / 4096) - centre(0);
			double ey = Math.floor(p.y / 4096) - centre(1);
			double ez = Math.floor(p.z / 4096) - centre(2);
			if (t.drag[0] == 1)
			{
				int dist = toInt32(Math.floor(Math.sqrt(ex * ex + ey * ey + ez * ez))) >> 2;
				p.speed = Math.floor(p.speed - (p.speed * delta * dist * t.drag[1]) / 262144);
			}
			else
			{
				p.speed = Math.floor(p.speed - (p.speed * delta * (ex * ex + ey * ey + ez * ez) * t.drag[1]) / 268435456);
			}
		}
		double dx = p.dx, dy = p.dy, dz = p.dz;
		boolean turned = false;
		if (t.globalEffectors != null)
		{
			for (int id : t.globalEffectors)
			{
				Effector f = effector.apply(id);
				if (f == null)
				{
					continue;
				}
				if (!f.moveDirect)
				{
					dx += (double) delta * f.force[0];
					dy += (double) delta * f.force[1];
					dz += (double) delta * f.force[2];
					turned = true;
				}
				else
				{
					p.x += (double) f.force[0] * delta;
					p.y += (double) f.force[1] * delta;
					p.z += (double) f.force[2] * delta;
				}
			}
		}
		if (turned)
		{
			while (dx > 32767 || dy > 32767 || dz > 32767 || dx < -32767 || dy < -32767 || dz < -32767)
			{
				dx /= 2;
				dy /= 2;
				dz /= 2;
				p.speed *= 2;
			}
			p.dx = (int) dx;
			p.dy = (int) dy;
			p.dz = (int) dz;
		}
		double k = (p.speed * 4) / 8388608; // (speed << 2) >> 23
		p.x += Math.floor(p.dx * k) * delta;
		p.y += Math.floor(p.dy * k) * delta;
		p.z += Math.floor(p.dz * k) * delta;
	}

	private double centre(int axis)
	{
		double[] c = corners;
		return (c[axis] + c[axis + 3] + c[axis + 6]) / 3;
	}
}
