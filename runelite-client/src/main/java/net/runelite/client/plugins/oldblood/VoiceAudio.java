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

import io.github.jaredmdobson.concentus.OpusApplication;
import io.github.jaredmdobson.concentus.OpusDecoder;
import io.github.jaredmdobson.concentus.OpusEncoder;
import io.github.jaredmdobson.concentus.OpusException;
import io.github.jaredmdobson.concentus.OpusSignal;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import lombok.extern.slf4j.Slf4j;

/**
 * Voice audio on the desktop: the microphone (javax.sound) through a Concentus Opus encoder, and
 * each speaker's Opus frames through their own decoder into a small jitter buffer, mixed with
 * their volume into one output line. Two threads: capture and playback; frames arrive on the
 * socket's thread.
 */
@Slf4j
class VoiceAudio
{
	static final AudioFormat FORMAT = new AudioFormat(VoiceProtocol.SAMPLE_RATE, 16, 1, true, false);
	private static final int FRAME_BYTES = VoiceProtocol.FRAME_SAMPLES * 2;
	/** Microphone level (RMS, 0..1) that opens the voice gate, and how long it stays open after. */
	private static final double GATE_LEVEL = 0.012;
	private static final long GATE_HOLD_MS = 400;
	/** Frames a speaker queues before playing (60 ms), to ride out uneven arrival. */
	private static final int PRIME_FRAMES = 3;
	/** A speaker further behind than this (a burst after a stall) loses the oldest frames. */
	private static final int MAX_QUEUED_FRAMES = 15;
	private static final long SPEAKING_MS = 300;
	private static final long IDLE_SPEAKER_MS = 10_000;

	private static final class Speaker
	{
		final OpusDecoder decoder;
		final ArrayDeque<short[]> queue = new ArrayDeque<>();
		volatile float gain;
		volatile long lastFrameAt;
		boolean primed;

		Speaker(float gain) throws OpusException
		{
			decoder = new OpusDecoder(VoiceProtocol.SAMPLE_RATE, 1);
			this.gain = gain;
		}
	}

	private final Map<Integer, Speaker> speakers = new ConcurrentHashMap<>();
	private final Consumer<byte[]> sendFrame;
	/** Push to talk: null talks on voice level, otherwise talk while it gives true. */
	private final Supplier<Boolean> pushToTalk;
	private final Consumer<String> onError;
	private volatile boolean running = true;
	private volatile boolean microphoneOn;
	private volatile boolean transmitting;
	private Thread playback;
	/** The capture thread; a thread that is no longer this one stops (the microphone was switched off). */
	private volatile Thread capture;

	VoiceAudio(Consumer<byte[]> sendFrame, Supplier<Boolean> pushToTalk, Consumer<String> onError)
	{
		this.sendFrame = sendFrame;
		this.pushToTalk = pushToTalk;
		this.onError = onError;
	}

	void start()
	{
		playback = new Thread(this::playbackLoop, "OldBlood voice playback");
		playback.setDaemon(true);
		playback.start();
	}

	/** Opens the microphone; false (after telling the player) when there is none to open. */
	synchronized boolean startMicrophone()
	{
		if (microphoneOn)
		{
			return true;
		}
		TargetDataLine line;
		try
		{
			line = AudioSystem.getTargetDataLine(FORMAT);
			line.open(FORMAT, FRAME_BYTES * 4);
		}
		catch (LineUnavailableException | IllegalArgumentException | SecurityException e)
		{
			log.debug("no microphone", e);
			onError.accept("no microphone could be opened; you are listening only.");
			return false;
		}
		microphoneOn = true;
		Thread thread = new Thread(() -> captureLoop(line), "OldBlood voice capture");
		thread.setDaemon(true);
		capture = thread;
		thread.start();
		return true;
	}

	synchronized void stopMicrophone()
	{
		microphoneOn = false;
		transmitting = false;
		capture = null;
	}

	boolean isMicrophoneOn()
	{
		return microphoneOn;
	}

	/** Whether the last microphone frame was sent: the player's own speaker icon. */
	boolean isTransmitting()
	{
		return transmitting;
	}

	void stop()
	{
		running = false;
		stopMicrophone();
		if (playback != null)
		{
			playback.interrupt();
		}
		speakers.clear();
	}

