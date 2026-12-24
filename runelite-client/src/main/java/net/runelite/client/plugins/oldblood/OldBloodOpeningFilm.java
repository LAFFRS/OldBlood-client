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

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import lombok.extern.slf4j.Slf4j;

/**
 * The film the client opens with, as in the browser: a dragon hurls its fire at the screen, and the
 * fire burns away from the middle outwards with the login screen behind it and a whispered welcome.
 * Pictures as in {@link OldBloodLoginMovie}, unpacked by a thread of their own; any trouble ends it.
 */
@Slf4j
class OldBloodOpeningFilm
{
	static final String RESOURCE = "opening-dragon.frames";
	private static final int FRAMES_PER_SECOND = 20;
	/** From here on the fire fills the screen and burns away, in seconds. */
	private static final double FULL = 3.55;
	private static final double BURN = 1.25;

	private final int width;
	private final int height;
	private final Function<String, InputStream> resources;
	/** 0 silent to 1. */
	private final Supplier<Double> volume;
	/** Told once, when its first picture is on screen. */
	private final Runnable shown;

	private Thread thread;
	private volatile BufferedImage current;
	private volatile long startedAt;
	private volatile boolean playing;
	private BufferedImage burning;
	private volatile Clip roar;
	private volatile Clip welcome;

	OldBloodOpeningFilm(int width, int height, Function<String, InputStream> resources, Supplier<Double> volume, Runnable shown)
	{
		this.width = width;
		this.height = height;
		this.resources = resources;
		this.volume = volume;
		this.shown = shown;
	}

	/** Whether a start on this day is to open with the film: only the day's first one. */
	static boolean isDue(LocalDate today, String lastDay)
	{
		return !today.toString().equals(lastDay);
	}

	synchronized void start()
	{
		if (thread != null)
		{
			return;
		}
		playing = true;
		thread = new Thread(this::run, "OldBlood opening film");
		thread.setDaemon(true);
		thread.start();
	}

	/** Ends it at once, sound and all, and lets go of its pictures. */
	synchronized void stop()
	{
		playing = false;
		current = null;
		burning = null;
		if (thread != null)
		{
			thread.interrupt();
		}
		close(roar);
		close(welcome);
		roar = welcome = null;
	}

	/** It covers the login screen: a key or click is meant for it, to end it. */
	boolean isCovering()
	{
		return playing && (startedAt == 0 || seconds() < FULL);
	}

	boolean isPlaying()
	{
		return playing;
	}

	private double seconds()
	{
		return (System.nanoTime() - startedAt) / 1e9;
	}

	/** Paints it over the whole canvas. */
	void paint(Graphics2D g, int canvasWidth, int canvasHeight)
	{
		if (!playing)
		{
			return;
		}
		BufferedImage picture = current;
		double burn = startedAt == 0 ? 0 : (seconds() - FULL) / BURN;
		if (burn >= 1)
		{
			playing = false; // the whisper goes on, and the thread clears up after it
			return;
		}
		Color color = g.getColor();
		if (picture == null)
		{
			g.setColor(Color.BLACK);
			g.fillRect(0, 0, canvasWidth, canvasHeight);
			g.setColor(color);
			return;
		}
		if (burn > 0)
		{
			picture = burnt(picture, burn);
		}
		double scale = Math.max(canvasWidth / (double) width, canvasHeight / (double) height);
		int w = (int) Math.ceil(width * scale);
		int h = (int) Math.ceil(height * scale);
		g.drawImage(picture, (canvasWidth - w) / 2, (canvasHeight - h) / 2, w, h, null);
	}

	/** The picture with a glowing hole in the middle, growing until nothing is left. */
	private BufferedImage burnt(BufferedImage picture, double burn)
	{
		BufferedImage out = burning;
		if (out == null)
		{
			out = burning = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		}
		float reach = (float) Math.hypot(width / 2.0, height / 2.0) * 1.6f;
		float hole = (float) Math.min(0.85, Math.max(0.02, burn * burn * 0.80));
		Graphics2D g = out.createGraphics();
		g.setComposite(AlphaComposite.Src);
		g.drawImage(picture, 0, 0, null);
		g.setComposite(AlphaComposite.SrcOver);
		g.setPaint(new RadialGradientPaint(width / 2f, height / 2f, reach, new float[]{0, hole, hole + 0.05f, hole + 0.14f},
			new Color[]{new Color(255, 205, 110, 230), new Color(255, 205, 110, 230), new Color(255, 95, 15, 150), new Color(255, 95, 15, 0)}));
		g.fillRect(0, 0, width, height);
		g.setComposite(AlphaComposite.DstOut);
		g.setPaint(new RadialGradientPaint(width / 2f, height / 2f, reach, new float[]{0, Math.max(0.01f, hole - 0.04f), hole + 0.02f},
			new Color[]{Color.BLACK, Color.BLACK, new Color(0, 0, 0, 0)}));
		g.fillRect(0, 0, width, height);
		g.dispose();
		return out;
	}

	private void run()
	{
		ImageReader reader = null;
		try
		{
			byte[][] packed = OldBloodLoginMovie.readFrames(resources.apply(RESOURCE));
			reader = ImageIO.getImageReadersByFormatName("jpeg").next();
			double loud = volume.get();
			synchronized (this)
			{
				if (!playing)
				{
					return;
				}
				roar = loud > 0 ? open("opening-dragon.wav", loud * 0.8) : null;
				welcome = loud > 0 ? open("opening-welcome.wav", loud * 0.75) : null;
			}
			// One being painted, one waiting, one being unpacked.
			BufferedImage[] pictures = new BufferedImage[3];
			boolean whispered = false;
			for (int turn = 0, last = -1; playing; )
			{
				int frame = startedAt == 0 ? 0 : Math.min(packed.length - 1, (int) (seconds() * FRAMES_PER_SECOND));
				if (frame != last)
				{
					int slot = turn++ % pictures.length;
					pictures[slot] = OldBloodLoginMovie.unpack(reader, packed[frame], pictures[slot], width, height);
					synchronized (this)
					{
						if (!playing)
						{
							break;
						}
						current = pictures[slot];
					}
				}
				if (last < 0)
				{
					startedAt = System.nanoTime();
					shown.run();
					play(roar);
				}
				last = frame;
				if (!whispered && seconds() >= FULL)
				{
					whispered = true;
					play(welcome);
				}
				Thread.sleep(8);
			}
			current = null;
			for (Clip voice = welcome; voice != null && voice.isRunning(); )
			{
				Thread.sleep(100);
			}
		}
		catch (InterruptedException e)
		{
			log.debug("the opening film was ended early");
		}
		catch (IOException | RuntimeException | OutOfMemoryError e)
		{
			log.warn("the client opens without its film", e);
		}
		finally
		{
			if (reader != null)
			{
				reader.dispose();
			}
			stop();
		}
	}

	/** Null when this PC cannot play it: the film is then silent. */
	private Clip open(String name, double gain)
	{
		try (AudioInputStream in = AudioSystem.getAudioInputStream(new BufferedInputStream(resources.apply(name))))
		{
			Clip clip = AudioSystem.getClip();
			clip.open(in);
			if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN))
			{
				((FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN)).setValue((float) (20 * Math.log10(Math.max(0.001, gain))));
			}
			return clip;
		}
		catch (Exception e)
		{
			log.debug("no sound for the opening film", e);
			return null;
		}
	}

	private static void play(Clip clip)
	{
		if (clip != null)
		{
			clip.start();
		}
	}

	private static void close(Clip clip)
	{
		if (clip != null)
		{
			clip.close();
		}
	}
}
