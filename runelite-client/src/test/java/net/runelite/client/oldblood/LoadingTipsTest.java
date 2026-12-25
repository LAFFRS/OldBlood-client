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
package net.runelite.client.oldblood;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LoadingTipsTest
{
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	@Test
	public void theBuiltInTipsAreShort()
	{
		LoadingTips tips = LoadingTips.builtIn();
		assertEquals("Did you know?", tips.getTitle());
		assertEquals(6, tips.getSecondsEach());
		assertTrue(tips.getTips().size() >= 50);
		for (String tip : tips.getTips())
		{
			assertTrue(tip, tip.length() <= 110);
		}
	}

	@Test
	public void unknownKeysAndUnusableTipsAreIgnored()
	{
		LoadingTips tips = LoadingTips.parse("{\"new\": {\"a\": [1]}, \"secondsEach\": 0, \"pictures\": [\"x.jpg\"], "
			+ "\"tips\": [\"  One. \", 2, null, \"\", {\"text\": \"three\"}, \"two\\nlines\", \"" + "long ".repeat(40) + "\", \"Two.\"]}");
		assertEquals("Did you know?", tips.getTitle());
		assertEquals(3, tips.getSecondsEach());
		assertEquals(List.of("One.", "Two."), tips.getTips());
	}

	@Test
	public void aFileWithoutTipsIsRefused()
	{
		for (String bad : new String[]{"", "[]", "{}", "{\"tips\": []}", "{\"tips\": 5}", "<html>not found</html>"})
		{
			try
			{
				LoadingTips.parse(bad);
			}
			catch (RuntimeException e)
			{
				continue;
			}
			fail(bad);
		}
	}

	@Test
	public void theKeptCopyIsUsedUnlessItIsDamaged() throws Exception
	{
		File kept = folder.newFile();
		Files.write(kept.toPath(), "{\"title\": \"News\", \"secondsEach\": 8, \"tips\": [\"Kept.\"]}".getBytes(StandardCharsets.UTF_8));
		assertEquals(new LoadingTips("News", 8, List.of("Kept.")), LoadingTips.load(kept));
		Files.write(kept.toPath(), "{\"tips\": [\"Ke".getBytes(StandardCharsets.UTF_8));
		assertEquals(LoadingTips.builtIn(), LoadingTips.load(kept));
		assertEquals(LoadingTips.builtIn(), LoadingTips.load(new File(folder.getRoot(), "none")));
	}

	@Test
	public void onlyAGoodFileFromTheWebsiteIsKept() throws Exception
	{
		File kept = new File(folder.getRoot(), "cache/loading-tips.json");
		OkHttpClient http = new OkHttpClient();
		try (MockWebServer website = new MockWebServer())
		{
			website.enqueue(new MockResponse().setResponseCode(404).setBody("{\"tips\": [\"Not found.\"]}"));
			website.enqueue(new MockResponse().setBody("<html>a page</html>"));
			website.enqueue(new MockResponse().setBody("{\"tips\": [\"New.\"]}"));
			String url = website.url("/oldblood/loading-tips.json").toString();
			for (int i = 0; i < 3; i++)
			{
				assertFalse(kept.exists());
				LoadingTips.refresh(http, url, kept.toPath());
				website.takeRequest();
				for (int wait = 0; http.dispatcher().runningCallsCount() > 0 && wait < 500; wait++)
				{
					Thread.sleep(10);
				}
			}
			assertEquals(List.of("New."), LoadingTips.load(kept).getTips());
		}
		LoadingTips.refresh(http, "no address", kept.toPath());
		assertEquals(List.of("New."), LoadingTips.load(kept).getTips());
	}
}
