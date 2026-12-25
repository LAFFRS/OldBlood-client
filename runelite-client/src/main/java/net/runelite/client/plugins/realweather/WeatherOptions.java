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

/**
 * A snapshot of {@link RealWeatherConfig}, read once when it changes, so a frame never reads the config.
 * Only how the weather is drawn comes from the player; the weather, wind and day length are the server's,
 * the same for everyone (the fixed values here match the browser client's).
 */
public final class WeatherOptions
{
	/** Real minutes in one in-game day: the shared cycle, the same on every client. */
	public static final int DAY_NIGHT_CYCLE_MINUTES = 90;
	/** Seconds one server front takes to blend into the next. */
	public static final double TRANSITION_SECONDS = 25;
	/** Which kinds may show where: always the browser's defaults, never a player's choice. */
	public static final WeatherClimate.Patterns PATTERNS = WeatherClimate.Patterns.DEFAULTS;

	public final boolean weather;
	public final boolean lighting;
	public final double nightBrightness;
	public final boolean wetSurfaces;
	public final boolean fog;
	public final double fogAmount;
	public final boolean lightning;
	public final boolean reducedEffects;
	public final RealWeatherConfig.Quality quality;
	public final boolean weatherAudio;

	WeatherOptions(boolean weather, boolean lighting, double nightBrightness, boolean wetSurfaces, boolean fog, double fogAmount,
		boolean lightning, boolean reducedEffects, RealWeatherConfig.Quality quality, boolean weatherAudio)
	{
		this.weather = weather;
		this.lighting = lighting;
		this.nightBrightness = Math.max(0.3, Math.min(1, nightBrightness));
		this.wetSurfaces = wetSurfaces;
		this.fog = fog;
		this.fogAmount = Math.max(MIN_FOG_AMOUNT, Math.min(2, fogAmount));
		this.lightning = lightning;
		this.reducedEffects = reducedEffects;
		this.quality = quality != null ? quality : RealWeatherConfig.Quality.MEDIUM;
		this.weatherAudio = weatherAudio;
	}

	/** Day and night lighting is always on, at this night brightness: no day/night settings (owner 2026-12-23). */
	public static final double NIGHT_BRIGHTNESS = 0.65;

	/** The thinnest the distance fog slider goes: above zero, so it never switches the fog off. */
	public static final double MIN_FOG_AMOUNT = 0.1;

	/**
	 * Owner 2026-12-23: a player adjusts how the weather looks but never turns any of it on or off. Weather, wet
	 * surfaces, distance fog, lightning and weather sounds are always on and Reduced effects always off, whatever
	 * was saved; only the fog density and Weather detail come from the config.
	 */
	public static WeatherOptions from(RealWeatherConfig c)
	{
		return new WeatherOptions(true, true, NIGHT_BRIGHTNESS, true, true,
			c.fogAmount() / 100.0, true, false, c.quality(), true);
	}

	/** The defaults (the browser's): for tests. */
	public static WeatherOptions defaults()
	{
		return new WeatherOptions(true, true, NIGHT_BRIGHTNESS, true, true, 1, true, false, RealWeatherConfig.Quality.MEDIUM, true);
	}
}
