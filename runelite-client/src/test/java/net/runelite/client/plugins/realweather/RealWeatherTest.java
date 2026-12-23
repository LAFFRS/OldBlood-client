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
import java.util.StringJoiner;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** Real Weather on the desktop client: it follows the server's world weather as the browser client does. */
public class RealWeatherTest
{
	/** The server's kind list (server/plugins/oldblood/weather/WorldWeather.js KINDS), in order. */
	private static final String[] SERVER_KINDS = {
		"Clear", "Overcast", "Windy", "Gale", "Heatwave", "Pollen drift", "Drizzle", "Rain", "Sun shower", "Hail",
		"Freezing rain", "Storm", "Thunderstorm", "Hurricane", "Fog", "Extreme fog", "Light snow", "Snow", "Heavy snow",
		"Blizzard", "Thundersnow", "Diamond dust", "Sandstorm", "Dust devils", "Arcane aurora", "Fey lights",
	};

	/** The browser's table (client/tests/real-weather-server.test.ts EXPECTED): keep them equal. */
	private static final String[][] EXPECTED = {
		{"TEMPERATE", "3222,3218", "Clear,Overcast,Windy,Gale,Heatwave,Pollen drift,Drizzle,Rain,Sun shower,Hail,Drizzle,Storm,Thunderstorm,Thunderstorm,Fog,Extreme fog,Overcast,Overcast,Overcast,Overcast,Overcast,Clear,Clear,Clear,Clear,Clear"},
		{"MARSH", "3200,3160", "Clear,Overcast,Windy,Gale,Heatwave,Pollen drift,Drizzle,Rain,Sun shower,Hail,Drizzle,Storm,Thunderstorm,Thunderstorm,Fog,Extreme fog,Overcast,Overcast,Overcast,Overcast,Overcast,Clear,Clear,Clear,Clear,Clear"},
		{"COASTAL", "2810,3430", "Clear,Overcast,Windy,Gale,Heatwave,Pollen drift,Drizzle,Rain,Sun shower,Hail,Drizzle,Storm,Thunderstorm,Hurricane,Fog,Extreme fog,Overcast,Overcast,Overcast,Overcast,Overcast,Clear,Clear,Clear,Clear,Clear"},
		{"COLD", "2660,3660", "Clear,Overcast,Windy,Gale,Clear,Clear,Light snow,Snow,Light snow,Snow,Freezing rain,Heavy snow,Blizzard,Blizzard,Fog,Extreme fog,Light snow,Snow,Heavy snow,Blizzard,Thundersnow,Diamond dust,Clear,Clear,Clear,Clear"},
		{"DESERT", "3293,3180", "Clear,Overcast,Windy,Gale,Heatwave,Clear,Overcast,Overcast,Overcast,Overcast,Overcast,Overcast,Overcast,Overcast,Overcast,Overcast,Overcast,Overcast,Overcast,Overcast,Overcast,Clear,Sandstorm,Dust devils,Clear,Clear"},
		{"TROPICAL", "2850,3000", "Clear,Overcast,Windy,Gale,Heatwave,Pollen drift,Drizzle,Rain,Sun shower,Rain,Drizzle,Storm,Thunderstorm,Hurricane,Fog,Extreme fog,Overcast,Overcast,Overcast,Overcast,Overcast,Clear,Clear,Clear,Clear,Clear"},
	};

	@Test
	public void kindsAreTheServersInOrder()
	{
		assertEquals(SERVER_KINDS.length, WeatherKind.values().length);
		for (int i = 0; i < SERVER_KINDS.length; i++)
		{
			assertEquals(SERVER_KINDS[i], WeatherKind.fromIndex(i).label());
		}
		assertNull(WeatherKind.fromIndex(26));
		assertNull(WeatherKind.fromIndex(-1));
	}

	@Test
	public void climateTableMatchesTheBrowser()
	{
		for (String[] row : EXPECTED)
		{
			String[] at = row[1].split(",");
			WeatherClimate.Climate climate = WeatherClimate.climateAt(Integer.parseInt(at[0]), Integer.parseInt(at[1]));
			assertEquals(row[0], climate.name());
			assertEquals(row[0], row[2], table(climate, false));
			boolean snowy = climate == WeatherClimate.Climate.TEMPERATE || climate == WeatherClimate.Climate.MARSH
				|| climate == WeatherClimate.Climate.COASTAL;
			String forced = snowy ? row[2].replace("Overcast,Overcast,Overcast,Overcast,Overcast,Clear,Clear",
				"Light snow,Snow,Heavy snow,Blizzard,Thundersnow,Clear,Clear") : row[2];
			assertEquals(row[0] + " forced", forced, table(climate, true));
		}
	}

