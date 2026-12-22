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
 * The weather kinds, in the server's order (server/plugins/oldblood/weather/WorldWeather.js KINDS): the
 * server sends the index. Append only. Each kind's look is the browser client's WeatherAtmosphere
 * CONDITIONS: how much rain, snow and hail fall, cloud, distance fog, and wind (tiles a second) with gusts.
 */
public enum WeatherKind
{
	CLEAR("Clear", 0, 0, 0.10, 0, 2.1, 1.1, 0),
	OVERCAST("Overcast", 0, 0, 0.65, 0.04, 4, 2.2, 0),
	WINDY("Windy", 0, 0, 0.28, 0.016, 6.8, 4.1, 0),
	GALE("Gale", 0, 0, 0.61, 0.10, 11.2, 7.6, 0),
	HEATWAVE("Heatwave", 0, 0, 0.06, 0.045, 1.35, 1.1, 0),
	POLLEN_DRIFT("Pollen drift", 0, 0, 0.19, 0.032, 2.6, 1.6, 0),
	DRIZZLE("Drizzle", 0.22, 0, 0.59, 0.08, 3.7, 2, 0),
	RAIN("Rain", 0.65, 0, 0.78, 0.16, 6.2, 4.8, 0),
	SUN_SHOWER("Sun shower", 0.22, 0, 0.28, 0.036, 3.4, 1.8, 0),
	HAIL("Hail", 0.36, 0, 0.83, 0.20, 8.4, 6.4, 0.80),
	FREEZING_RAIN("Freezing rain", 0.47, 0, 0.76, 0.17, 3.7, 2.8, 0),
	STORM("Storm", 0.92, 0, 0.92, 0.32, 10.8, 8.2, 0),
	THUNDERSTORM("Thunderstorm", 1, 0, 0.98, 0.47, 12, 9.2, 0),
	HURRICANE("Hurricane", 1, 0, 0.995, 0.60, 20, 12, 0),
	FOG("Fog", 0, 0, 0.34, 0.78, 1.15, 0.75, 0),
	EXTREME_FOG("Extreme fog", 0, 0, 0.62, 1.6, 0.8, 0.6, 0),
	LIGHT_SNOW("Light snow", 0, 0.28, 0.47, 0.08, 2.1, 1.8, 0),
	SNOW("Snow", 0, 0.65, 0.58, 0.14, 2.8, 4.2, 0),
	HEAVY_SNOW("Heavy snow", 0, 0.90, 0.80, 0.38, 5.1, 4.8, 0),
	BLIZZARD("Blizzard", 0, 1, 0.94, 0.86, 10.5, 8, 0),
	THUNDERSNOW("Thundersnow", 0, 0.97, 0.96, 0.59, 8.6, 7.5, 0),
	DIAMOND_DUST("Diamond dust", 0, 0, 0.18, 0.07, 1.2, 0.6, 0),
	SANDSTORM("Sandstorm", 0, 0, 0.31, 0.11, 13, 9, 0),
	DUST_DEVILS("Dust devils", 0, 0, 0.14, 0.048, 7.6, 6.0, 0),
	ARCANE_AURORA("Arcane aurora", 0, 0, 0.10, 0, 2.1, 1.1, 0),
	FEY_LIGHTS("Fey lights", 0, 0, 0.22, 0.042, 1.3, 0.8, 0);

	private static final WeatherKind[] VALUES = values();

	final String label;
	final double rain;
	final double snow;
	final double cloud;
	final double fog;
	final double wind;
	final double gust;
	final double hail;

	WeatherKind(String label, double rain, double snow, double cloud, double fog, double wind, double gust, double hail)
	{
		this.label = label;
		this.rain = rain;
		this.snow = snow;
		this.cloud = cloud;
		this.fog = fog;
		this.wind = wind;
		this.gust = gust;
		this.hail = hail;
	}

	public String label()
	{
		return label;
	}

	/** The kind the server numbered {@code index}, or null. */
	public static WeatherKind fromIndex(int index)
	{
		return index >= 0 && index < VALUES.length ? VALUES[index] : null;
	}

	boolean isSnow()
	{
		return this == LIGHT_SNOW || this == SNOW || this == HEAVY_SNOW || this == BLIZZARD || this == THUNDERSNOW;
	}

	/** Storms with lightning (the browser's WeatherAtmosphere "storm"). */
	boolean hasLightning()
	{
		return this == STORM || this == THUNDERSTORM || this == HURRICANE || this == THUNDERSNOW;
	}

	@Override
	public String toString()
	{
		return label;
	}
}
