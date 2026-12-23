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
 *
 * Only how the weather is drawn is a choice. Which weather shows, the wind and the day and night cycle
 * come from the server, the same for every player (owner rule: no weather select in any plugin), so
 * there is no weather, wind, forecast or day length setting. {@link #REMOVED_KEYS} are the old ones:
 * saved values for them are cleared and never read.
 */
@ConfigGroup(RealWeatherConfig.GROUP)
public interface RealWeatherConfig extends Config
{
	String GROUP = "realweather";

	/**
	 * Settings that once let a player pick the weather, wind or day length, or switch weather or a weather effect
	 * off (owner 2026-12-23: adjust the look, never turn anything on or off); cleared on start, never read.
	 */
	String[] REMOVED_KEYS = {
		"previewWeather", "dayNightCycleMinutes", "windDirection", "weatherTransitionSeconds",
		"regionalLogic", "extremeWeather", "hailstorms", "sunShowers",
		"weather", "wetSurfaces", "fog", "lightning", "reducedEffects", "weatherAudio",
	};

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

	@ConfigSection(name = "Weather effects", description = "What the weather draws", position = 20)
	String effects = "effects";

	// OldBlood (owner 2026-12-23): no day/night settings. Hidden and never read: the world always dims at night on the
	// shared cycle at the default night brightness (WeatherOptions.from), the same as the browser client.
	@ConfigItem(keyName = "lighting", name = "Day and night lighting", position = 1, hidden = true,
		description = "Not a choice: the world dims at night on the shared cycle, the same for every player.")
	default boolean lighting()
	{
		return true;
	}

	@Range(min = 30, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(keyName = "nightBrightness", name = "Night brightness", position = 2, hidden = true,
		description = "Not a choice: the darkest hour of the night is the same for every player.")
	default int nightBrightness()
	{
		return 65;
	}

	// OldBlood (owner 2026-12-23): no on/off ticks. Weather, wet surfaces, distance fog, lightning and weather sounds
	// are always on and Reduced effects always off (WeatherOptions.from); only these adjust the look.
	@Range(min = 10, max = 200)
	@Units(Units.PERCENT)
	@ConfigItem(keyName = "fogAmount", name = "Distance fog density", section = effects, position = 4,
		description = "How thick the weather's distance fog is. The fog itself always shows.")
	default int fogAmount()
	{
		return 100;
	}

	@ConfigItem(keyName = "quality", name = "Weather detail", section = effects, position = 7,
		description = "How many drops and flakes fall. Thins the weather, never removes it.")
	default Quality quality()
	{
		return Quality.MEDIUM;
	}
}
