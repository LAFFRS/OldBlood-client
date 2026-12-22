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

import java.awt.Dimension;
import java.awt.Graphics2D;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.BufferProvider;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Perspective;
import net.runelite.client.plugins.gpu.particles.ParticleTracker718;
import net.runelite.client.plugins.gpu.particles.SoftwareParticles718;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * The 718 particles in plain mode (no GPU plugin, no HD: nothing has taken over drawing the scene). The same
 * simulation as the GPU plugin's (ParticleTracker718, stepped before each frame), drawn by
 * {@link SoftwareParticles718} straight into the game's pixel buffer once the scene is drawn, under the
 * interfaces. Runs only while both "718 particles" and "718 particles without GPU" are on.
 */
@Slf4j
class SoftwareParticleOverlay718 extends Overlay
{
	private final Client client;
	private final SoftwareParticles718 painter = new SoftwareParticles718();
	private final SoftwareParticles718.Camera camera = new SoftwareParticles718.Camera();
	private ParticleTracker718 tracker;
	private int count;
	private boolean enabled;
	/** Effects may be held since the last clear(). */
	private boolean tracking;

	SoftwareParticleOverlay718(Client client)
	{
		this.client = client;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		setPriority(PRIORITY_LOW); // first in its layer: over the scene, under the other overlays
	}

	/** Whether the scene is drawn by the client's own software renderer (no GPU plugin, no HD). */
	private boolean plainMode()
	{
		return client.getDrawCallbacks() == null;
	}

	/** Before each frame (client thread): steps the effects, or forgets them when off or not in plain mode. */
	void update(boolean on)
	{
		enabled = on && plainMode();
		if (!enabled || client.getGameState() != GameState.LOGGED_IN)
		{
			// off, a GPU renderer took over, or a new map moved the scene's origin
			clear();
			return;
		}
		if (tracker == null)
		{
			tracker = new ParticleTracker718(client);
		}
		try
		{
			tracking = true;
			count = tracker.update(System.currentTimeMillis());
		}
		catch (RuntimeException e)
		{
			// an effect must never break a frame: drop them all and carry on
			log.warn("718 particles (no GPU) failed, clearing them", e);
			clear();
		}
	}

	void clear()
	{
		if (tracker != null && tracking)
		{
			tracker.clear();
		}
		tracking = false;
		count = 0;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!enabled || count <= 0 || tracker == null || !plainMode())
		{
			return null;
		}
		BufferProvider buffer = client.getBufferProvider();
		if (buffer == null)
		{
			return null;
		}
		int pitch = client.getCameraPitch() & 0x3fff, yaw = client.getCameraYaw() & 0x3fff;
		camera.x = client.getCameraX();
		camera.y = client.getCameraY();
		camera.z = client.getCameraZ();
		camera.pitchSin = Perspective.SINE14[pitch] / 65536f;
		camera.pitchCos = Perspective.COSINE14[pitch] / 65536f;
		camera.yawSin = Perspective.SINE14[yaw] / 65536f;
		camera.yawCos = Perspective.COSINE14[yaw] / 65536f;
		camera.scale = client.getScale();
		camera.viewX = client.getViewportXOffset();
		camera.viewY = client.getViewportYOffset();
		camera.viewWidth = client.getViewportWidth();
		camera.viewHeight = client.getViewportHeight();
		try
		{
			painter.draw(tracker.scene().data, count, tracker.scene().textures, camera, buffer.getPixels(), buffer.getWidth());
		}
		catch (RuntimeException e)
		{
			log.warn("718 particles (no GPU) could not be drawn, clearing them", e);
			clear();
		}
		return null;
	}

	/** Particles drawn last frame (tests, the frame-rate check). */
	int drawn()
	{
		return painter.drawn();
	}
}
