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

/** A snapshot of {@link RealWeatherConfig}, read once when it changes, so a frame never reads the config. */
public final class WeatherOptions
{
	public final boolean weather;
	public final WeatherKind preview;
	public final boolean lighting;
	public final int dayNightCycleMinutes;
	public final double nightBrightness;
	public final boolean wetSurfaces;
	public final boolean fog;
	public final double fogAmount;
	public final boolean lightning;
	public final boolean reducedEffects;
	public final RealWeatherConfig.Quality quality;
	public final boolean weatherAudio;
	public final RealWeatherConfig.Wind windDirection;
	public final double transitionSeconds;
	public final WeatherClimate.Patterns patterns;

	WeatherOptions(boolean weather, WeatherKind preview, boolean lighting, int dayNightCycleMinutes, double nightBrightness,
		boolean wetSurfaces, boolean fog, double fogAmount, boolean lightning, boolean reducedEffects,
		RealWeatherConfig.Quality quality, boolean weatherAudio, RealWeatherConfig.Wind windDirection, double transitionSeconds,
		WeatherClimate.Patterns patterns)
	{
		this.weather = weather;
		this.preview = preview;
		this.lighting = lighting;
		this.dayNightCycleMinutes = Math.max(5, Math.min(1440, dayNightCycleMinutes));
		this.nightBrightness = Math.max(0.3, Math.min(1, nightBrightness));
		this.wetSurfaces = wetSurfaces;
		this.fog = fog;
		this.fogAmount = Math.max(0, Math.min(2, fogAmount));
		this.lightning = lightning;
		this.reducedEffects = reducedEffects;
		this.quality = quality != null ? quality : RealWeatherConfig.Quality.MEDIUM;
		this.weatherAudio = weatherAudio;
		this.windDirection = windDirection != null ? windDirection : RealWeatherConfig.Wind.AUTOMATIC;
		this.transitionSeconds = Math.max(2, Math.min(120, transitionSeconds));
		this.patterns = patterns;
	}

	public static WeatherOptions from(RealWeatherConfig c)
	{
		RealWeatherConfig.Preview preview = c.previewWeather();
		return new WeatherOptions(c.weather(), preview != null ? preview.kind : null, c.lighting(), c.dayNightCycleMinutes(),
			c.nightBrightness() / 100.0, c.wetSurfaces(), c.fog(), c.fogAmount() / 100.0, c.lightning(), c.reducedEffects(),
			c.quality(), c.weatherAudio(), c.windDirection(), c.weatherTransitionSeconds(),
			new WeatherClimate.Patterns(c.sunShowers(), c.hailstorms(), false, c.extremeWeather(), c.regionalLogic()));
	}

	/** The defaults (the browser's): for tests. */
	public static WeatherOptions defaults()
	{
		return new WeatherOptions(true, null, true, 90, 0.65, true, true, 1, true, false, RealWeatherConfig.Quality.MEDIUM, true,
			RealWeatherConfig.Wind.AUTOMATIC, 25, WeatherClimate.Patterns.DEFAULTS);
	}

	/** The same options with a personal weather pick (tests). */
	public WeatherOptions withPreview(WeatherKind kind)
	{
		return new WeatherOptions(weather, kind, lighting, dayNightCycleMinutes, nightBrightness, wetSurfaces, fog, fogAmount,
			lightning, reducedEffects, quality, weatherAudio, windDirection, transitionSeconds, patterns);
	}
}
