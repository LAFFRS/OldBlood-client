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

import com.google.inject.Provides;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * Real Weather: the server's world weather (the same for every player, server/plugins/oldblood/weather),
 * drawn as the browser client's Real Weather plugin draws it. Rain, snow and hail fall around the player,
 * fog closes in, storms darken the sky and flash with lightning, the ground looks wet after rain, and the
 * shared day and night cycle dims the world at night. Look and sound only.
 *
 * The GPU plugin draws it (gpu.WeatherPass); without the GPU plugin (117 HD, or no GPU) a plain overlay
 * stands in (WeatherOverlay) with falling rain and snow. The OldBlood plugin hands over the server's
 * weather (WeatherState.setServer), hiding its line from the chat.
 */
@Slf4j
@PluginDescriptor(
	name = "Real Weather",
	description = "The world's weather (the same for everyone): rain, snow, fog, storms and the day and night cycle",
	tags = {"weather", "rain", "snow", "fog", "day", "night", "oldblood"},
	// OldBlood (owner 2026-12-23): the weather is the server's, the same for everyone; no switch turns it off
	alwaysOn = true
)
public class RealWeatherPlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private RealWeatherConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private WeatherOverlay overlay;

	private final WeatherAtmosphere atmosphere = new WeatherAtmosphere();
	private final WeatherAudio audio = new WeatherAudio();
	private volatile WeatherOptions options = WeatherOptions.defaults();

	@Provides
	RealWeatherConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(RealWeatherConfig.class);
	}

	@Override
	protected void startUp()
	{
		// the weather, wind and day length are the server's: drop any old personal pick
		for (String key : RealWeatherConfig.REMOVED_KEYS)
		{
			if (configManager.getConfiguration(RealWeatherConfig.GROUP, key) != null)
			{
				configManager.unsetConfiguration(RealWeatherConfig.GROUP, key);
			}
		}
		readOptions();
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		WeatherState.setFrame(null);
		audio.stop();
	}

	private void readOptions()
	{
		options = WeatherOptions.from(config);
		WeatherState.setQuality(options.quality);
		if (!options.weather || !options.weatherAudio)
		{
			audio.stop();
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (RealWeatherConfig.GROUP.equals(event.getGroup()))
		{
			readOptions();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();
		if (state == GameState.LOGIN_SCREEN || state == GameState.HOPPING || state == GameState.CONNECTION_LOST)
		{
			WeatherState.setFrame(null);
			WeatherState.setServer(null); // the next login sends its own
			audio.stop();
		}
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		try
		{
			update();
		}
		catch (RuntimeException e)
		{
			// weather must never break a frame
			log.warn("Real Weather failed", e);
			WeatherState.setFrame(null);
		}
	}

	private void update()
	{
		Player player = client.getLocalPlayer();
		if (client.getGameState() != GameState.LOGGED_IN || player == null)
		{
			WeatherState.setFrame(null);
			return;
		}
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint lp = player.getLocalLocation();
		if (wv == null || lp == null)
		{
			WeatherState.setFrame(null);
			return;
		}
		int plane = wv.getPlane();
		// in an instance, the weather of the place it was copied from
		WorldPoint source = wv.isInstance() ? WorldPoint.fromLocalInstance(client, lp) : WorldPoint.fromLocal(client, lp);
		boolean surface = source != null && source.getY() < 4160;
		int sx = lp.getSceneX(), sy = lp.getSceneY();
		boolean sheltered = WeatherState.roofed(wv.getTileSettings(), wv.getScene() != null ? wv.getScene().getTiles() : null,
			plane, Math.max(0, sx), Math.max(0, sy));
		long now = System.nanoTime() / 1_000_000L;
		WeatherOptions o = options;
		WeatherFrame frame = atmosphere.update(source != null ? source.getX() : 0, source != null ? source.getY() : 0, surface,
			sheltered, now, System.currentTimeMillis(), o, WeatherState.server());
		WeatherState.setFrame(frame);
		if (o.weather && o.weatherAudio)
		{
			audio.update(frame, client.getPreferences().getAreaSoundEffectVolume() / 127.0);
		}
	}
}
