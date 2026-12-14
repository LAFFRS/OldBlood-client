/*
 * Copyright (c) 2017, Adam <Adam@sigterm.info>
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
package net.runelite.client.hiscore;

import java.util.Map;
import javax.annotation.Nullable;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

/**
 * One player's hiscores. OldBlood: also the player's difficulty mode and account type, as the
 * OldBlood server reports them (null when unknown).
 */
@Getter
@EqualsAndHashCode
@ToString
public final class HiscoreResult
{
	private final String player;
	private final Map<HiscoreSkill, Skill> skills;
	/** OldBlood difficulty mode id, e.g. "classic" (Adventurer, Classic, Veteran, Legendary). */
	@Nullable
	private final String mode;
	/** OldBlood account type id, e.g. "regular", "ironman", "hardcore", "ultimate". */
	@Nullable
	private final String account;

	public HiscoreResult(String player, Map<HiscoreSkill, Skill> skills)
	{
		this(player, skills, null, null);
	}

	public HiscoreResult(String player, Map<HiscoreSkill, Skill> skills, @Nullable String mode, @Nullable String account)
	{
		this.player = player;
		this.skills = skills;
		this.mode = mode;
		this.account = account;
	}

	public Skill getSkill(HiscoreSkill skill)
	{
		return skills.get(skill);
	}
}
