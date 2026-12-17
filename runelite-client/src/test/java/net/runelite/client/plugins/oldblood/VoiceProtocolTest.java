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
import io.github.jaredmdobson.concentus.OpusApplication;
import io.github.jaredmdobson.concentus.OpusDecoder;
import io.github.jaredmdobson.concentus.OpusEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class VoiceProtocolTest
{
	@Test
	public void decodesTheServerFrameHeader()
	{
		VoiceProtocol.Frame frame = VoiceProtocol.decodeFrame(new byte[]{1, 2, 3, 9, 8});
		assertEquals(VoiceProtocol.KIND_CLAN, frame.getKind());
		assertEquals(515, frame.getSpeaker());
		assertArrayEquals(new byte[]{9, 8}, frame.getOpus());
		assertEquals(2047, VoiceProtocol.decodeFrame(new byte[]{0, 7, (byte) 0xff, 1}).getSpeaker());
		assertNull(VoiceProtocol.decodeFrame(new byte[]{0, 0, 1}));
		assertNull(VoiceProtocol.decodeFrame(null));
	}

	@Test
	public void readsOnlyWellFormedKeyMessages()
	{
		assertEquals("Ab_9-xyzAb_9-xyzAb_9-xyz", VoiceProtocol.keyFromMessage("[voice-key] Ab_9-xyzAb_9-xyzAb_9-xyz"));
		assertNull(VoiceProtocol.keyFromMessage("Welcome to OldBlood."));
		assertNull(VoiceProtocol.keyFromMessage("[voice-key] <col=ff0000>nope</col>"));
		assertNull(VoiceProtocol.keyFromMessage("[voice-key] "));
		assertNull(VoiceProtocol.keyFromMessage(null));
	}

	@Test
	public void buildsTheSocketUrlAndMessages()
	{
		assertEquals("ws://example.test:43705/voice", VoiceProtocol.socketUrl("http://example.test:43705"));
		assertEquals("wss://example.test/voice", VoiceProtocol.socketUrl("https://example.test/"));
		assertNull(VoiceProtocol.socketUrl("ftp://example.test"));
		JsonObject auth = VoiceProtocol.parseText(VoiceProtocol.authMessage("k"));
		assertEquals("auth", auth.get("type").getAsString());
		assertEquals("k", auth.get("key").getAsString());
		JsonObject mode = VoiceProtocol.parseText(VoiceProtocol.modeMessage(VoiceMode.CLAN, true));
		assertEquals("clan", mode.get("mode").getAsString());
		assertTrue(mode.get("mic").getAsBoolean());
		assertNull(VoiceProtocol.parseText("{not json"));
		assertTrue(VoiceProtocol.isFinalClose(4003));
		assertFalse(VoiceProtocol.isFinalClose(1006));
	}

	@Test
	public void modesCycleAndVolumeFadesLikeTheBrowser()
	{
		assertEquals(VoiceMode.NEARBY, VoiceMode.OFF.next());
		assertEquals(VoiceMode.CLAN, VoiceMode.NEARBY.next());
		assertEquals(VoiceMode.FRIENDS, VoiceMode.CLAN.next());
		assertEquals(VoiceMode.OFF, VoiceMode.FRIENDS.next());
		assertEquals("friends", VoiceMode.FRIENDS.getWire());
		assertEquals(1f, VoiceProtocol.volume(1), 0f);
		assertEquals(0f, VoiceProtocol.volume(15), 0f);
		assertTrue(VoiceProtocol.volume(5) > VoiceProtocol.volume(10));
	}

	@Test
	public void opusFramesRoundTripAtTheVoiceSettings() throws Exception
	{
		OpusEncoder encoder = new OpusEncoder(VoiceProtocol.SAMPLE_RATE, 1, OpusApplication.OPUS_APPLICATION_VOIP);
		encoder.setBitrate(VoiceProtocol.BITRATE);
		OpusDecoder decoder = new OpusDecoder(VoiceProtocol.SAMPLE_RATE, 1);
		short[] tone = new short[VoiceProtocol.FRAME_SAMPLES];
		byte[] packet = new byte[1275];
		short[] out = new short[VoiceProtocol.FRAME_SAMPLES];
		double energy = 0;
		int totalBytes = 0;
		for (int frame = 0; frame < 50; frame++)
		{
			for (int i = 0; i < tone.length; i++)
			{
				int t = frame * tone.length + i;
				tone[i] = (short) (8000 * Math.sin(2 * Math.PI * 440 * t / VoiceProtocol.SAMPLE_RATE));
			}
			int length = encoder.encode(tone, 0, tone.length, packet, 0, packet.length);
			totalBytes += length;
			assertEquals(VoiceProtocol.FRAME_SAMPLES, decoder.decode(packet, 0, length, out, 0, out.length, false));
			if (frame > 5)
			{
				for (short sample : out)
				{
					energy += sample * (double) sample;
				}
			}
		}
		assertTrue("a second of 24 kbps voice is about 3 KB", totalBytes > 1000 && totalBytes < 6000);
		assertTrue("the tone survives the codec", Math.sqrt(energy / (44 * VoiceProtocol.FRAME_SAMPLES)) > 2000);
	}

	@Test
	public void theMixerWaitsForAFewFramesAndAppliesEachSpeakersVolume() throws Exception
	{
		List<String> errors = new ArrayList<>();
		List<byte[]> sent = new ArrayList<>();
		VoiceAudio audio = new VoiceAudio(sent::add, () -> null, errors::add);
		OpusEncoder encoder = new OpusEncoder(VoiceProtocol.SAMPLE_RATE, 1, OpusApplication.OPUS_APPLICATION_VOIP);
		short[] tone = new short[VoiceProtocol.FRAME_SAMPLES];
		for (int i = 0; i < tone.length; i++)
		{
			tone[i] = (short) (8000 * Math.sin(2 * Math.PI * 440 * i / VoiceProtocol.SAMPLE_RATE));
		}
		byte[] packet = new byte[1275];
		int[] mixed = new int[VoiceProtocol.FRAME_SAMPLES];
		for (int frame = 0; frame < 2; frame++)
		{
			int length = encoder.encode(tone, 0, tone.length, packet, 0, packet.length);
			audio.play(7, Arrays.copyOf(packet, length), 1f);
		}
		assertFalse("two frames are not enough to start", audio.mix(mixed));
		assertTrue(audio.isSpeaking(7));
		int length = encoder.encode(tone, 0, tone.length, packet, 0, packet.length);
		audio.play(7, Arrays.copyOf(packet, length), 1f);
		audio.setGain(7, 0f);
		assertTrue(audio.mix(mixed));
		for (int sample : mixed)
		{
			assertEquals("a speaker out of range is silent", 0, sample);
		}
		audio.play(7, new byte[]{(byte) 0xff, 1, 2}, 1f);
		assertTrue("bad frames are skipped quietly", errors.isEmpty());
	}
}
