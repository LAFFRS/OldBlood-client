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

import net.runelite.api.Constants;
import net.runelite.api.Tile;

/**
 * What the weather pieces share, across plugins: the server's world weather (set by the OldBlood plugin,
 * which is always on and hides the server's line), the Real Weather plugin's current frame (null while it
 * is off), and when the GPU plugin last drew it (so the plain overlay knows to stand in, under 117 HD).
 */
public final class WeatherState
{
	private static volatile ServerWeather server;
	private static volatile WeatherFrame frame;
	private static volatile long gpuDrawnAt;
	private static volatile RealWeatherConfig.Quality quality = RealWeatherConfig.Quality.MEDIUM;

	private WeatherState()
	{
	}

	public static ServerWeather server()
	{
		return server;
	}

	public static void setServer(ServerWeather weather)
	{
		server = weather;
	}

	/** The frame to draw, or null when Real Weather is off or nothing is set up yet. */
	public static WeatherFrame frame()
	{
		return frame;
	}

	static void setFrame(WeatherFrame f)
	{
		frame = f;
	}

	/** Weather detail (how many drops fall). */
	public static RealWeatherConfig.Quality quality()
	{
		return quality;
	}

	static void setQuality(RealWeatherConfig.Quality q)
	{
		quality = q != null ? q : RealWeatherConfig.Quality.MEDIUM;
	}

	/**
	 * Under cover at a scene tile: a roof flag on this level or any above it, or a floor above (the browser's
	 * isRoofedTile). Tiles outside the arrays count as covered.
	 */
	public static boolean roofed(byte[][][] settings, Tile[][][] tiles, int plane, int sceneX, int sceneY)
	{
		for (int level = plane; level < Constants.MAX_Z; level++)
		{
			byte[][] row = settings[level];
			if (sceneX >= row.length || sceneY >= row[sceneX].length)
			{
				return true;
			}
			if ((row[sceneX][sceneY] & Constants.TILE_FLAG_UNDER_ROOF) != 0)
			{
				return true;
			}
			if (level > plane && tiles != null && sceneX < tiles[level].length && sceneY < tiles[level][sceneX].length)
			{
				Tile tile = tiles[level][sceneX][sceneY];
				if (tile != null && (tile.getSceneTilePaint() != null || tile.getSceneTileModel() != null)
					&& (settings[1][sceneX][sceneY] & Constants.TILE_FLAG_BRIDGE) == 0)
				{
					return true;
				}
			}
		}
		return false;
	}

	/** The GPU plugin drew this frame's weather (rain, snow, shade) itself. */
	public static void gpuDrew()
	{
		gpuDrawnAt = System.currentTimeMillis();
	}

	static boolean gpuDrawing(long now)
	{
		return now - gpuDrawnAt < 500;
	}
}
