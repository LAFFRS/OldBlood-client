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

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.Arrays;
import lombok.Value;

/**
 * The voice socket's wire format, shared with the server (server/plugins/interface/Relay.VoiceChat.js)
 * and the browser client (client/game/plugins/voice/voiceProtocol.ts). Audio is Opus, 48 kHz mono,
 * one 20 ms frame per binary message; the server tags each frame it forwards with a 3-byte header:
 * [kind u8][speaker index u16 big-endian][Opus frame].
 */
final class VoiceProtocol
{
	static final int KIND_NEARBY = 0;
	static final int KIND_CLAN = 1;
	static final int KIND_FRIENDS = 2;
	static final int SAMPLE_RATE = 48_000;
	static final int FRAME_SAMPLES = 960;
	static final int BITRATE = 24_000;
	/** Chebyshev tiles: the server forwards Nearby voice only below this, and the volume fades to it. */
	static final int AUDIBLE_DISTANCE = 15;
	/** The game message that carries this login's voice key; never shown in the chatbox. */
	static final String KEY_PREFIX = "[voice-key] ";
	/** Server close codes after which reconnecting can't help: bad key, replaced, logged out, bad message. */
	static final int[] FINAL_CLOSE_CODES = {4001, 4002, 4003, 4004};

	private static final Gson GSON = new Gson();

	private VoiceProtocol()
	{
	}

	/** One frame the server forwarded: who spoke, through which mode, and the Opus bytes. */
	@Value
	static class Frame
	{
		int kind;
		int speaker;
		byte[] opus;
	}

	static Frame decodeFrame(byte[] data)
	{
		if (data == null || data.length < 4)
		{
			return null;
		}
		int speaker = (data[1] & 0xff) << 8 | data[2] & 0xff;
		return new Frame(data[0] & 0xff, speaker, Arrays.copyOfRange(data, 3, data.length));
	}

	/** The key in a game message from the server, or null when the message is something else. */
	static String keyFromMessage(String message)
	{
		if (message == null || !message.startsWith(KEY_PREFIX))
		{
			return null;
		}
		String key = message.substring(KEY_PREFIX.length());
		return key.matches("[A-Za-z0-9_-]{8,64}") ? key : null;
	}

	/** The voice socket next to the game server's http port: ws://host:port/voice. */
	static String socketUrl(String httpBase)
	{
		String base = httpBase.replaceAll("/+$", "");
		if (base.startsWith("https://"))
		{
			return "wss://" + base.substring("https://".length()) + "/voice";
		}
		if (base.startsWith("http://"))
		{
			return "ws://" + base.substring("http://".length()) + "/voice";
		}
		return null;
	}

	static String authMessage(String key)
	{
		JsonObject message = new JsonObject();
		message.addProperty("type", "auth");
		message.addProperty("key", key);
		return GSON.toJson(message);
	}

	static String modeMessage(VoiceMode mode, boolean mic)
	{
		JsonObject message = new JsonObject();
		message.addProperty("type", "mode");
		message.addProperty("mode", mode.getWire());
		message.addProperty("mic", mic);
		return GSON.toJson(message);
	}

	static JsonObject parseText(String text)
	{
		try
		{
			return GSON.fromJson(text, JsonObject.class);
		}
		catch (RuntimeException e)
		{
			return null;
		}
	}

	static boolean isFinalClose(int code)
	{
		for (int finalCode : FINAL_CLOSE_CODES)
		{
			if (code == finalCode)
			{
				return true;
			}
		}
		return false;
	}

	/** Volume of a Nearby speaker this many tiles away: full up close, fading to nothing at 15. */
	static float volume(int distance)
	{
		if (distance <= 1)
		{
			return 1f;
		}
		if (distance >= AUDIBLE_DISTANCE)
		{
			return 0f;
		}
		float t = (distance - 1) / (float) (AUDIBLE_DISTANCE - 1);
		return 1f - t * t;
	}
}