	private static String table(WeatherClimate.Climate climate, boolean forced)
	{
		StringJoiner joiner = new StringJoiner(",");
		for (WeatherKind kind : WeatherKind.values())
		{
			joiner.add(WeatherClimate.forServer(kind, climate, WeatherClimate.Patterns.DEFAULTS, forced).label());
		}
		return joiner.toString();
	}

	@Test
	public void readsTheServersLine()
	{
		long now = 1_000_000L;
		ServerWeather w = ServerWeather.fromMessage("[weather] 1 12 2 1140 11 1", now);
		assertNotNull(w);
		assertEquals(WeatherKind.THUNDERSTORM, w.kind);
		assertEquals(2, w.wind);
		assertEquals(now + 1_140_000L, w.endsAt);
		assertEquals(WeatherKind.STORM, w.next);
		assertTrue(w.forced);
		assertEquals(Math.PI / 2, w.windAngle(), 1e-9);
		assertNull(ServerWeather.fromMessage("[weather] 2 12 2 1140 11 1", now)); // a newer format
		assertNull(ServerWeather.fromMessage("[weather] 1 99 2 1140 11 1", now));
		assertNull(ServerWeather.fromMessage("[weather] 1 x", now));
		assertNull(ServerWeather.fromMessage("Welcome to OldBlood.", now));
		assertNull(ServerWeather.fromMessage(null, now));
		ServerWeather odd = ServerWeather.fromMessage("[weather] 1 7 9 -5 77 0", now);
		assertEquals(WeatherKind.RAIN, odd.kind);
		assertEquals(0, odd.wind);
		assertEquals(now, odd.endsAt);
		assertEquals(WeatherKind.RAIN, odd.next);
	}

	private static WeatherFrame settle(double x, double y, boolean surface, boolean sheltered, WeatherOptions options,
		ServerWeather server)
	{
		WeatherAtmosphere atmosphere = new WeatherAtmosphere();
		long wall = 45L * 60_000L; // midday in the 90 minute cycle
		WeatherFrame frame = null;
		for (long t = 0; t <= 60_000; t += 250)
		{
			frame = atmosphere.update(x, y, surface, sheltered, t, wall + t, options, server);
		}
		return frame;
	}

	private static ServerWeather server(WeatherKind kind, boolean forced)
	{
		return new ServerWeather(kind, 1, 45L * 60_000L + 600_000L, WeatherKind.OVERCAST, forced);
	}

	@Test
	public void followsTheWorldWeatherAdaptedToTheGround()
	{
		WeatherOptions o = WeatherOptions.defaults();
		WeatherFrame lumbridge = settle(3222, 3218, true, false, o, server(WeatherKind.RAIN, false));
		assertEquals(WeatherKind.RAIN, lumbridge.kind);
		assertTrue(lumbridge.rain > 0.5 && lumbridge.snow == 0);
		assertTrue("wet after a minute of rain", lumbridge.wetness > 0.3);
		assertTrue(lumbridge.fogReach > 0.1);
		assertTrue(lumbridge.world);
		assertEquals(WeatherKind.OVERCAST, lumbridge.next);

		WeatherFrame rellekka = settle(2660, 3660, true, false, o, server(WeatherKind.RAIN, false));
		assertEquals(WeatherKind.SNOW, rellekka.kind);
		assertTrue(rellekka.snow > 0.5 && rellekka.rain == 0);

		assertEquals("Trollheim is snowy", WeatherKind.SNOW, settle(2838, 3693, true, false, o, server(WeatherKind.RAIN, false)).kind);
		assertEquals("Weiss is snowy", WeatherKind.SNOW, settle(2860, 3940, true, false, o, server(WeatherKind.RAIN, false)).kind);

		WeatherFrame desert = settle(3293, 3180, true, false, o, server(WeatherKind.RAIN, false));
		assertEquals(WeatherKind.OVERCAST, desert.kind);
		assertEquals(0, desert.rain + desert.snow, 1e-9);

		WeatherFrame underground = settle(3222, 9618, false, false, o, server(WeatherKind.THUNDERSTORM, false));
		assertEquals(WeatherKind.CLEAR, underground.kind);
		assertEquals(0, underground.rain, 1e-9);
		assertEquals(0, underground.flash, 1e-9);

		WeatherFrame indoors = settle(3222, 3218, true, true, o, server(WeatherKind.RAIN, false));
		assertEquals("rain still falls outside the window", WeatherKind.RAIN, indoors.kind);
		assertTrue(!indoors.outdoor);

		assertEquals(WeatherKind.SNOW, settle(3222, 3218, true, false, o, server(WeatherKind.SNOW, true)).kind);
		assertEquals("without the server it stays clear", WeatherKind.CLEAR, settle(3222, 3218, true, false, o, null).kind);
	}

