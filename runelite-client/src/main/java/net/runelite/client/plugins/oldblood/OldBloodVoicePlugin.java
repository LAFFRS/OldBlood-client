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

import com.google.inject.Provides;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Keybind;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.KeyManager;
import net.runelite.client.oldblood.OldBlood;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.HotkeyListener;
import okhttp3.OkHttpClient;

/**
 * Voice chat through the game server (Relay.VoiceChat.js), the twin of the browser client's Voice
 * Chat plugin: the chatbox's Report button becomes the voice button once the world sends a voice
 * key, and a click cycles Off → Nearby (players close by, fading with distance) → Clan (your clan's
 * channel, anywhere) → Friends (your friends chat channel, anywhere) → Off. The key arrives as a
 * hidden game message the OldBlood plugin keeps
 * (VoiceKeys).
 */
@Slf4j
@PluginDescriptor(
	name = "OldBlood Voice",
	description = "Replace Report with voice chat on worlds that have it: Off, Nearby, Clan or Friends",
	tags = {"oldblood", "voice", "proximity", "clan", "friends", "audio", "microphone"},
	// Owner 2026-12-17: voice is part of the game, on for everyone (Off on the button until they pick a mode).
	enabledByDefault = true
)
public class OldBloodVoicePlugin extends Plugin
{
	static final String CYCLE_ACTION = "Cycle voice mode";
	private static final long RECONNECT_MS = 2000;
	private static final long PRUNE_MS = 5000;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private OldBloodVoiceConfig config;

	@Inject
	private OkHttpClient okHttpClient;

	@Inject
	private KeyManager keyManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private VoiceKeys keys;

	// Everything below is touched on the client thread only, apart from what the comments say.
	private VoiceMode mode = VoiceMode.OFF;
	/** Volatile: the capture and socket threads read it. */
	private volatile VoiceConnection connection;
	private boolean connecting;
	private volatile VoiceAudio audio;
	/** Read by the socket thread to drop the player's own frames. */
	private volatile int ownIndex = -1;
	/** Each speaker's last frame kind (Nearby or Clan); written by the socket thread. */
	private final Map<Integer, Integer> speakerKinds = new ConcurrentHashMap<>();
	/** Read by the capture thread. */
	private volatile boolean pushToTalkHeld;
	private long reconnectAt;
	private long lastPrune;
	private SavedButton savedButton;
	private VoiceSpeakerOverlay overlay;

	private static final class SavedButton
	{
		Widget button;
		Widget label;
		String[] actions;
		String text;
		int lineHeight;
	}

	private final HotkeyListener pushToTalk = new HotkeyListener(() -> config.pushToTalk())
	{
		@Override
		public void hotkeyPressed()
		{
			pushToTalkHeld = true;
		}

		@Override
		public void hotkeyReleased()
		{
			pushToTalkHeld = false;
		}
	};

