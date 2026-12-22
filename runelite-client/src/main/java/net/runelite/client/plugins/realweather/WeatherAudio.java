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
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import lombok.extern.slf4j.Slf4j;

/**
 * Rain, wind and thunder, made on the fly as the browser client's WeatherAudio makes them (filtered noise
 * with drop clicks, a low wind wash, a rumble after a lightning flash), at the game's area-sound volume and
 * the browser's levels. Muffled under a roof. One small daemon thread writes a sound line while anything is
 * audible and closes it after a few quiet seconds.
 */
@Slf4j
final class WeatherAudio
{
	private static final float RATE = 22050f;
	private static final int BLOCK = 441; // 20 ms

	private final Random random = new Random();
	private volatile double rainTarget;
	private volatile double windTarget;
	private volatile double muffle;
	private volatile boolean thunderPending;
	private volatile boolean stopped = true;
	private Thread thread;
	private double lastFlash;

	/** @param volume the game's area-sound volume, 0..1 */
	synchronized void update(WeatherFrame frame, double volume)
	{
		double shelter = frame.outdoor ? 1 : 0.24;
		double wind = Math.max(0, frame.windSpeed - 1.5);
		rainTarget = frame.surface ? volume * shelter * frame.rain * 0.34 : 0;
		windTarget = frame.surface ? volume * shelter * Math.min(0.59, Math.min(0.30, wind * 0.011) * (1 - frame.rain * 0.36)) : 0;
		muffle = frame.outdoor ? 0 : 1;
		if (frame.flash > 0.3 && lastFlash <= 0.3 && volume > 0)
		{
			thunderPending = true;
		}
		lastFlash = frame.flash;
		if ((rainTarget > 0.001 || windTarget > 0.001 || thunderPending) && (thread == null || !thread.isAlive()))
		{
			stopped = false;
			thread = new Thread(this::run, "Real Weather sound");
			thread.setDaemon(true);
			thread.start();
		}
	}

	synchronized void stop()
	{
		stopped = true;
		rainTarget = 0;
		windTarget = 0;
		thunderPending = false;
	}

	private void run()
	{
		AudioFormat format = new AudioFormat(RATE, 16, 1, true, false);
		try (SourceDataLine line = AudioSystem.getSourceDataLine(format))
		{
			line.open(format, BLOCK * 2 * 8);
			line.start();
			byte[] bytes = new byte[BLOCK * 2];
			double rain = 0, wind = 0, rainLow = 0, windLow = 0, drop = 0, dropFilter = 0;
			double thunderAge = -1, thunderLow = 0, thunderDelay = 0;
			int quiet = 0;
			while (!stopped)
			{
				double rainGoal = rainTarget, windGoal = windTarget;
				double rainPole = muffle > 0 ? 0.20 : 0.84, windPole = 0.06;
				if (thunderPending)
				{
					thunderPending = false;
					thunderDelay = 0.65 + random.nextDouble() * 1.5;
					thunderAge = 0;
				}
				for (int i = 0; i < BLOCK; i++)
				{
					rain += (rainGoal - rain) * 0.0004;
					wind += (windGoal - wind) * 0.0003;
					double white = random.nextDouble() * 2 - 1;
					rainLow += (white - rainLow) * rainPole;
					// drops: short bright clicks over the wash
					if (random.nextDouble() < 0.004 + rain * 0.02)
					{
						drop = (0.28 + random.nextDouble() * 0.4);
					}
					drop *= 0.93;
					dropFilter += ((random.nextDouble() * 2 - 1) * drop - dropFilter) * 0.5;
					double rainSample = (rainLow * 0.39 + (white - rainLow) * 0.12 * (1 - muffle * 0.8) + dropFilter * (1 - muffle * 0.7)) * rain;
					windLow += (random.nextDouble() * 2 - 1 - windLow) * windPole;
					double windSample = windLow * 2.2 * wind;
					double thunderSample = 0;
					if (thunderAge >= 0)
					{
						thunderAge += 1 / RATE;
						double t = thunderAge - thunderDelay;
						if (t > 0)
						{
							thunderLow += (random.nextDouble() * 2 - 1 - thunderLow) * 0.02;
							double env = t < 0.075 ? t / 0.075 : Math.exp(-(t - 0.075) * 1.2);
							thunderSample = thunderLow * 2.5 * env * 0.8 * (muffle > 0 ? 0.24 : 1);
							if (t > 3.75)
							{
								thunderAge = -1;
							}
						}
					}
					double sample = Math.max(-1, Math.min(1, rainSample + windSample + thunderSample));
					short v = (short) (sample * 32000);
					bytes[i * 2] = (byte) v;
					bytes[i * 2 + 1] = (byte) (v >> 8);
				}
				line.write(bytes, 0, bytes.length);
				boolean silent = rain < 0.0005 && wind < 0.0005 && rainTarget < 0.001 && windTarget < 0.001 && thunderAge < 0;
				quiet = silent ? quiet + 1 : 0;
				if (quiet > 150) // three quiet seconds
				{
					break;
				}
			}
			line.drain();
		}
		catch (Exception | LinkageError e)
		{
			log.debug("Real Weather: no sound line", e);
		}
	}
}