	@Test
	public void noSettingPicksTheWeatherWindOrTime()
	{
		// owner rule: the weather is the server's; a player only chooses how it is drawn
		java.util.Set<String> removed = new java.util.HashSet<>(java.util.Arrays.asList(RealWeatherConfig.REMOVED_KEYS));
		for (java.lang.reflect.Method m : RealWeatherConfig.class.getDeclaredMethods())
		{
			net.runelite.client.config.ConfigItem item = m.getAnnotation(net.runelite.client.config.ConfigItem.class);
			if (item == null)
			{
				continue;
			}
			assertTrue(item.keyName() + " is a weather/wind/day-length pick", !removed.contains(item.keyName()));
			assertTrue(item.keyName() + " returns a weather kind", m.getReturnType() != WeatherKind.class);
		}
		assertEquals(90, WeatherOptions.DAY_NIGHT_CYCLE_MINUTES);
	}

	@Test
	public void nothingSwitchesTheWeatherOff()
	{
		// owner 2026-12-23: adjust the look, never turn the weather or an effect on or off
		assertTrue("Real Weather can be switched off",
			RealWeatherPlugin.class.getAnnotation(net.runelite.client.plugins.PluginDescriptor.class).alwaysOn());
		for (java.lang.reflect.Method m : RealWeatherConfig.class.getDeclaredMethods())
		{
			net.runelite.client.config.ConfigItem item = m.getAnnotation(net.runelite.client.config.ConfigItem.class);
			if (item == null)
			{
				continue;
			}
			assertTrue(item.keyName() + " is an on/off tick", item.hidden() || m.getReturnType() != boolean.class);
			net.runelite.client.config.Range range = m.getAnnotation(net.runelite.client.config.Range.class);
			assertTrue(item.keyName() + " slider reaches zero", range == null || range.min() > 0);
		}
		RealWeatherConfig dragged = (RealWeatherConfig) java.lang.reflect.Proxy.newProxyInstance(
			RealWeatherConfig.class.getClassLoader(), new Class<?>[]{RealWeatherConfig.class}, (proxy, method, args) ->
			{
				if (method.getName().equals("fogAmount"))
				{
					return 0; // a saved 0 from before the slider stopped above zero
				}
				return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
			});
		WeatherOptions o = WeatherOptions.from(dragged);
		assertTrue(o.weather && o.wetSurfaces && o.fog && o.lightning && o.weatherAudio && !o.reducedEffects);
		assertTrue(o.fogAmount > 0);
		assertEquals(RealWeatherConfig.Quality.MEDIUM, o.quality);
	}

	@Test
	public void windBlowsWhereTheServerSays()
	{
		WeatherFrame frame = settle(3222, 3218, true, false, WeatherOptions.defaults(), server(WeatherKind.STORM, false));
		assertEquals(Math.cos(Math.PI / 4), frame.windX, 0.02);
		assertEquals(Math.sin(Math.PI / 4), frame.windY, 0.02);
		assertTrue(frame.windSpeed > 8);
	}

	@Test
	public void stormsAndNightDarkenTheScene()
	{
		WeatherOptions o = WeatherOptions.defaults();
		WeatherFrame clear = settle(3222, 3218, true, false, o, server(WeatherKind.CLEAR, false));
		WeatherFrame storm = settle(3222, 3218, true, false, o, server(WeatherKind.THUNDERSTORM, false));
		assertTrue(storm.shadeR < clear.shadeR - 0.2);
		WeatherAtmosphere night = new WeatherAtmosphere();
		WeatherFrame midnight = night.update(3222, 3218, true, false, 0, 90L * 60_000L, o, server(WeatherKind.CLEAR, false));
		assertEquals(0, midnight.hour, 1e-9);
		assertTrue(midnight.shadeG < 0.7);
	}

