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
 * The local weather state: the browser client's WeatherAtmosphere, trimmed to what the desktop client
 * draws. It follows the server's world weather (adapted to the climate where the player stands), blends
 * one front into the next, lets the ground get wet and dry, and works out the light: the shared day and
 * night cycle, cloud and storm shade, and lightning.
 *
 * Without the server's weather (an older server, or before the first message) it stays clear: the browser's
 * own forecast is not ported.
 */
public final class WeatherAtmosphere
{
	private static final double TELEPORT_TILES = 32;

	private final Random random = new Random();
	private final Lightning lightning = new Lightning();
	private long last = Long.MIN_VALUE;
	private double rain;
	private double snow;
	private double hail;
	private double cloud;
	private double distanceFog;
	private double wetness;
	private double windTime;
	private double windAngle = Double.NaN;
	private double windSpeed = WeatherKind.CLEAR.wind;
	private double gust = 0.25;
	private double lastX = Double.NaN;
	private double lastY = Double.NaN;
	private WeatherKind lastPreview;

	/**
	 * @param x the player's world tile x (in an instance, the tile it was copied from)
	 * @param y the player's world tile y
	 * @param surface on the surface (not underground)
	 * @param sheltered under a roof where the player stands
	 * @param now a monotonic clock, ms
	 * @param wallTime System.currentTimeMillis()
	 * @param server the server's world weather, or null
	 */
	public WeatherFrame update(double x, double y, boolean surface, boolean sheltered, long now, long wallTime,
		WeatherOptions options, ServerWeather server)
	{
		double elapsed = last == Long.MIN_VALUE ? 0 : Math.min(86400, Math.max(0, (now - last) / 1000.0));
		boolean first = last == Long.MIN_VALUE;
		last = now;
		double dt = Math.min(elapsed, 0.25);
		boolean teleported = !first && Math.max(Math.abs(x - lastX), Math.abs(y - lastY)) >= TELEPORT_TILES;
		lastX = x;
		lastY = y;

		WeatherClimate.Climate climate = WeatherClimate.climateAt((int) Math.floor(x), (int) Math.floor(y));
		WeatherClimate.Patterns patterns = options.patterns;
		boolean regional = patterns.regionalLogic;
		boolean weatherEnabled = options.weather && surface;
		WeatherKind preview = options.preview;
		if (preview != null && !(WeatherClimate.presetEnabled(preview, patterns)
			&& (!regional || WeatherClimate.regionAllows(climate, preview))))
		{
			preview = null;
		}
		boolean automatic = preview == null;
		WeatherKind world = server != null ? WeatherClimate.forServer(server.kind, climate, patterns, server.forced) : WeatherKind.CLEAR;
		WeatherKind kind = weatherEnabled ? (automatic ? world : preview) : WeatherKind.CLEAR;
		boolean previewChanged = preview != lastPreview;
		lastPreview = preview;

		double transition = automatic ? options.transitionSeconds : 0.95;
		double transitionDt = previewChanged && !automatic ? Math.max(0.32, dt) : dt;
		double blend = teleported || first ? 1 : 1 - Math.exp(-transitionDt / transition);
		rain = mix(rain, kind.rain, blend);
		snow = !regional || WeatherClimate.regionAllows(climate, WeatherKind.SNOW) ? mix(snow, kind.snow, blend) : 0;
		hail = patterns.hailstorms && (!regional || WeatherClimate.regionAllows(climate, WeatherKind.HAIL))
			? mix(hail, kind.hail, blend) : 0;
		cloud = mix(cloud, kind.cloud, blend);
		distanceFog = mix(distanceFog, kind.fog, blend);
		wetness = teleported || first ? kind.rain : approach(wetness, rain, dt, rain > wetness ? 7 : 68);
		if (teleported)
		{
			windAngle = Double.NaN;
			windSpeed = kind.wind;
			gust = 0.25;
		}
		updateWind(kind, elapsed, dt, options.windDirection, server, x, y);

		boolean storm = kind.hasLightning();
		double strike = kind == WeatherKind.THUNDERSNOW ? snow : rain;
		double flash = lightning.update(weatherEnabled && storm && strike > 0.3 && !options.reducedEffects && !teleported,
			dt, kind != WeatherKind.STORM);
		if (!options.lightning)
		{
			flash = 0;
		}

		double hour = WeatherClock.worldHour(wallTime, options.dayNightCycleMinutes);
		double sunHeight = Math.sin((hour - 6) / 24 * Math.PI * 2);
		double daylight = smoothstep(-0.28, 0.45, sunHeight);
		double night = 1 - daylight;
		boolean lit = surface && options.lighting;
		double shownCloud = weatherEnabled ? cloud : 0;
		double stormShade = weatherEnabled ? smoothstep(0.33, 1, rain) * smoothstep(0.55, 0.96, shownCloud) : 0;
		double cloudShade = smoothstep(0.15, 0.98, shownCloud) * mix(0.13, 0.24, lit ? daylight : 1);
		double brightness = (lit ? mix(options.nightBrightness, 1, daylight) : 1) * (1 - cloudShade) * (1 - stormShade * 0.38);
		double twilight = (1 - smoothstep(0.02, 0.44, Math.abs(sunHeight))) * smoothstep(-0.24, 0.12, sunHeight);
		double tintR = lit ? 1 - night * 0.22 + twilight * 0.08 : 1;
		double tintG = lit ? 1 - night * 0.09 - twilight * 0.03 : 1;
		double tintB = lit ? 1 - twilight * 0.14 : 1;
		// wet ground reads darker and a little cooler (the browser darkens and glosses the ground itself)
		double wet = options.wetSurfaces && weatherEnabled && !sheltered ? wetness : 0;
		double shadeR = brightness * tintR * (1 - wet * 0.08);
		double shadeG = brightness * tintG * (1 - wet * 0.07);
		double shadeB = brightness * tintB * (1 - wet * 0.04);

		double visible = weatherEnabled ? (options.reducedEffects ? 0.45 : 1) : 0;
		double fogReach = options.fog ? Math.min(0.95, distanceFog * visible * options.fogAmount * (sheltered ? 0.46 : 1)) : 0;
		double fogLight = Math.sqrt(brightness);
		double windNorm = Math.min(1.5, windSpeed / 12);
		double blowing = kind == WeatherKind.BLIZZARD ? Math.min(1, 0.43 + windNorm * 0.57)
			: kind == WeatherKind.THUNDERSNOW ? Math.min(0.82, 0.34 + windNorm * 0.45) : 0;

		WeatherKind next = null;
		double minutes = 0;
		if (weatherEnabled && automatic && server != null)
		{
			WeatherKind upcoming = WeatherClimate.forServer(server.next, climate, patterns, false);
			if (upcoming != kind)
			{
				next = upcoming;
				minutes = Math.max(0, (server.endsAt - wallTime) / 60000.0);
			}
		}
		return new WeatherFrame(kind, surface, !sheltered, rain * visible, snow * visible, hail * visible, blowing, wet, fogReach,
			(float) shadeR, (float) shadeG, (float) shadeB, flash,
			(float) (0.66 * fogLight * tintR), (float) (0.69 * fogLight * tintG), (float) (0.73 * fogLight * tintB),
			Math.min(1, fogReach * 2), Math.cos(windAngle), Math.sin(windAngle), windSpeed, hour, next, minutes,
			automatic && server != null);
	}

