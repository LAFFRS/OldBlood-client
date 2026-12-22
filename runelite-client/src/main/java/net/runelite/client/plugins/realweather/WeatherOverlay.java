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
package net.runelite.client.plugins.realweather;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.util.Random;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Real Weather without the GPU plugin (with 117 HD, or no GPU): rain streaks, snow and hail falling over the
 * game view, storm shade and lightning, drawn flat on the screen. With the GPU plugin on this draws nothing:
 * the GPU plugin draws the weather in the world itself. Under 117 HD the night is HD's own: only cloud and
 * storm shade are drawn here.
 */
class WeatherOverlay extends Overlay
{
	private static final int MAX_DROPS = 900;

	private final Client client;
	private final Random random = new Random();
	private final double[] x = new double[MAX_DROPS], y = new double[MAX_DROPS], speed = new double[MAX_DROPS],
		seed = new double[MAX_DROPS];
	private long last;

	@Inject
	WeatherOverlay(Client client)
	{
		this.client = client;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		for (int i = 0; i < MAX_DROPS; i++)
		{
			x[i] = random.nextDouble();
			y[i] = random.nextDouble();
			seed[i] = random.nextDouble();
			speed[i] = 0.8 + seed[i] * 0.6;
		}
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		long now = System.currentTimeMillis();
		double dt = last == 0 ? 0 : Math.min(0.1, (now - last) / 1000.0);
		last = now;
		WeatherFrame frame = WeatherState.frame();
		if (frame == null || !frame.surface || WeatherState.gpuDrawing(now))
		{
			return null;
		}
		int vx = client.getViewportXOffset(), vy = client.getViewportYOffset();
		int w = client.getViewportWidth(), h = client.getViewportHeight();
		if (w <= 0 || h <= 0)
		{
			return null;
		}
		Composite composite = g.getComposite();
		Stroke stroke = g.getStroke();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

		// cloud and storm shade (the light's darkest channel past night: night stays HD's or the game's)
		double shade = Math.min(frame.shadeR, Math.min(frame.shadeG, frame.shadeB));
		float dark = (float) Math.max(0, Math.min(0.45, (1 - shade) * 0.6));
		if (dark > 0.01)
		{
			g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, dark));
			g.setColor(new Color(20, 26, 36));
			g.fillRect(vx, vy, w, h);
		}
		if (frame.flash > 0.01)
		{
			g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(0.4, frame.flash * 0.3)));
			g.setColor(new Color(235, 242, 255));
			g.fillRect(vx, vy, w, h);
		}

		int[] budget = WeatherParticles.budget(frame, WeatherState.quality());
		int rain = Math.min(MAX_DROPS, budget[0] / 2);
		int snow = Math.min(MAX_DROPS - rain, budget[1] / 2);
		int hail = Math.min(MAX_DROPS - rain - snow, budget[2] / 2);
		// the wind across the screen: its east-west part turned by the camera
		double yaw = client.getCameraYawTarget() * Math.PI * 2 / 2048;
		double across = frame.windX * Math.cos(yaw) - frame.windY * Math.sin(yaw);
		double drift = across * frame.windSpeed * 0.012;
		g.setStroke(new BasicStroke(1.3f));
		Color rainColor = new Color(170, 195, 225);
		for (int i = 0; i < rain + snow + hail; i++)
		{
			boolean isSnow = i >= rain && i < rain + snow;
			boolean isHail = i >= rain + snow;
			double fall = isSnow ? 0.10 * speed[i] : isHail ? 1.9 * speed[i] : 1.4 * speed[i];
			double side = isSnow ? drift * 0.6 + Math.sin(seed[i] * 40 + now * 0.002) * 0.01 : drift;
			y[i] += fall * dt;
			x[i] += side * dt;
			if (y[i] > 1)
			{
				y[i] -= 1;
				x[i] = random.nextDouble();
			}
			x[i] -= Math.floor(x[i]);
			int px = vx + (int) (x[i] * w), py = vy + (int) (y[i] * h);
			float alpha = (float) (0.35 + seed[i] * 0.35);
			g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
			if (isSnow)
			{
				int s = 2 + (int) (seed[i] * 3);
				g.setColor(Color.WHITE);
				g.fillOval(px, py, s, s);
			}
			else if (isHail)
			{
				g.setColor(new Color(235, 245, 255));
				g.fillOval(px, py, 3, 3);
			}
			else
			{
				g.setColor(rainColor);
				int len = 10 + (int) (seed[i] * 8);
				g.drawLine(px, py, px - (int) Math.round(side / fall * len), py - len);
			}
		}
		g.setComposite(composite);
		g.setStroke(stroke);
		return null;
	}
}