	@Test
	public void theDayNightCycleIsTheSameHourForEveryone()
	{
		// as the browser's worldHour (client/tests/real-weather-server.test.ts)
		assertEquals(0, WeatherClock.worldHour(0, 90), 1e-9);
		assertEquals(12, WeatherClock.worldHour(45L * 60_000L, 90), 1e-9);
		assertEquals(6, WeatherClock.worldHour(90L * 60_000L + 22L * 60_000L + 30_000L, 90), 1e-9);
		assertEquals(8.0 / 3, WeatherClock.worldHour(1_766_400_000_000L, 90), 1e-6);
	}

	/** A flat scene, 104 tiles square, with a roofed block in the middle. */
	private static final WeatherParticles.Ground FLAT = new WeatherParticles.Ground()
	{
		@Override
		public Integer height(int localX, int localY)
		{
			return localX < 0 || localY < 0 || localX >= 104 * 128 || localY >= 104 * 128 ? null : -200;
		}

		@Override
		public boolean sheltered(int localX, int localY)
		{
			int tx = localX >> 7, ty = localY >> 7;
			return tx >= 50 && tx < 54 && ty >= 50 && ty < 54;
		}
	};

	@Test
	public void dropsFallAroundThePlayerAndNotUnderRoofs()
	{
		WeatherFrame frame = settle(3222, 3218, true, false, WeatherOptions.defaults(), server(WeatherKind.STORM, false));
		WeatherParticles particles = new WeatherParticles(new Random(1));
		int count = 0;
		for (long t = 0; t < 3000; t += 16)
		{
			count = particles.update(frame, RealWeatherConfig.Quality.MEDIUM, 52 * 128, 52 * 128, 0, t, FLAT);
		}
		int[] budget = WeatherParticles.budget(frame, RealWeatherConfig.Quality.MEDIUM);
		assertTrue(count > budget[0] / 2 && count <= WeatherParticles.MAX_PARTICLES);
		float[] data = particles.data();
		for (int i = 0; i < count; i++)
		{
			int o = i * WeatherParticles.FLOATS;
			int tx = (int) data[o] >> 7, ty = (int) data[o + 2] >> 7;
			assertTrue("no drop under the roof", !(tx >= 50 && tx < 54 && ty >= 50 && ty < 54) || data[o + 7] >= 2);
			assertTrue(Math.hypot(data[o] - 52 * 128, data[o + 2] - 52 * 128) <= 17.5 * 128);
			assertTrue(data[o + 1] <= -200 + 1);
		}
		WeatherFrame dry = settle(3222, 3218, true, false, WeatherOptions.defaults(), server(WeatherKind.CLEAR, false));
		assertEquals(0, particles.update(dry, RealWeatherConfig.Quality.MEDIUM, 52 * 128, 52 * 128, 0, 3100, FLAT));
	}

	@Test
	public void aDownpourStaysCheap()
	{
		WeatherFrame frame = settle(2850, 3000, true, false, WeatherOptions.defaults(), server(WeatherKind.HURRICANE, false));
		WeatherParticles particles = new WeatherParticles(new Random(2));
		for (long t = 0; t < 2000; t += 16)
		{
			particles.update(frame, RealWeatherConfig.Quality.HIGH, 52 * 128, 52 * 128, 0, t, FLAT);
		}
		long start = System.nanoTime();
		int frames = 600;
		int count = 0;
		for (int i = 0; i < frames; i++)
		{
			count = particles.update(frame, RealWeatherConfig.Quality.HIGH, 52 * 128, 52 * 128, 0, 2000 + i * 16L, FLAT);
		}
		double ms = (System.nanoTime() - start) / 1e6 / frames;
		System.out.printf("Real Weather: %d drops, %.3f ms a frame to simulate (High detail, hurricane)%n", count, ms);
		assertTrue(count <= WeatherParticles.MAX_PARTICLES);
		assertTrue("simulation under 2 ms a frame, was " + ms, ms < 2);
	}
}
