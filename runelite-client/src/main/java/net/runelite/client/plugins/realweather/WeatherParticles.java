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
package net.runelite.client.plugins.realweather;

import java.util.Random;

/**
 * Rain, snow and hail around the player: the browser client's WeatherParticles (webgl), in the desktop
 * client's local units (128 a tile, y down). Drops fall within RADIUS tiles of the player, drift with the
 * wind, and splash where they land; nothing falls on roofed tiles. Counts follow the browser's
 * precipitationBudget (Weather detail: 250 / 480 / 760 drops in a full downpour), capped at MAX_PARTICLES.
 *
 * Each drawn particle is FLOATS floats, as the browser's two attributes: position (x, y, z, alpha) and
 * motion (vx, vy, vz in local units a second, shape). Shape: 0 a rain streak, 1..1.5 a snowflake (with
 * its seed), 2..3 a splash (its age), 3.1..3.9 a hailstone.
 */
public final class WeatherParticles
{
	public static final int FLOATS = 8;
	public static final int MAX_PARTICLES = 2060;
	static final int TILE = 128;
	static final double RADIUS = 17;
	static final double FALL_HEIGHT = 9;
	static final double SPLASH_SECONDS = 0.23;
	static final double HAIL_BOUNCE_SECONDS = 0.13;

	/** What the field needs from the scene. Heights in local units, y down; null when off the loaded scene. */
	public interface Ground
	{
		Integer height(int localX, int localY);

		boolean sheltered(int localX, int localY);
	}

	private static final int RAIN = 0, SNOW = 1, HAIL = 2;

	private final Random random;
	private final float[] data = new float[MAX_PARTICLES * FLOATS];
	// per slot, in tiles (the browser's units); y down, ground is the height it lands on
	private final double[] px = new double[MAX_PARTICLES], py = new double[MAX_PARTICLES], pz = new double[MAX_PARTICLES];
	private final double[] ground = new double[MAX_PARTICLES], velocity = new double[MAX_PARTICLES];
	private final double[] opacity = new double[MAX_PARTICLES], seed = new double[MAX_PARTICLES], age = new double[MAX_PARTICLES];
	private final double[] splash = new double[MAX_PARTICLES];
	private final int[] kindOf = new int[MAX_PARTICLES];
	private final int[] tileX = new int[MAX_PARTICLES], tileZ = new int[MAX_PARTICLES];
	private final boolean[] alive = new boolean[MAX_PARTICLES];
	private long last = Long.MIN_VALUE;
	private double lastX = Double.NaN, lastZ = Double.NaN;
	private int lastPlane = -1;

	public WeatherParticles()
	{
		this(new Random());
	}

	WeatherParticles(Random random)
	{
		this.random = random;
	}

	/** The particles drawn by the last {@link #update}. */
	public float[] data()
	{
		return data;
	}

	/** How many drops the browser would have for this frame (its precipitationBudget). */
	static int[] budget(WeatherFrame frame, RealWeatherConfig.Quality quality)
	{
		int detail = quality.detail;
		double r = frame.rain;
		int rain = (int) Math.floor(detail * r * (1 + 0.5 * r * r * r * r) * (frame.kind == WeatherKind.HURRICANE ? 1.7 : 1));
		int snow = (int) Math.floor(detail * frame.snow * (1.55 + frame.blowingSnow * 1.16));
		int hail = (int) Math.floor(detail * frame.hail * 1.65);
		return new int[]{rain, snow, hail};
	}

