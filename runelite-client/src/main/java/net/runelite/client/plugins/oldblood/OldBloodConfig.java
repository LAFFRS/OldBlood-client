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
package net.runelite.client.plugins.oldblood;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

/**
 * OldBlood's display options (the old OldBlood client's "oldblood" group, same keys). They change only
 * what this player sees; damage, HP and the game are unchanged. All on by default (the owner's choice). Also switched with ::hpbars, ::x10 and
 * ::oldhits in chat (::oldblood lists them).
 * The first three are for a server without looks of its own: OldBlood's (::hitsplats, HitsplatLook) replaces all three,
 * so they are hidden.
 */
@ConfigGroup(OldBloodConfig.GROUP)
public interface OldBloodConfig extends Config
{
	String GROUP = "oldblood";
	String PARTICLES_718 = "particles718";

	@ConfigItem(
		keyName = "necroticBars",
		name = "Pre-EoC health bars",
		description = "Pre-EoC health bars above heads instead of the 30 pixel ones (only on your screen).",
		position = 2,
		hidden = true
	)
	default boolean necroticBars()
	{
		return true;
	}

	@ConfigItem(
		keyName = "x10",
		name = "x10 hits and HP",
		description = "Hitsplats and your HP orb show x10, like 667 Constitution (only on your screen).",
		position = 3,
		hidden = true
	)
	default boolean x10()
	{
		return true;
	}

	@ConfigItem(
		keyName = "oldHits",
		name = "Pre-EoC hitsplats",
		description = "Old style hit marks with the attack style icon (only on your screen).",
		position = 4,
		hidden = true
	)
	default boolean oldHits()
	{
		return true;
	}

	/**
	 * Read by OldBlood HD, the only thing that draws the 718 particles (owner 2026-12-23: none in the normal client),
	 * from net.runelite.client.plugins.gpu.particles.ParticleTracker718, in the subtle look.
	 */
	@ConfigItem(
		keyName = PARTICLES_718,
		name = "718 particles",
		description = "2012-style particle effects on spells, teleports, capes and skillcape emotes, kept subtle (only on your screen). Only with OldBlood HD on.",
		position = 5
	)
	default boolean particles718()
	{
		return true;
	}

}
