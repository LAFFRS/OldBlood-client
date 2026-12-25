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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.RuneLite;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * The tips on the loading screen, the same as in the browser: the website's /oldblood/loading-tips.json. It is
 * fetched once the client is open and kept for the next start, so a start never waits for it; until then, and
 * without a connection, the copy the client is built with is shown.
 */
@Slf4j
@Value
public class LoadingTips
{
	static final String BUILT_IN = "loading/loading-tips.json";
	private static final File KEPT = new File(RuneLite.CACHE_DIR, "loading-tips.json");
	private static final int MAX_BYTES = 256 * 1024;
	/** The file's own limit is 110; a tip longer than this would not fit. */
	private static final int LONGEST = 140;
	private static final int LONGEST_TITLE = 40;
	private static final int MOST = 500;

	String title;
	int secondsEach;
	List<String> tips;

	/** The newest copy on this PC. */
	public static LoadingTips load()
	{
		return load(KEPT);
	}

	static LoadingTips load(File kept)
	{
		try
		{
			if (kept.isFile() && kept.length() <= MAX_BYTES)
			{
				return parse(new String(Files.readAllBytes(kept.toPath()), StandardCharsets.UTF_8));
			}
		}
		catch (IOException | RuntimeException e)
		{
			log.debug("the kept loading tips can't be read", e);
		}
		return builtIn();
	}

	static LoadingTips builtIn()
	{
		try (InputStream in = LoadingTips.class.getResourceAsStream(BUILT_IN))
		{
			return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("the built-in loading tips can't be read", e);
			return new LoadingTips("", 6, Collections.emptyList());
		}
	}

	/** Keys it doesn't know are ignored, and so is a tip that is no short line of text. Without any tip it throws. */
	static LoadingTips parse(String json)
	{
		JsonObject file = new JsonParser().parse(json).getAsJsonObject();
		List<String> tips = new ArrayList<>();
		JsonArray given = file.getAsJsonArray("tips");
		for (JsonElement e : given == null ? new JsonArray() : given)
		{
			String tip = text(e, LONGEST);
			if (tip != null && tips.size() < MOST)
			{
				tips.add(tip);
			}
		}
		if (tips.isEmpty())
		{
			throw new IllegalArgumentException("no tips");
		}
		String title = text(file.get("title"), LONGEST_TITLE);
		JsonElement seconds = file.get("secondsEach");
		boolean number = seconds != null && seconds.isJsonPrimitive() && seconds.getAsJsonPrimitive().isNumber();
		return new LoadingTips(title == null ? "Did you know?" : title,
			number ? Math.max(3, Math.min(60, seconds.getAsInt())) : 6, Collections.unmodifiableList(tips));
	}

	private static String text(JsonElement e, int longest)
	{
		if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString())
		{
			return null;
		}
		String text = e.getAsString().trim();
		return text.isEmpty() || text.length() > longest || text.chars().anyMatch(Character::isISOControl) ? null : text;
	}

	/** Fetches the website's tips for the next start, in the background. */
	public static void refresh(OkHttpClient http)
	{
		refresh(http, OldBlood.website() + "/oldblood/loading-tips.json", KEPT.toPath());
	}

	static void refresh(OkHttpClient http, String url, Path kept)
	{
		Request request;
		try
		{
			request = new Request.Builder().url(url).build();
		}
		catch (IllegalArgumentException e)
		{
			log.debug("no address for the loading tips: {}", url);
			return;
		}
		http.newCall(request).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				log.debug("the loading tips can't be fetched", e);
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				try (Response r = response)
				{
					if (!r.isSuccessful() || r.body() == null)
					{
						return;
					}
					byte[] file = r.peekBody(MAX_BYTES + 1L).bytes();
					if (file.length > MAX_BYTES)
					{
						return;
					}
					parse(new String(file, StandardCharsets.UTF_8)); // only a good file is kept
					Files.createDirectories(kept.getParent());
					Path next = kept.resolveSibling(kept.getFileName() + ".new");
					Files.write(next, file);
					Files.move(next, kept, StandardCopyOption.REPLACE_EXISTING);
				}
				catch (IOException | RuntimeException e)
				{
					log.debug("the loading tips can't be kept", e);
				}
			}
		});
	}
}
