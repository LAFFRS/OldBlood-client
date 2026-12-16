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

import com.google.gson.JsonObject;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.RuneLite;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/**
 * One voice socket to the game server (see VoiceProtocol). Callbacks arrive on OkHttp's threads.
 */
@Slf4j
class VoiceConnection extends WebSocketListener
{
	/** Outgoing audio waiting on a slow connection beyond this is dropped, not queued. */
	private static final long MAX_QUEUED_BYTES = 16 * 1024;

	interface Listener
	{
		void ready(VoiceConnection connection, int ownIndex, String nextKey);

		void frame(VoiceConnection connection, VoiceProtocol.Frame frame);

		void closed(VoiceConnection connection, int code);
	}

	private final Listener listener;
	private final WebSocket socket;
	private volatile boolean ready;
	private volatile boolean closed;

	VoiceConnection(OkHttpClient okHttpClient, String url, String key, Listener listener)
	{
		this.listener = listener;
		OkHttpClient client = okHttpClient.newBuilder()
			// Keeps home routers from dropping a quiet voice socket.
			.pingInterval(20, TimeUnit.SECONDS)
			.build();
		Request request = new Request.Builder()
			.url(url)
			.header("User-Agent", RuneLite.USER_AGENT)
			.build();
		socket = client.newWebSocket(request, this);
		socket.send(VoiceProtocol.authMessage(key));
	}

	boolean isReady()
	{
		return ready && !closed;
	}

	void sendMode(VoiceMode mode, boolean mic)
	{
		if (isReady())
		{
			socket.send(VoiceProtocol.modeMessage(mode, mic));
		}
	}

	void sendFrame(byte[] opus)
	{
		if (isReady() && socket.queueSize() < MAX_QUEUED_BYTES)
		{
			socket.send(ByteString.of(opus));
		}
	}

	void close()
	{
		closed = true;
		socket.close(1000, "voice off");
	}

	@Override
	public void onMessage(WebSocket webSocket, String text)
	{
		JsonObject message = VoiceProtocol.parseText(text);
		int index;
		String key;
		try
		{
			if (message == null || !message.has("type") || !"ready".equals(message.get("type").getAsString()))
			{
				return;
			}
			index = message.has("index") ? message.get("index").getAsInt() : -1;
			key = message.has("key") ? message.get("key").getAsString() : null;
		}
		catch (RuntimeException e)
		{
			// A field of the wrong shape: not a message this client understands.
			return;
		}
		ready = true;
		listener.ready(this, index, key);
	}

	@Override
	public void onMessage(WebSocket webSocket, ByteString bytes)
	{
		VoiceProtocol.Frame frame = VoiceProtocol.decodeFrame(bytes.toByteArray());
		if (frame != null && !closed)
		{
			listener.frame(this, frame);
		}
	}

	@Override
	public void onClosing(WebSocket webSocket, int code, String reason)
	{
		webSocket.close(1000, null);
		finish(code);
	}

	@Override
	public void onFailure(WebSocket webSocket, Throwable t, Response response)
	{
		log.debug("voice socket failed", t);
		finish(1006);
	}

	private void finish(int code)
	{
		ready = false;
		if (!closed)
		{
			closed = true;
			listener.closed(this, code);
		}
	}
}
