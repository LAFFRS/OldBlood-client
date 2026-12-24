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
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import lombok.extern.slf4j.Slf4j;

/**
 * The moving login screen: the browser game's scenes, each as a short run of JPEG pictures
 * (oldblood/art/login-*.frames: the number of pictures, then each one's length and bytes), played one
 * after the other and fading into the next. The pictures stay packed (a few MB, one scene at a time);
 * a low-priority thread unpacks them as they are needed, so the game thread only copies a finished
 * picture. Any trouble leaves {@link #paint} returning false, and the still picture is used.
 * {@link #stop} gives all of it back.
 */
@Slf4j
class OldBloodLoginMovie
{
	static final int FRAMES_PER_SECOND = 12;
	private static final long FRAME_NANOS = 1_000_000_000L / FRAMES_PER_SECOND;
	private static final long FADE_NANOS = 900_000_000L;
	/** Unpacking rests when nothing has been painted for this long (a minimised window). */
	private static final long IDLE_NANOS = 1_000_000_000L;
	/** How long one scene fades into the next: a second and a half, as in the browser. */
	static final int FADE_FRAMES = FRAMES_PER_SECOND * 3 / 2;
	private static final int MAX_FRAMES = 1000;
	private static final int MAX_FRAME_BYTES = 4 << 20;

	private final int width;
	private final int height;
	private final Shape uncovered;
	private final List<Supplier<InputStream>> clips;

	private Thread thread;
	private volatile BufferedImage current;
	private volatile long firstPaint;
	private volatile long lastPaint;
	private boolean failed;

	/** Where the game's own login box and music button show through: everything else is the picture. */
	OldBloodLoginMovie(int width, int height, Shape loginBox, Shape musicButton, List<Supplier<InputStream>> clips)
	{
		this.width = width;
		this.height = height;
		this.clips = clips;
		Area area = new Area(new Rectangle(0, 0, width, height));
		area.subtract(new Area(loginBox));
		area.subtract(new Area(musicButton));
		this.uncovered = area;
	}

	/** Starts it, if it is not running and has not failed before. */
	synchronized void start()
	{
		if (thread != null || failed)
		{
			return;
		}
		firstPaint = 0;
		lastPaint = System.nanoTime();
		thread = new Thread(this::run, "OldBlood login movie");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		thread.start();
	}

	/** Stops it and lets go of every picture. */
	synchronized void stop()
	{
		Thread running = thread;
		thread = null;
		current = null;
		if (running != null)
		{
			running.interrupt();
		}
	}

	synchronized boolean isRunning()
	{
		return thread != null;
	}

	/** Paints the newest picture with its left edge at x; false when there is none and the still picture is needed. */
	boolean paint(Graphics2D g, int x)
	{
		long now = System.nanoTime();
		lastPaint = now;
		BufferedImage frame = current;
		if (frame == null)
		{
			return false;
		}
		if (firstPaint == 0)
		{
			firstPaint = now;
		}
		// The game keeps this Graphics2D for every frame: leave it as it was.
		Shape clip = g.getClip();
		Composite composite = g.getComposite();
		g.translate(x, 0);
		g.clip(uncovered);
		long shown = now - firstPaint;
		if (shown < FADE_NANOS)
		{
			g.setComposite(AlphaComposite.SrcOver.derive(Math.max(0, shown / (float) FADE_NANOS)));
		}
		g.drawImage(frame, 0, 0, null);
		g.setComposite(composite);
		g.translate(-x, 0);
		g.setClip(clip);
		return shown >= FADE_NANOS;
	}