	private void updateWind(WeatherKind target, double elapsed, double dt, RealWeatherConfig.Wind setting, ServerWeather server,
		double x, double y)
	{
		windTime += elapsed;
		double phase = seeded((int) Math.floor(x / 512), (int) Math.floor(y / 512), 0x4f31) * Math.PI * 2;
		double heading;
		double response;
		if (setting != RealWeatherConfig.Wind.AUTOMATIC)
		{
			heading = (setting.ordinal() - 1) * Math.PI / 4;
			response = 0.75;
		}
		else if (server != null)
		{
			heading = server.windAngle();
			response = 8;
		}
		else
		{
			heading = seeded((int) Math.floor(x / 512), (int) Math.floor(y / 512), 0x2dc9) * Math.PI * 2
				+ Math.sin(windTime / 95 + phase) * 0.22;
			response = 20;
		}
		if (Double.isNaN(windAngle))
		{
			windAngle = heading;
		}
		double delta = heading - windAngle;
		windAngle += Math.atan2(Math.sin(delta), Math.cos(delta)) * (1 - Math.exp(-dt / response));
		double envelope = Math.sin(windTime * 0.19 + phase) * 0.65 + Math.sin(windTime * 0.071 + phase * 1.9) * 0.35;
		gust = approach(gust, smoothstep(-0.25, 0.85, envelope), dt, 2);
		windSpeed = approach(windSpeed, target.wind + target.gust * gust, dt, 6);
	}

	/** A stable 0..1 per map area (the browser's weatherRandom). */
	static double seeded(int x, int z, int salt)
	{
		int hash = (x * 374761393) ^ (z * 668265263) ^ salt;
		hash = (hash ^ (hash >>> 13)) * 1274126177;
		return ((hash ^ (hash >>> 16)) & 0xffffffffL) / 4294967296.0;
	}

	static double mix(double a, double b, double t)
	{
		return a + (b - a) * t;
	}

	static double approach(double current, double target, double dt, double seconds)
	{
		return mix(current, target, 1 - Math.exp(-dt / seconds));
	}

	static double smoothstep(double low, double high, double value)
	{
		double t = Math.max(0, Math.min(1, (value - low) / (high - low)));
		return t * t * (3 - 2 * t);
	}

	/** Lightning strikes every 15-30 seconds in a storm: the browser's WeatherLightning flash curve. */
	private final class Lightning
	{
		private double clock;
		private double next;
		private double struckAt = Double.NEGATIVE_INFINITY;

		double update(boolean enabled, double dt, boolean dramatic)
		{
			if (!enabled)
			{
				clock = 0;
				next = 0;
				struckAt = Double.NEGATIVE_INFINITY;
				return 0;
			}
			if (next == 0)
			{
				next = 2.5 + random.nextDouble() * 3.5;
			}
			clock += dt;
			if (clock >= next)
			{
				struckAt = clock;
				next = clock + (dramatic ? 15 : 30) * (0.67 + random.nextDouble() * 0.68);
			}
			double age = clock - struckAt;
			if (age >= 0.6)
			{
				return 0;
			}
			return (pulse(age, 0.035, 0.018) * 0.27 + pulse(age, 0.11, 0.045) + pulse(age, 0.27, 0.06) * 0.23) * (dramatic ? 1 : 0.58);
		}

		private double pulse(double age, double center, double width)
		{
			double d = (age - center) / width;
			return Math.exp(-d * d);
		}
	}
}
