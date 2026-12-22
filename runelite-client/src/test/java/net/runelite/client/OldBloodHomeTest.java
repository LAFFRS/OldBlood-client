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
package net.runelite.client;

import java.io.File;
import java.nio.file.Path;
import net.runelite.client.oldblood.OldBlood;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * OldBlood starts fresh: its files live in ~/.oldblood, never in the player's real RuneLite folder
 * (~/.runelite), and the Plugin Hub is off so RuneLite's plugins never come across.
 */
public class OldBloodHomeTest
{
	@Test
	public void homeIsTheOldBloodFolder()
	{
		File home = new File("some-user-home");
		assertEquals(new File(home, ".oldblood"), RuneLite.homeDir(home.getPath()));

		assertEquals(".oldblood", RuneLite.RUNELITE_DIR.getName());
		assertEquals(new File(System.getProperty("user.home")).getAbsoluteFile(), RuneLite.RUNELITE_DIR.getAbsoluteFile().getParentFile());
	}

	@Test
	public void nothingLivesUnderDotRuneLite()
	{
		for (File f : new File[]{RuneLite.RUNELITE_DIR, RuneLite.CACHE_DIR, RuneLite.PLUGINS_DIR, RuneLite.SCREENSHOT_DIR,
			RuneLite.LOGS_DIR, RuneLite.DEFAULT_SESSION_FILE, RuneLite.NOTIFICATIONS_DIR, RuneLite.FONTS_DIR,
			RuneLite.PLUGIN_DATA.toFile(), OldBlood.DIR})
		{
			for (Path part : f.getAbsoluteFile().toPath())
			{
				assertFalse(f + " is under .runelite", part.toString().equalsIgnoreCase(".runelite"));
			}
			assertTrue(f + " is outside the OldBlood folder",
				f.getAbsoluteFile().toPath().startsWith(RuneLite.RUNELITE_DIR.getAbsoluteFile().toPath()));
		}
	}

	@Test
	public void pluginHubIsOff()
	{
		assertFalse(OldBlood.PLUGIN_HUB);
	}
}