	private void run()
	{
		Thread me = Thread.currentThread();
		ImageReader reader = null;
		try
		{
			List<Supplier<InputStream>> scenes = new ArrayList<>(clips);
			Supplier<InputStream> scene = scenes.get(0);
			byte[][] packed = readFrames(scene.get());
			byte[][] nextPacked = null;
			Supplier<InputStream> nextScene = scene;
			reader = ImageIO.getImageReadersByFormatName("jpeg").next();
			// One being painted, one waiting, one being unpacked.
			BufferedImage[] finished = new BufferedImage[3];
			for (int i = 0; i < finished.length; i++)
			{
				finished[i] = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
			}
			BufferedImage raw = null;
			BufferedImage rawNext = null;
			long next = System.nanoTime();
			int frame = 0;
			for (int turn = 0; ; turn++)
			{
				BufferedImage target = finished[turn % finished.length];
				Graphics2D g = target.createGraphics();
				raw = unpack(reader, packed[frame], raw, width, height);
				g.drawImage(raw, 0, 0, null);
				int fading = frame - (packed.length - FADE_FRAMES);
				if (fading >= 0)
				{
					if (nextPacked == null)
					{
						// The scene after this one; with no other left, this one fades into its own start.
						nextScene = scenes.get((scenes.indexOf(scene) + 1) % scenes.size());
						nextPacked = nextScene == scene ? packed : readOrDrop(scenes, nextScene);
						if (nextPacked == null)
						{
							nextScene = scene;
							nextPacked = packed;
						}
					}
					rawNext = unpack(reader, nextPacked[fading], rawNext, width, height);
					g.setComposite(AlphaComposite.SrcOver.derive((fading + 1) / (FADE_FRAMES + 1f)));
					g.drawImage(rawNext, 0, 0, null);
					g.setComposite(AlphaComposite.SrcOver);
				}
				if (++frame == packed.length)
				{
					scene = nextScene;
					packed = nextPacked;
					nextPacked = null;
					frame = FADE_FRAMES;
				}
				g.dispose();
				synchronized (this)
				{
					if (thread != me)
					{
						return;
					}
					current = target;
				}
				next += FRAME_NANOS;
				long wait = next - System.nanoTime();
				if (wait > 0)
				{
					Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
				}
				else
				{
					next = System.nanoTime(); // a busy PC: slower, never a rush to catch up
				}
				while (System.nanoTime() - lastPaint > IDLE_NANOS)
				{
					Thread.sleep(200);
					next = System.nanoTime();
				}
			}
		}
		catch (InterruptedException e)
		{
			log.debug("the login movie was stopped");
		}
		catch (IOException | RuntimeException | OutOfMemoryError e)
		{
			synchronized (this)
			{
				if (thread != me)
				{
					return;
				}
				failed = true;
				thread = null;
				current = null;
			}
			log.warn("the login screen stays a still picture", e);
		}
		finally
		{
			if (reader != null)
			{
				reader.dispose();
			}
		}
	}

	/** A later scene that cannot be read is left out, and the rest go on. */
	private static byte[][] readOrDrop(List<Supplier<InputStream>> scenes, Supplier<InputStream> scene)
	{
		try
		{
			return readFrames(scene.get());
		}
		catch (IOException e)
		{
			log.warn("the login screen goes without one of its scenes", e);
			scenes.remove(scene);
			return null;
		}
	}

	static byte[][] readFrames(InputStream resource) throws IOException
	{
		if (resource == null)
		{
			throw new IOException("no login movie in this client");
		}
		try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(resource, 1 << 16)))
		{
			int count = in.readInt();
			if (count <= 2 * FADE_FRAMES || count > MAX_FRAMES)
			{
				throw new IOException("bad login movie: " + count + " pictures");
			}
			byte[][] packed = new byte[count][];
			for (int i = 0; i < count; i++)
			{
				int length = in.readInt();
				if (length < 1 || length > MAX_FRAME_BYTES)
				{
					throw new IOException("bad login movie: picture " + i + " of " + length + " bytes");
				}
				packed[i] = new byte[length];
				in.readFully(packed[i]);
			}
			return packed;
		}
	}

	/** Unpacks into the same picture each time, so the loop makes no garbage to speak of. */
	static BufferedImage unpack(ImageReader reader, byte[] jpeg, BufferedImage reuse, int width, int height) throws IOException
	{
		try (ImageInputStream in = new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg)))
		{
			reader.setInput(in, true, true);
			ImageReadParam param = reader.getDefaultReadParam();
			if (reuse != null)
			{
				param.setDestination(reuse);
			}
			BufferedImage image = reader.read(0, param);
			if (image.getWidth() != width || image.getHeight() != height)
			{
				throw new IOException("bad login movie: a " + image.getWidth() + "x" + image.getHeight() + " picture");
			}
			return image;
		}
	}
}