	@Provides
	OldBloodVoiceConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(OldBloodVoiceConfig.class);
	}

	@Override
	protected void startUp()
	{
		mode = VoiceMode.OFF;
		overlay = new VoiceSpeakerOverlay(client, this::isSpeaking);
		overlayManager.add(overlay);
		keyManager.registerKeyListener(pushToTalk);
	}

	@Override
	protected void shutDown()
	{
		keyManager.unregisterKeyListener(pushToTalk);
		overlayManager.remove(overlay);
		clientThread.invoke(() ->
		{
			stopVoice();
			mode = VoiceMode.OFF;
			restoreButton();
		});
	}

	boolean isSpeaking(int index)
	{
		VoiceAudio current = audio;
		if (current == null)
		{
			return false;
		}
		Player local = client.getLocalPlayer();
		return local != null && local.getId() == index ? current.isTransmitting() : current.isSpeaking(index);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();
		if (state == GameState.LOGIN_SCREEN || state == GameState.HOPPING || state == GameState.CONNECTION_LOST)
		{
			// Voice never comes back on by itself: the next login starts Off.
			stopVoice();
			mode = VoiceMode.OFF;
			restoreButton();
		}
	}

	@Subscribe
	public void onClientTick(ClientTick event)
	{
		try
		{
			updateButton();
			if (audio == null)
			{
				return;
			}
			for (int id : audio.speakerIds())
			{
				audio.setGain(id, speakerVolume(id));
			}
			long now = System.currentTimeMillis();
			if (now - lastPrune > PRUNE_MS)
			{
				lastPrune = now;
				audio.pruneSpeakers();
			}
			if (reconnectAt != 0 && now >= reconnectAt)
			{
				reconnectAt = 0;
				openConnection();
			}
		}
		catch (RuntimeException e)
		{
			log.warn("OldBlood Voice: {} failed", "onClientTick", e); // never let voice break the game
		}
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		if (savedButton == null || event.getParam1() != InterfaceID.Chatbox.REPORTABUSE
			|| !CYCLE_ACTION.equals(event.getMenuOption()))
		{
			return;
		}
		// Ours, not the report interface: the server never hears of this click.
		event.consume();
		setMode(mode.next());
	}

	/** The Report button becomes the voice button while the world has voice (a key came) or voice is on. */
	private void updateButton()
	{
		if (!keys.has() && connection == null && mode == VoiceMode.OFF)
		{
			restoreButton();
			return;
		}
		Widget button = client.getWidget(InterfaceID.Chatbox.REPORTABUSE);
		Widget label = client.getWidget(InterfaceID.Chatbox.REPORTABUSE_TEXT1);
		if (button == null || label == null)
		{
			return;
		}
		if (savedButton == null || savedButton.button != button || savedButton.label != label)
		{
			restoreButton();
			SavedButton saved = new SavedButton();
			saved.button = button;
			saved.label = label;
			saved.actions = button.getActions() == null ? null : button.getActions().clone();
			saved.text = label.getText();
			saved.lineHeight = label.getLineHeight();
			savedButton = saved;
		}
		String text = connecting
			? "Voice<br><col=ffff00>Wait</col>"
			: "Voice<br><col=" + mode.getColour() + ">" + mode.getLabel() + "</col>";
		if (!text.equals(label.getText()))
		{
			label.setText(text);
			label.setLineHeight(10);
		}
		String[] actions = button.getActions();
		if (actions == null || actions.length < 2 || !CYCLE_ACTION.equals(actions[1]))
		{
			for (int i = 0; actions != null && i < actions.length; i++)
			{
				button.setAction(i, null);
			}
			// The cache's report op (2) is the enabled one, so its hit area and hover stay.
			button.setAction(1, CYCLE_ACTION);
		}
	}

	private void restoreButton()
	{
		SavedButton saved = savedButton;
		if (saved == null)
		{
			return;
		}
		savedButton = null;
		String[] current = saved.button.getActions();
		for (int i = 0; current != null && i < current.length; i++)
		{
			saved.button.setAction(i, saved.actions != null && i < saved.actions.length ? saved.actions[i] : null);
		}
		saved.label.setText(saved.text);
		saved.label.setLineHeight(saved.lineHeight);
	}

	private void setMode(VoiceMode next)
	{
		mode = next;
		reconnectAt = 0;
		if (mode == VoiceMode.OFF)
		{
			stopVoice();
			return;
		}
		if (audio == null)
		{
			audio = new VoiceAudio(this::sendFrame, this::pushToTalkState, this::say);
			audio.start();
		}
		if (!config.listenOnly())
		{
			audio.startMicrophone();
		}
		else
		{
			audio.stopMicrophone();
		}
		if (connection == null)
		{
			openConnection();
		}
		else
		{
			connection.sendMode(mode, audio.isMicrophoneOn());
		}
	}

	private Boolean pushToTalkState()
	{
		return Keybind.NOT_SET.equals(config.pushToTalk()) ? null : pushToTalkHeld;
	}

	private void openConnection()
	{
		String key = keys.take();
		String url = VoiceProtocol.socketUrl(OldBlood.httpBase());
		if (key == null || url == null)
		{
			say("not ready on this world yet.");
			mode = VoiceMode.OFF;
			stopVoice();
			return;
		}
		connecting = true;
		connection = new VoiceConnection(okHttpClient, url, key, new VoiceConnection.Listener()
		{
			@Override
			public void ready(VoiceConnection from, int index, String nextKey)
			{
				ownIndex = index;
				if (nextKey != null)
				{
					keys.set(nextKey);
				}
				clientThread.invoke(() -> connectionReady(from));
			}

			@Override
			public void frame(VoiceConnection from, VoiceProtocol.Frame frame)
			{
				VoiceAudio current = audio;
				if (from != connection || current == null || frame.getSpeaker() == ownIndex)
				{
					return;
				}
				speakerKinds.put(frame.getSpeaker(), frame.getKind());
				current.play(frame.getSpeaker(), frame.getOpus(), 0f);
			}

			@Override
			public void closed(VoiceConnection from, int code)
			{
				clientThread.invoke(() -> connectionClosed(from, code));
			}
		});
	}

	private void connectionReady(VoiceConnection from)
	{
		if (from != connection)
		{
			return;
		}
		connecting = false;
		from.sendMode(mode, audio != null && audio.isMicrophoneOn());
	}

	private void connectionClosed(VoiceConnection from, int code)
	{
		if (from != connection)
		{
			return;
		}
		connection = null;
		if (mode == VoiceMode.OFF)
		{
			return;
		}
		// A dropped connection retries with the key from the last "ready"; anything the server
		// closed on purpose (bad key, replaced, logged out) turns voice off.
		if (!VoiceProtocol.isFinalClose(code) && keys.has())
		{
			connecting = true;
			reconnectAt = System.currentTimeMillis() + RECONNECT_MS;
			return;
		}
		if (client.getGameState() == GameState.LOGGED_IN)
		{
			say("disconnected.");
		}
		mode = VoiceMode.OFF;
		stopVoice();
	}

	/** On the capture thread. */
	private void sendFrame(byte[] opus)
	{
		VoiceConnection current = connection;
		if (current != null && mode != VoiceMode.OFF)
		{
			current.sendFrame(opus);
		}
	}

	private float speakerVolume(int id)
	{
		float volume = Math.max(0, Math.min(100, config.volume())) / 100f;
		Integer kind = speakerKinds.get(id);
		// Clan and Friends voice are at full volume wherever the speaker is; only Nearby fades.
		if (kind != null && kind != VoiceProtocol.KIND_NEARBY)
		{
			return volume;
		}
		Player local = client.getLocalPlayer();
		WorldView view = client.getTopLevelWorldView();
		Player other = view == null ? null : view.players().byIndex(id);
		if (local == null || other == null)
		{
			return 0f;
		}
		WorldPoint a = local.getWorldLocation();
		WorldPoint b = other.getWorldLocation();
		if (a.getPlane() != b.getPlane())
		{
			return 0f;
		}
		int distance = Math.max(Math.abs(a.getX() - b.getX()), Math.abs(a.getY() - b.getY()));
		return VoiceProtocol.volume(distance) * volume;
	}

	private void stopVoice()
	{
		reconnectAt = 0;
		connecting = false;
		VoiceConnection current = connection;
		connection = null;
		if (current != null)
		{
			current.close();
		}
		if (audio != null)
		{
			audio.stop();
			audio = null;
		}
		speakerKinds.clear();
		ownIndex = -1;
	}

	/** Any thread: a line in the chatbox, as the browser's game messages. */
	private void say(String message)
	{
		clientThread.invoke(() -> client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", "Voice chat: " + message, null));
	}
}
