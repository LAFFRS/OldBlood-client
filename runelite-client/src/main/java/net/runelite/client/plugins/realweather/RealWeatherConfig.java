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

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

/**
 * Real Weather's options: the browser client's WeatherConfig (group "realweather"), with the same names
 * and defaults for everything the desktop client draws. Fractions there are percentages here.
 */
@ConfigGroup(RealWeatherConfig.GROUP)
public interface RealWeatherConfig extends Config
{
	String GROUP = "realweather";

	enum Preview
	{
		AUTOMATIC("Automatic", null),
		CLEAR("Clear", WeatherKind.CLEAR),
		OVERCAST("Overcast", WeatherKind.OVERCAST),
		WINDY("Windy", WeatherKind.WINDY),
		GALE("Gale", WeatherKind.GALE),
		DRIZZLE("Drizzle", WeatherKind.DRIZZLE),
		RAIN("Rain", WeatherKind.RAIN),
		SUN_SHOWER("Sun shower", WeatherKind.SUN_SHOWER),
		HAIL("Hail", WeatherKind.HAIL),
		FREEZING_RAIN("Freezing rain", WeatherKind.FREEZING_RAIN),
		STORM("Storm", WeatherKind.STORM),
		THUNDERSTORM("Thunderstorm", WeatherKind.THUNDERSTORM),
		HURRICANE("Hurricane", WeatherKind.HURRICANE),
		FOG("Fog", WeatherKind.FOG),
		EXTREME_FOG("Extreme fog", WeatherKind.EXTREME_FOG),
		LIGHT_SNOW("Light snow", WeatherKind.LIGHT_SNOW),
		SNOW("Snow", WeatherKind.SNOW),
		HEAVY_SNOW("Heavy snow", WeatherKind.HEAVY_SNOW),
		BLIZZARD("Blizzard", WeatherKind.BLIZZARD),
		THUNDERSNOW("Thundersnow", WeatherKind.THUNDERSNOW);

		private final String label;
		final WeatherKind kind;

		Preview(String label, WeatherKind kind)
		{
			this.label = label;
			this.kind = kind;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	enum Wind
	{
		AUTOMATIC, EAST, NORTHEAST, NORTH, NORTHWEST, WEST, SOUTHWEST, SOUTH, SOUTHEAST;

		@Override
		public String toString()
		{
			String n = name();
			return n.charAt(0) + n.substring(1).toLowerCase();
		}
	}

	enum Quality
	{
		LOW("Low", 250), MEDIUM("Medium", 480), HIGH("High", 760);

		private final String label;
		/** The browser's precipitationBudget detail: drops in a full downpour. */
		final int detail;

		Quality(String label, int detail)
		{
			this.label = label;
			this.detail = detail;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	@ConfigSection(name = "Day and night", description = "The shared day and night cycle", position = 10)
	String clock = "clock";

	@ConfigSection(name = "Weather effects", description = "What the weather draws", position = 20)
	String effects = "effects";

	@ConfigSection(name = "Forecast", description = "Which kinds of weather may show", position = 30, closedByDefault = true)
	String conditions = "conditions";

	@ConfigItem(keyName = "previewWeather", name = "Weather", position = 1,
		description = "Automatic shows the world weather, the same for every player. Or pick a weather to see only for yourself.")
	default Preview previewWeather()
	{
		return Preview.AUTOMATIC;
	}

	@ConfigItem(keyName = "lighting", name = "Day and night lighting", section = clock, position = 1,
		description = "Dim the world at night and tint dawn and dusk. The cycle is the same for every player.")
	default boolean lighting()
	{
		return true;
	}

	@Range(min = 5, max = 1440)
	@Units(Units.MINUTES)
	@ConfigItem(keyName = "dayNightCycleMinutes", name = "Day length", section = clock, position = 2,
		description = "Real minutes in one full in-game day.")
	default int dayNightCycleMinutes()
	{
		return 90;
	}

	@Range(min = 30, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(keyName = "nightBrightness", name = "Night brightness", section = clock, position = 3,
		description = "How bright the darkest hour of the night is.")
	default int nightBrightness()
	{
		return 65;
	}

	@ConfigItem(keyName = "weather", name = "Weather effects", section = effects, position = 1,
		description = "Rain, snow, hail, fog and storm light.")
	default boolean weather()
	{
		return true;
	}

	@ConfigItem(keyName = "wetSurfaces", name = "Wet surfaces", section = effects, position = 2,
		description = "The world looks darker and wetter while it rains and dries afterwards.")
	default boolean wetSurfaces()
	{
		return true;
	}

	@ConfigItem(keyName = "fog", name = "Distance fog", section = effects, position = 3,
		description = "Fog and rain haze close in the distance.")
	default boolean fog()
	{
		return true;
	}

	@Range(min = 0, max = 200)
	@Units(Units.PERCENT)
	@ConfigItem(keyName = "fogAmount", name = "Distance fog density", section = effects, position = 4,
		description = "How thick the weather's distance fog is.")
	default int fogAmount()
	{
		return 100;
	}

	@ConfigItem(keyName = "lightning", name = "Lightning flashes", section = effects, position = 5,
		description = "Let lightning brighten the landscape during storms.")
	default boolean lightning()
	{
		return true;
	}

	@ConfigItem(keyName = "reducedEffects", name = "Reduced effects", section = effects, position = 6,
		description = "Less rain, snow and fog. No lightning flashes.")
	default boolean reducedEffects()
	{
		return false;
	}

	@ConfigItem(keyName = "quality", name = "Weather detail", section = effects, position = 7,
		description = "How many drops and flakes fall.")
	default Quality quality()
	{
		return Quality.MEDIUM;
	}

	@ConfigItem(keyName = "weatherAudio", name = "Weather sounds", section = effects, position = 8,
		description = "Rain, wind and thunder at the game's area-sound volume.")
	default boolean weatherAudio()
	{
		return true;
	}

	@ConfigItem(keyName = "windDirection", name = "Wind direction", section = conditions, position = 1,
		description = "Automatic follows the world weather's wind.")
	default Wind windDirection()
	{
		return Wind.AUTOMATIC;
	}

	@Range(min = 2, max = 120)
	@Units(Units.SECONDS)
	@ConfigItem(keyName = "weatherTransitionSeconds", name = "Front transition", section = conditions, position = 2,
		description = "How slowly one weather blends into the next.")
	default int weatherTransitionSeconds()
	{
		return 25;
	}

	@ConfigItem(keyName = "regionalLogic", name = "Regional logic", section = conditions, position = 3,
		description = "Rain falls as snow in the snowy north and the desert stays dry.")
	default boolean regionalLogic()
	{
		return true;
	}

	@ConfigItem(keyName = "extremeWeather", name = "Extreme weather", section = conditions, position = 4,
		description = "Allow gales, hurricanes, blizzards, thundersnow and extreme fog.")
	default boolean extremeWeather()
	{
		return true;
	}

	@ConfigItem(keyName = "hailstorms", name = "Hail showers", section = conditions, position = 5,
		description = "Allow showers of bouncing ice pellets.")
	default boolean hailstorms()
	{
		return true;
	}

	@ConfigItem(keyName = "sunShowers", name = "Sun showers", section = conditions, position = 6,
		description = "Allow light showers under broken clouds.")
	default boolean sunShowers()
	{
		return true;
	}
}