	/**
	 * Moves the field on and writes what to draw.
	 *
	 * @param playerX the player's local x, in local units
	 * @param playerZ the player's local y, in local units
	 * @return how many particles {@link #data} holds
	 */
	public int update(WeatherFrame frame, RealWeatherConfig.Quality quality, int playerX, int playerZ, int plane, long now,
		Ground scene)
	{
		double dt = last == Long.MIN_VALUE ? 0 : Math.min(0.12, Math.max(0, (now - last) / 1000.0));
		double cx = playerX / (double) TILE, cz = playerZ / (double) TILE;
		boolean reset = last == Long.MIN_VALUE || now - last > 500 || plane != lastPlane || Math.hypot(cx - lastX, cz - lastZ) > RADIUS * 0.5;
		last = now;
		lastX = cx;
		lastZ = cz;
		lastPlane = plane;
		if (reset)
		{
			java.util.Arrays.fill(alive, false);
		}
		if (frame == null || !frame.surface)
		{
			return 0;
		}
		int[] budget = budget(frame, quality);
		int snowEnd = budget[0] + budget[1];
		int count = Math.min(MAX_PARTICLES, snowEnd + budget[2]);
		double windX = frame.windX * frame.windSpeed, windZ = frame.windY * frame.windSpeed;
		double hailOpacity = Math.min(1, frame.hail / 0.14);
		int size = 0;
		for (int i = 0; i < count; i++)
		{
			int kind = i < budget[0] ? RAIN : i < snowEnd ? SNOW : HAIL;
			double impact = kind == HAIL ? HAIL_BOUNCE_SECONDS : SPLASH_SECONDS;
			if (!alive[i] || kindOf[i] != kind || splash[i] >= impact
				|| (kind != SNOW && Math.hypot(px[i] - cx, pz[i] - cz) > RADIUS))
			{
				if (!spawn(i, cx, cz, kind, reset || !alive[i] || kindOf[i] != kind, scene))
				{
					continue;
				}
			}
			double s = seed[i];
			double windResponse = kind == SNOW ? 0.11 + frame.blowingSnow * (0.14 + s * 0.19) : kind == HAIL ? 0.22 : 0.17;
			double flutter = kind == SNOW ? Math.sin(s * 39 + now * (0.0019 + s * 0.0022)) * (0.32 + frame.blowingSnow * 0.62) : 0;
			double vx = windX * windResponse + flutter * frame.windY;
			double vz = windZ * windResponse - flutter * frame.windX;
			age[i] += dt;
			if (splash[i] < 0)
			{
				px[i] += vx * dt;
				pz[i] += vz * dt;
				py[i] += velocity[i] * dt;
				if (kind == SNOW)
				{
					px[i] = wrap(px[i], cx);
					pz[i] = wrap(pz[i], cz);
				}
				int tx = (int) Math.floor(px[i]), tz = (int) Math.floor(pz[i]);
				if (tx != tileX[i] || tz != tileZ[i] || py[i] >= ground[i])
				{
					// a new tile (the wind carried it) or the ground: what is under it now
					Integer h = scene.height((int) (px[i] * TILE), (int) (pz[i] * TILE));
					if (h == null || scene.sheltered((int) (px[i] * TILE), (int) (pz[i] * TILE)))
					{
						alive[i] = false;
						continue;
					}
					tileX[i] = tx;
					tileZ[i] = tz;
					ground[i] = h / (double) TILE;
					if (py[i] >= ground[i])
					{
						if (kind == SNOW)
						{
							py[i] = ground[i] - snowFallHeight(s);
							age[i] = 0;
						}
						else
						{
							py[i] = ground[i] - 0.055;
							splash[i] = 0;
						}
					}
				}
			}
			else
			{
				splash[i] += Math.min(dt, impact - splash[i]);
				if (kind == HAIL)
				{
					double a = splash[i] / HAIL_BOUNCE_SECONDS;
					py[i] = ground[i] - 0.055 - 4 * 0.24 * (0.75 + s * 0.5) * a * (1 - a);
				}
			}
			double distance = Math.hypot(px[i] - cx, pz[i] - cz) / RADIUS;
			double edgeFade = Math.min(1, Math.max(0, (1 - distance) * 3));
			if (edgeFade <= 0)
			{
				continue;
			}
			double life = splash[i] / impact;
			double fade = kind == SNOW ? Math.min(1, Math.min(age[i] * 4, (ground[i] - py[i]) * 2.8))
				: life < 0 ? 1 : Math.pow(Math.max(0, 1 - life), 0.65);
			int o = size * FLOATS;
			data[o] = (float) (px[i] * TILE);
			data[o + 1] = (float) (py[i] * TILE);
			data[o + 2] = (float) (pz[i] * TILE);
			data[o + 3] = (float) (opacity[i] * edgeFade * fade * (kind == HAIL ? hailOpacity : 1));
			data[o + 4] = (float) (vx * TILE);
			data[o + 5] = (float) (velocity[i] * TILE);
			data[o + 6] = (float) (vz * TILE);
			data[o + 7] = (float) (kind == SNOW ? 1 + s * 0.5 : kind == HAIL ? 3.1 + s * 0.8
				: life < 0 ? 0 : 2 + Math.min(1, life));
			size++;
		}
		return size;
	}

	private boolean spawn(int i, double cx, double cz, int kind, boolean spread, Ground scene)
	{
		double first = random.nextDouble(), second = random.nextDouble();
		double heading = first * Math.PI * 2, distance = Math.sqrt(second) * RADIUS;
		double x = cx + (kind == SNOW ? (first * 2 - 1) * RADIUS : Math.cos(heading) * distance);
		double z = cz + (kind == SNOW ? (second * 2 - 1) * RADIUS : Math.sin(heading) * distance);
		int lx = (int) (x * TILE), lz = (int) (z * TILE);
		Integer h = scene.height(lx, lz);
		if (h == null || scene.sheltered(lx, lz))
		{
			alive[i] = false;
			return false;
		}
		double s = random.nextDouble();
		double height = kind == SNOW ? 0.1 + random.nextDouble() * (snowFallHeight(s) - 0.1)
			: spread ? 0.1 + random.nextDouble() * (FALL_HEIGHT - 0.1) : FALL_HEIGHT;
		ground[i] = h / (double) TILE;
		tileX[i] = (int) Math.floor(x);
		tileZ[i] = (int) Math.floor(z);
		px[i] = x;
		pz[i] = z;
		py[i] = ground[i] - height;
		velocity[i] = kind == SNOW ? 0.83 + s * 1.6 : kind == HAIL ? 19 + s * 10 : 13 + s * 7;
		opacity[i] = kind == SNOW ? 0.47 + (s * 17.93 % 1) * 0.42 : kind == HAIL ? 0.68 + s * 0.22 : 0.55 + s * 0.27;
		seed[i] = s;
		age[i] = kind == SNOW ? 1 : 0;
		splash[i] = -1;
		kindOf[i] = kind;
		alive[i] = true;
		return true;
	}

	static double snowFallHeight(double seed)
	{
		return 5.8 + (seed * 13.71 % 1) * 5.6;
	}

	/** Snow crossing the field's edge comes back in at the opposite edge (the browser's wrapSnowCoordinate). */
	static double wrap(double position, double center)
	{
		double diameter = RADIUS * 2;
		return position - diameter * Math.floor((position - center + RADIUS) / diameter);
	}
}