	private void captureLoop(TargetDataLine opened)
	{
		try (TargetDataLine line = opened)
		{
			OpusEncoder encoder = new OpusEncoder(VoiceProtocol.SAMPLE_RATE, 1, OpusApplication.OPUS_APPLICATION_VOIP);
			encoder.setBitrate(VoiceProtocol.BITRATE);
			encoder.setSignalType(OpusSignal.OPUS_SIGNAL_VOICE);
			// Concentus is pure Java: a middling complexity keeps one speaker well under a core.
			encoder.setComplexity(5);
			byte[] bytes = new byte[FRAME_BYTES];
			short[] pcm = new short[VoiceProtocol.FRAME_SAMPLES];
			byte[] packet = new byte[1275];
			long gateOpenUntil = 0;
			line.start();
			while (running && capture == Thread.currentThread())
			{
				int read = 0;
				while (read < FRAME_BYTES && capture == Thread.currentThread())
				{
					read += line.read(bytes, read, FRAME_BYTES - read);
				}
				if (read < FRAME_BYTES)
				{
					break;
				}
				double power = 0;
				for (int i = 0; i < pcm.length; i++)
				{
					pcm[i] = (short) (bytes[2 * i] & 0xff | bytes[2 * i + 1] << 8);
					double sample = pcm[i] / 32768.0;
					power += sample * sample;
				}
				Boolean held = pushToTalk.get();
				boolean talking;
				if (held != null)
				{
					talking = held;
				}
				else
				{
					long now = System.currentTimeMillis();
					if (Math.sqrt(power / pcm.length) > GATE_LEVEL)
					{
						gateOpenUntil = now + GATE_HOLD_MS;
					}
					talking = now < gateOpenUntil;
				}
				transmitting = talking;
				if (talking)
				{
					int length = encoder.encode(pcm, 0, pcm.length, packet, 0, packet.length);
					sendFrame.accept(Arrays.copyOf(packet, length));
				}
			}
		}
		catch (OpusException | RuntimeException e)
		{
			log.warn("voice capture stopped", e);
			onError.accept("the microphone stopped; you are listening only.");
		}
		finally
		{
			if (capture == Thread.currentThread())
			{
				// Stopped by an error, not switched off: the player is listening only now.
				capture = null;
				microphoneOn = false;
				transmitting = false;
			}
		}
	}

	/** One Opus frame from `speaker`, decoded now and queued for the mixer. */
	void play(int speaker, byte[] opus, float gain)
	{
		Speaker state = speakers.get(speaker);
		try
		{
			if (state == null)
			{
				state = new Speaker(gain);
				speakers.put(speaker, state);
			}
			short[] pcm = new short[VoiceProtocol.FRAME_SAMPLES];
			int samples = state.decoder.decode(opus, 0, opus.length, pcm, 0, pcm.length, false);
			if (samples <= 0)
			{
				return;
			}
			state.lastFrameAt = System.currentTimeMillis();
			synchronized (state.queue)
			{
				state.queue.addLast(samples == pcm.length ? pcm : Arrays.copyOf(pcm, samples));
				while (state.queue.size() > MAX_QUEUED_FRAMES)
				{
					state.queue.removeFirst();
				}
			}
		}
		catch (OpusException | RuntimeException e)
		{
			// A frame that won't decode is skipped; the next one carries on.
			log.debug("bad voice frame from {}", speaker, e);
		}
	}

	void setGain(int speaker, float gain)
	{
		Speaker state = speakers.get(speaker);
		if (state != null)
		{
			state.gain = gain;
		}
	}

	Iterable<Integer> speakerIds()
	{
		return speakers.keySet();
	}

	boolean isSpeaking(int speaker)
	{
		Speaker state = speakers.get(speaker);
		return state != null && System.currentTimeMillis() - state.lastFrameAt < SPEAKING_MS;
	}

	/** Frees decoders of players who stopped talking a while ago. */
	void pruneSpeakers()
	{
		long now = System.currentTimeMillis();
		speakers.values().removeIf(state -> now - state.lastFrameAt > IDLE_SPEAKER_MS);
	}

	/** Mixes one 20 ms frame of every speaker into `out`; false when nobody is playing. */
	boolean mix(int[] out)
	{
		Arrays.fill(out, 0);
		boolean any = false;
		for (Speaker state : speakers.values())
		{
			short[] frame;
			synchronized (state.queue)
			{
				if (!state.primed && state.queue.size() >= PRIME_FRAMES)
				{
					state.primed = true;
				}
				frame = state.primed ? state.queue.pollFirst() : null;
				if (frame == null)
				{
					// Ran dry: wait for a few frames again rather than stutter frame by frame.
					state.primed = false;
				}
			}
			if (frame == null)
			{
				continue;
			}
			any = true;
			float gain = state.gain;
			for (int i = 0; i < frame.length; i++)
			{
				out[i] += Math.round(frame[i] * gain);
			}
		}
		return any;
	}

	private void playbackLoop()
	{
		SourceDataLine opened;
		try
		{
			opened = AudioSystem.getSourceDataLine(FORMAT);
			opened.open(FORMAT, FRAME_BYTES * 4);
		}
		catch (LineUnavailableException | IllegalArgumentException | SecurityException e)
		{
			log.warn("no voice output", e);
			onError.accept("no sound output could be opened.");
			return;
		}
		int[] mixed = new int[VoiceProtocol.FRAME_SAMPLES];
		byte[] bytes = new byte[FRAME_BYTES];
		try (SourceDataLine line = opened)
		{
			line.start();
			while (running && !Thread.currentThread().isInterrupted())
			{
				mix(mixed);
				for (int i = 0; i < mixed.length; i++)
				{
					int sample = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, mixed[i]));
					bytes[2 * i] = (byte) sample;
					bytes[2 * i + 1] = (byte) (sample >> 8);
				}
				// Blocks until the line has room: this paces the mixer at real time.
				line.write(bytes, 0, bytes.length);
			}
		}
	}
}
