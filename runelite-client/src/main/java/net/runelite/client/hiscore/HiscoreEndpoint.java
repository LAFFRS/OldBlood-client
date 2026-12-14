/*
 * Copyright (c) 2017, Adam <Adam@sigterm.info>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 *  Redistributions of source code must retain the above copyright notice, this
 *   list of conditions and the following disclaimer.
 *
 *  Redistributions in binary form must reproduce the above copyright notice,
 *   this list of conditions and the following disclaimer in the documentation
 *   and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.hiscore;

import java.util.Set;
import lombok.Getter;
import net.runelite.api.WorldType;

@Getter
public enum HiscoreEndpoint
{
	NORMAL("Normal"),
	IRONMAN("Ironman"),
	HARDCORE_IRONMAN("Hardcore Ironman"),
	ULTIMATE_IRONMAN("Ultimate Ironman"),
	DEADMAN("Deadman"),
	SEASONAL("Leagues"),
	TOURNAMENT("Tournament"),
	FRESH_START_WORLD("Fresh Start"),
	PURE("1 Defence Pure"),
	LEVEL_3_SKILLER("Level 3 Skiller"),
	HARDCORE_MAIN("Hardcore Main"),
	;

	private final String name;

	// OldBlood: no Jagex hiscore addresses. Every lookup goes to the OldBlood server (HiscoreClient), which
	// has one table; the endpoint only says which kind of world or account a name came from.
	HiscoreEndpoint(String name)
	{
		this.name = name;
	}

	public static HiscoreEndpoint fromWorldTypes(Set<WorldType> worldTypes)
	{
		if (worldTypes.contains(WorldType.SEASONAL))
		{
			return HiscoreEndpoint.SEASONAL;
		}
		else if (worldTypes.contains(WorldType.TOURNAMENT_WORLD))
		{
			return HiscoreEndpoint.TOURNAMENT;
		}
		else if (worldTypes.contains(WorldType.DEADMAN))
		{
			return HiscoreEndpoint.DEADMAN;
		}
		else if (worldTypes.contains(WorldType.FRESH_START_WORLD))
		{
			return HiscoreEndpoint.FRESH_START_WORLD;
		}
		else if (worldTypes.contains(WorldType.HARDCORE_MAIN))
		{
			return HiscoreEndpoint.HARDCORE_MAIN;
		}
		else
		{
			return HiscoreEndpoint.NORMAL;
		}
	}
}
