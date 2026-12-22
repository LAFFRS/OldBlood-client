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
 * OldBlood's world weather from the server (server/plugins/oldblood/weather): the same front for every
 * player. The desktop client can't take plugin messages, so the server sends it as a game message the
 * OldBlood plugin hides: "[weather] 1 &lt;kind&gt; &lt;wind 0-7&gt; &lt;seconds left&gt; &lt;next kind&gt; &lt;forced 0|1&gt;".
 * Wind is a compass point the wind blows toward, 0 east, counting anticlockwise (2 north, 4 west, 6 south).
 */
public final class ServerWeather
{
	public static final String PREFIX = "[weather] ";

	public final WeatherKind kind;
	public final int wind;
	/** System.currentTimeMillis() when this front gives way to {@link #next}. */
	public final long endsAt;
	public final WeatherKind next;
	public final boolean forced;

	public ServerWeather(WeatherKind kind, int wind, long endsAt, WeatherKind next, boolean forced)
	{
		this.kind = kind;
		this.wind = wind;
		this.endsAt = endsAt;
		this.next = next;
		this.forced = forced;
	}

	/** The weather in a game message, or null if the message isn't one (or is from a newer server). */
	public static ServerWeather fromMessage(String message, long now)
	{
		if (message == null || !message.startsWith(PREFIX))
		{
			return null;
		}
		String[] parts = message.substring(PREFIX.length()).trim().split(" ");
		if (parts.length < 6 || !"1".equals(parts[0]))
		{
			return null;
		}
		try
		{
			WeatherKind kind = WeatherKind.fromIndex(Integer.parseInt(parts[1]));
			int wind = Integer.parseInt(parts[2]);
			long seconds = Long.parseLong(parts[3]);
			WeatherKind next = WeatherKind.fromIndex(Integer.parseInt(parts[4]));
			if (kind == null)
			{
				return null;
			}
			seconds = Math.max(0, Math.min(86400, seconds));
			return new ServerWeather(kind, wind >= 0 && wind < 8 ? wind : 0, now + seconds * 1000, next != null ? next : kind,
				"1".equals(parts[5]));
		}
		catch (NumberFormatException e)
		{
			return null;
		}
	}

	/** The wind's heading in radians, world x east and y north (the browser's COMPASS_HEADINGS). */
	public double windAngle()
	{
		return wind * Math.PI / 4;
	}
}
