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

import com.google.common.annotations.VisibleForTesting;
import com.google.common.collect.ImmutableMap;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.oldblood.OldBlood;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * OldBlood: looks players up on the OldBlood server's hiscores (GET /api/hiscores/player/&lt;name&gt; on
 * the oldblood.host setting's HTTP port), never on Jagex's. The endpoint arguments are kept for the
 * plugins that pass one, but OldBlood has a single table, so they don't change the answer.
 */
@Slf4j
@Singleton
public class HiscoreClient
{
	/** Server skill ids/labels that differ from RuneLite's names. */
	private static final Map<String, String> ALIASES = ImmutableMap.of("runecrafting", "runecraft");

	private final OkHttpClient client;
	private final Gson gson;

	@Inject
	private HiscoreClient(OkHttpClient client, Gson gson)
	{
		this.client = client;
		this.gson = gson;
	}

	public HiscoreResult lookup(String username) throws IOException
	{
		return lookup(username, HiscoreEndpoint.NORMAL);
	}

	public HiscoreResult lookup(String username, HiscoreEndpoint endpoint) throws IOException
	{
		try (Response response = client.newCall(buildRequest(username)).execute())
		{
			return processResponse(username, response);
		}
	}

	public CompletableFuture<HiscoreResult> lookupAsync(String username, HiscoreEndpoint endpoint)
	{
		CompletableFuture<HiscoreResult> future = new CompletableFuture<>();

		client.newCall(buildRequest(username)).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				future.completeExceptionally(e);
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				try (response)
				{
					future.complete(processResponse(username, response));
				}
				catch (Exception e)
				{
					future.completeExceptionally(e);
				}
			}
		});

		return future;
	}

	@VisibleForTesting
	static HttpUrl lookupUrl(String username)
	{
		return HttpUrl.get(OldBlood.httpBase()).newBuilder()
			.addPathSegments("api/hiscores/player")
			.addPathSegment(username.replace('\u00A0', ' '))
			.build();
	}

	private static Request buildRequest(String username)
	{
		HttpUrl url = lookupUrl(username);
		log.debug("Built URL {}", url);
		return new Request.Builder()
			.url(url)
			.build();
	}

	private HiscoreResult processResponse(String username, Response response) throws IOException
	{
		if (!response.isSuccessful())
		{
			if (response.code() == 404)
			{
				return null; // not on the OldBlood hiscores
			}

			throw new IOException("Error retrieving data from the OldBlood hiscores: " + response);
		}

		return parse(gson, username, response.body().charStream());
	}

	/**
	 * Reads the server's answer. Skills RuneLite has no row for are skipped, and so are rows the
	 * server doesn't send (OldBlood has no boss, clue or activity hiscores).
	 */
	@VisibleForTesting
	static HiscoreResult parse(Gson gson, String username, Reader json) throws IOException
	{
		HiscoreResponse hiscoreResponse;
		try
		{
			hiscoreResponse = gson.fromJson(json, HiscoreResponse.class);
		}
		catch (JsonParseException ex)
		{
			throw new IOException("Error deserializing hiscore response", ex);
		}

		if (hiscoreResponse == null || hiscoreResponse.skills == null)
		{
			throw new IOException("Error retrieving data from the OldBlood hiscores: no skills in the answer");
		}

		Map<String, HiscoreSkill> byName = new HashMap<>();
		for (HiscoreSkill s : HiscoreSkill.values())
		{
			if (s.getType() == HiscoreSkillType.SKILL || s.getType() == HiscoreSkillType.OVERALL)
			{
				byName.put(key(s.getName()), s);
			}
		}

		Map<HiscoreSkill, Skill> skills = new HashMap<>();
		if (hiscoreResponse.overall != null)
		{
			skills.put(HiscoreSkill.OVERALL, new Skill(rank(hiscoreResponse.overall.rank), hiscoreResponse.overall.level, hiscoreResponse.overall.xp));
		}
		for (HiscoreResponse.Entry entry : hiscoreResponse.skills)
		{
			if (entry == null)
			{
				continue;
			}
			HiscoreSkill s = byName.get(key(entry.label));
			if (s == null)
			{
				s = byName.get(key(entry.id));
			}
			if (s == null)
			{
				log.debug("unknown skill in hiscore: {} ({})", entry.label, entry.id);
				continue;
			}
			skills.put(s, new Skill(rank(entry.rank), entry.level, entry.xp));
		}

		String name = hiscoreResponse.name == null || hiscoreResponse.name.isEmpty() ? username : hiscoreResponse.name;
		return new HiscoreResult(name, ImmutableMap.copyOf(skills), hiscoreResponse.mode, hiscoreResponse.account);
	}

	private static int rank(Integer rank)
	{
		return rank == null ? -1 : rank;
	}

	private static String key(String name)
	{
		if (name == null)
		{
			return "";
		}
		String k = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
		return ALIASES.getOrDefault(k, k);
	}
}
