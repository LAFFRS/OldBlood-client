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
 * One frame of weather, for the drawing code (GPU plugin, overlay, sounds): how much falls, the fog and
 * light, and the wind. Rain, snow and hail are 0..1 (a full downpour is 1); the wind is in tiles a second.
 */
public final class WeatherFrame
{
	public final WeatherKind kind;
	/** Outdoors on the surface (not underground); weather draws only then. */
	public final boolean surface;
	/** Not under a roof where the player stands. */
	public final boolean outdoor;
	public final double rain;
	public final double snow;
	public final double hail;
	/** 0..1: how blowing the snow is (blizzards). */
	public final double blowingSnow;
	/** Wet look, 0..1: follows the rain and dries slowly. */
	public final double wetness;
	/** Distance fog, as a share of the draw distance the fog reaches in (0..0.95). */
	public final double fogReach;
	/** The scene's light: a multiplier per channel (night, dusk, cloud, storm, wet), and lightning on top. */
	public final float shadeR, shadeG, shadeB;
	public final double flash;
	/** The fog's colour, 0..1 per channel, before the sky's own colour is mixed in by {@link #fogMix}. */
	public final float fogR, fogG, fogB;
	public final double fogMix;
	public final double windX;
	public final double windY;
	public final double windSpeed;
	public final double hour;
	/** The front after this one and minutes until it, or null. */
	public final WeatherKind next;
	public final double minutesUntilNext;
	/** True when the server's world weather drives this frame (not the fallback or a personal pick). */
	public final boolean world;

	WeatherFrame(WeatherKind kind, boolean surface, boolean outdoor, double rain, double snow, double hail, double blowingSnow,
		double wetness, double fogReach, float shadeR, float shadeG, float shadeB, double flash, float fogR, float fogG, float fogB,
		double fogMix, double windX, double windY, double windSpeed, double hour, WeatherKind next, double minutesUntilNext,
		boolean world)
	{
		this.kind = kind;
		this.surface = surface;
		this.outdoor = outdoor;
		this.rain = rain;
		this.snow = snow;
		this.hail = hail;
		this.blowingSnow = blowingSnow;
		this.wetness = wetness;
		this.fogReach = fogReach;
		this.shadeR = shadeR;
		this.shadeG = shadeG;
		this.shadeB = shadeB;
		this.flash = flash;
		this.fogR = fogR;
		this.fogG = fogG;
		this.fogB = fogB;
		this.fogMix = fogMix;
		this.windX = windX;
		this.windY = windY;
		this.windSpeed = windSpeed;
		this.hour = hour;
		this.next = next;
		this.minutesUntilNext = minutesUntilNext;
		this.world = world;
	}

	/** Anything to draw over the scene's light at all. */
	public boolean shaded()
	{
		return shadeR < 0.999f || shadeG < 0.999f || shadeB < 0.999f || flash > 0.001;
	}
}
