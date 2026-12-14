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
package net.runelite.client.hiscore;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;

/** OldBlood: HiscoreClient reads the OldBlood server's /api/hiscores/player answer. */
public class OldBloodHiscoreClientTest
{
	private static final Gson GSON = new Gson();

	private static HiscoreResult parseResource() throws IOException
	{
		// a real answer from server/plugins/oldblood/hiscores (made-up characters in a throwaway save database)
		try (Reader in = new InputStreamReader(OldBloodHiscoreClientTest.class.getResourceAsStream("oldblood-player.json"), StandardCharsets.UTF_8))
		{
			return HiscoreClient.parse(GSON, "test iron", in);
		}
	}

	@Test
	public void readsTheServerAnswer() throws IOException
	{
		HiscoreResult result = parseResource();
		assertEquals("Test Iron", result.getPlayer());
		assertEquals("veteran", result.getMode());
		assertEquals("hardcore", result.getAccount());

		assertEquals(new Skill(2, 1201, 3857077), result.getSkill(HiscoreSkill.OVERALL));
		assertEquals(new Skill(2, 40, 37224), result.getSkill(HiscoreSkill.ATTACK));
		assertEquals(new Skill(2, 70, 737627), result.getSkill(HiscoreSkill.HITPOINTS));
		// the server says "Runecrafting", RuneLite "Runecraft"
		assertEquals(new Skill(2, 60, 273742), result.getSkill(HiscoreSkill.RUNECRAFT));
		// not ranked: rank null on the server, -1 here
		assertEquals(new Skill(-1, 1, 0), result.getSkill(HiscoreSkill.SAILING));
		// overall and all 24 skills, and nothing the server doesn't have (bosses, clues, activities)
		assertEquals(25, result.getSkills().size());
		assertNull(result.getSkill(HiscoreSkill.ZULRAH));
		assertNull(result.getSkill(HiscoreSkill.CLUE_SCROLL_ALL));
	}

	@Test
	public void skipsUnknownSkillsAndKeepsTheAskedName() throws IOException
	{
		String json = "{\"mode\":\"classic\",\"account\":\"regular\",\"overall\":{\"rank\":5,\"level\":30,\"xp\":1000},"
			+ "\"skills\":[{\"id\":\"necromancy\",\"label\":\"Necromancy\",\"rank\":1,\"level\":5,\"xp\":400},"
			+ "{\"id\":\"mining\",\"label\":\"Mining\",\"rank\":3,\"level\":7,\"xp\":600}]}";
		HiscoreResult result = HiscoreClient.parse(GSON, "Someone", new StringReader(json));
		assertEquals("Someone", result.getPlayer());
		assertEquals(2, result.getSkills().size());
		assertEquals(new Skill(3, 7, 600), result.getSkill(HiscoreSkill.MINING));
	}

	@Test(expected = IOException.class)
	public void notJson() throws IOException
	{
		HiscoreClient.parse(GSON, "x", new StringReader("<html>oops</html>"));
	}

	@Test(expected = IOException.class)
	public void noSkills() throws IOException
	{
		HiscoreClient.parse(GSON, "x", new StringReader("{\"error\":\"not found\"}"));
	}

	@Test
	public void asksTheOldBloodServer()
	{
		String host = System.getProperty("oldblood.host");
		String port = System.getProperty("oldblood.httpPort");
		try
		{
			System.setProperty("oldblood.host", "127.0.0.1");
			System.setProperty("oldblood.httpPort", "43790");
			assertEquals("http://127.0.0.1:43790/api/hiscores/player/Test%20Iron", HiscoreClient.lookupUrl("Test\u00A0Iron").toString());
		}
		finally
		{
			restore("oldblood.host", host);
			restore("oldblood.httpPort", port);
		}
	}

	private static void restore(String key, String value)
	{
		if (value == null)
		{
			System.clearProperty(key);
		}
		else
		{
			System.setProperty(key, value);
		}
	}
}
