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
package net.runelite.client.plugins.gpu.particles;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import net.runelite.client.plugins.gpu.particles.Particle718Data.EmitterType;
import net.runelite.client.plugins.gpu.particles.Particle718Data.GraphicEmitter;

/**
 * The 718-era particle effects of the graphics now playing (the desktop twin of the browser client's
 * client/render/particles/ParticleScene718.ts). Each frame the caller reports every playing graphic that has
 * particles, with its model as animated now and where it is drawn; this class starts effects for new
 * graphics, puts every emitter on the face it emits from, steps the simulation by whole 20 ms client cycles
 * and writes every live particle's position, size and colour for the GPU plugin to draw as camera-facing
 * quads.
 *
 * Following the animation: each emitter's three corners (from the cache, the model's resting pose) are
 * matched once to the nearest vertices of the graphic's un-animated model; every frame those vertices are
 * read from the animated model the client draws, and each corner keeps its resting offset from its vertex
 * (OSRS's model of a graphic is not always the 718 one: 820's has 687 points to 718's 482, so a corner can
 * sit 20 units from the nearest point). As the browser's ParticleScene718.ts.
 *
 * Output is in the GPU plugin's scene units: local coordinates (128 a tile), y down, plus the quad's half
 * size; then RGBA in 0..1. Eight floats a particle.
 */
public final class ParticleScene718
{
	/** 718 world units per OSRS unit (a tile is 512 in 718, 128 in OSRS). */
	public static final int UNITS_PER_OSRS = 4;
	public static final int MAX_PARTICLES = 8192;
	/** At most this many cycles are simulated in one frame (a paused client coming back does not replay minutes). */
	public static final int MAX_STEP_CYCLES = 25;
	/**
	 * An effect keeps emitting at least this many cycles (600 ms) after it starts, even when its graphic is
	 * gone sooner: OSRS's spell graphics are shorter than 718's. The browser client's MIN_EMIT_CYCLES.
	 */
	public static final int MIN_EMIT_CYCLES = 30;
	/** x, y, z, half size, r, g, b, a, texture layer. */
	public static final int FLOATS_PER_PARTICLE = 9;

	/*
	 * The subtle look (owner 2026-12-23: "toned down hugely", HD only). The simulation stays the 718 one; only what
	 * is written to data changes: one particle in SUBTLE_KEEP_EVERY (by spawn order, so a steady quarter of the
	 * emission), SUBTLE_SIZE of the size, SUBTLE_ALPHA of the opacity (and so of the glow), and each one fades out
	 * between SUBTLE_FADE_FROM and SUBTLE_FADE_TO of its life, so trails are shorter. The browser client uses the
	 * same numbers (ParticleScene718.ts).
	 */
	public static final int SUBTLE_KEEP_EVERY = 4;
	public static final double SUBTLE_SIZE = 0.7;
	public static final double SUBTLE_ALPHA = 0.5;
	public static final double SUBTLE_FADE_FROM = 0.4;
	public static final double SUBTLE_FADE_TO = 0.65;

	/** The subtle look's opacity factor for a particle (0: not drawn). */
	public static double subtleFactor(int seq, int life, int lifespan)
	{
		if (seq % SUBTLE_KEEP_EVERY != 0)
		{
			return 0;
		}
		double age = lifespan > 0 ? 1 - (double) life / lifespan : 0;
		double fade = Math.min(1, Math.max(0, (SUBTLE_FADE_TO - age) / (SUBTLE_FADE_TO - SUBTLE_FADE_FROM)));
		return SUBTLE_ALPHA * fade;
	}

	/** The subtle look (subtleFactor); off only in tests that check the 718 simulation itself. */
	public boolean subtle = true;

	/** A model's vertices (un-animated, or animated). */
	public static final class Vertices
	{
		public final int count;
		public final float[] x;
		public final float[] y;
		public final float[] z;

		public Vertices(int count, float[] x, float[] y, float[] z)
		{
			this.count = count;
			this.x = x;
			this.y = y;
			this.z = z;
		}
	}

	/** The graphic's un-animated model (its resting pose), or null if it cannot be had. */
	@FunctionalInterface
	public interface RestModelSource
	{
		Vertices rest(int spotId);
	}

	private static final class Match
	{
		final GraphicEmitter[] emitters;
		final int[][] vertices;
		/** Each corner's resting offset from its vertex: 9 per emitter. */
		final double[] offsets;

		Match(GraphicEmitter[] emitters, int[][] vertices, double[] offsets)
		{
			this.emitters = emitters;
			this.vertices = vertices;
			this.offsets = offsets;
		}
	}

	private static final class PlayingEmitter
	{
		final Emitter718 emitter;
		final int index;

		PlayingEmitter(Emitter718 emitter, int index)
		{
			this.emitter = emitter;
			this.index = index;
		}
	}

	private static final class Playing
	{
		final Object key;
		final int spotId;
		final int startCycle;
		final List<PlayingEmitter> emitters = new ArrayList<>();
		double lastCycle;
		/** The scene cycle it was first drawn on (MIN_EMIT_CYCLES). */
		final double firstCycle;
		/** A projectile's effect: it stops the moment the projectile is gone (no MIN_EMIT_CYCLES). */
		boolean brief;
		boolean ended;
		long seenFrame;

		Playing(Object key, int spotId, int startCycle, double lastCycle)
		{
			this.key = key;
			this.spotId = spotId;
			this.startCycle = startCycle;
			this.lastCycle = lastCycle;
			this.firstCycle = lastCycle;
		}
	}

	private final Particle718Data.Library library;
	private final RestModelSource restModels;
	private final DoubleSupplier random;
	private final Map<Integer, Match> matches = new HashMap<>();
	private final Map<Object, Playing> live = new IdentityHashMap<>();
	private final List<Playing> playing = new ArrayList<>();

	/** x, y, z, half size (scene units), r, g, b, a, layer in {@link #textures} per particle. */
	public final float[] data = new float[MAX_PARTICLES * FLOATS_PER_PARTICLE];
	/** The textures the particles draw, one layer each. */
	public final ParticleTextures718 textures = new ParticleTextures718();
	/** Particles written by the last {@link #finish()}. */
	private int count;
	private double cycle;
	private long frame;

	public ParticleScene718(Particle718Data.Library library, RestModelSource restModels, DoubleSupplier random)
	{
		this.library = library;
		this.restModels = restModels;
		this.random = random != null ? random : Math::random;
	}

	/** The index of the vertex nearest to (x, y, z). */
	public static int nearestVertex(Vertices model, double x, double y, double z)
	{
		int best = 0;
		double bestD = Double.POSITIVE_INFINITY;
		for (int i = 0; i < model.count; i++)
		{
			double dx = model.x[i] - x, dy = model.y[i] - y, dz = model.z[i] - z;
			double d = dx * dx + dy * dy + dz * dz;
			if (d < bestD)
			{
				bestD = d;
				best = i;
			}
		}
		return best;
	}

	/** The corners' resting offsets from their matched vertices (9 per emitter). */
	public static double[] cornerOffsets(Vertices model, GraphicEmitter[] emitters, int[][] vertices)
	{
		double[] out = new double[emitters.length * 9];
		for (int e = 0; e < emitters.length; e++)
		{
			for (int k = 0; k < 3; k++)
			{
				int[] c = emitters[e].tri[k];
				int v = vertices[e][k];
				int o = e * 9 + k * 3;
				out[o] = c[0] - model.x[v];
				out[o + 1] = c[1] - model.y[v];
				out[o + 2] = c[2] - model.z[v];
			}
		}
		return out;
	}

	/** Each emitter's three corners matched to the nearest vertices of {@code model} (the graphic's resting pose). */
	public static int[][] matchEmitterVertices(Vertices model, GraphicEmitter[] emitters)
	{
		int[][] out = new int[emitters.length][3];
		for (int e = 0; e < emitters.length; e++)
		{
			for (int k = 0; k < 3; k++)
			{
				int[] c = emitters[e].tri[k];
				out[e][k] = nearestVertex(model, c[0], c[1], c[2]);
			}
		}
		return out;
	}

	/** Whether the graphic has 718 particles (a cheap cached lookup; ask before fetching its model). */
	public boolean hasParticles(int spotId)
	{
		return library.graphic(spotId) != null;
	}

	/** Live particles written by the last {@link #finish()}. */
	public int count()
	{
		return count;
	}

	/** Effects still playing or dying out (tests). */
	public int effectCount()
	{
		return playing.size();
	}

	/** Forgets every effect and matched model (the option went off, or the world changed). */
	public void clear()
	{
		live.clear();
		playing.clear();
		matches.clear();
		count = 0;
	}

	/** Starts a frame at wall clock {@code nowMs}. */
	public void begin(double nowMs)
	{
		cycle = nowMs / 20;
		frame++;
	}

	private Match match(int spotId, Vertices animated)
	{
		Match m = matches.get(spotId);
		if (m != null)
		{
			return m;
		}
		GraphicEmitter[] emitters = library.graphic(spotId);
		if (emitters == null)
		{
			return null;
		}
		Vertices base = restModels != null ? restModels.rest(spotId) : null;
		if (base == null || base.count <= 0)
		{
			// No resting pose to be had: match against the frame now playing (close enough for most graphics).
			base = animated;
		}
		if (base == null || base.count <= 0)
		{
			return null;
		}
		int[][] vertices = matchEmitterVertices(base, emitters);
		m = new Match(emitters, vertices, cornerOffsets(base, emitters, vertices));
		matches.put(spotId, m);
		return m;
	}

	/**
	 * Reports a playing graphic this frame.
	 *
	 * @param key the same object every frame for the same graphic (the actor's spotanim, the graphics object)
	 * @param startCycle the client cycle it started at; a new start on the same key is a new effect
	 * @param animated the graphic's model as drawn now (model units, y down)
	 * @param x where it is drawn, scene units
	 * @param y the height it is drawn at (ground, y down), scene units
	 * @param z where it is drawn, scene units (local y)
	 * @param orientation the turn of what it is on, 0..2047
	 */
	public void track(Object key, int spotId, int startCycle, Vertices animated, double x, double y, double z, int orientation)
	{
		if (animated == null)
		{
			return;
		}
		Match m = match(spotId, animated);
		if (m == null)
		{
			return;
		}
		Playing play = live.get(key);
		if (play != null && (play.spotId != spotId || play.startCycle != startCycle))
		{
			play.ended = true;
			live.remove(key);
			play = null;
		}
		if (play == null)
		{
			play = new Playing(key, spotId, startCycle, cycle);
			for (int i = 0; i < m.emitters.length; i++)
			{
				EmitterType type = library.emitter(m.emitters[i].type);
				if (type != null)
				{
					play.emitters.add(new PlayingEmitter(new Emitter718(type, (int) Math.floor(cycle), library::effector, random), i));
				}
			}
			live.put(key, play);
			playing.add(play);
		}
		play.seenFrame = frame;

		double a = (orientation & 2047) * Math.PI * 2 / 2048;
		double sin = StrictMath.sin(a), cos = StrictMath.cos(a);
		for (PlayingEmitter pe : play.emitters)
		{
			int[] v = m.vertices[pe.index];
			double[] out = pe.emitter.corners;
			for (int k = 0; k < 3; k++)
			{
				int i = v[k];
				if (i >= animated.count)
				{
					return; // a different model than matched: leave the corners where they were
				}
				int o = pe.index * 9 + k * 3;
				double mx = animated.x[i] + m.offsets[o], my = animated.y[i] + m.offsets[o + 1], mz = animated.z[i] + m.offsets[o + 2];
				out[k * 3] = (x + mz * sin + mx * cos) * UNITS_PER_OSRS;
				out[k * 3 + 1] = (y + my) * UNITS_PER_OSRS;
				out[k * 3 + 2] = (z + mz * cos - mx * sin) * UNITS_PER_OSRS;
			}
		}
	}

	/**
	 * Reports an effect whose faces do not follow a model (a worn item's: corners in the player's model space,
	 * standing pose). A new {@code id} on the same key is a new effect.
	 *
	 * @param key the same object every frame for the same wearer
	 * @param id what is worn, as a number no graphic uses (the tracker passes -1 - item id)
	 * @param emitters the faces, model units, y down
	 */
	public void trackStatic(Object key, int id, GraphicEmitter[] emitters, double x, double y, double z, int orientation)
	{
		trackFaces(key, id, emitters, null, x, y, z, orientation, false);
	}

	/**
	 * As {@link #trackStatic}, with the faces moved: {@code posed} holds each emitter's three corners (9 numbers per
	 * emitter, model units, y down) where the wearer's animation has put them this frame, or is null for the faces
	 * as {@code emitters} has them. A {@code brief} effect (a projectile's) ends the moment it is not reported.
	 */
	public void trackFaces(Object key, int id, GraphicEmitter[] emitters, double[] posed, double x, double y, double z, int orientation, boolean brief)
	{
		Playing play = live.get(key);
		if (play != null && play.spotId != id)
		{
			play.ended = true;
			live.remove(key);
			play = null;
		}
		if (play == null)
		{
			play = new Playing(key, id, 0, cycle);
			for (int i = 0; i < emitters.length; i++)
			{
				EmitterType type = library.emitter(emitters[i].type);
				if (type != null)
				{
					play.emitters.add(new PlayingEmitter(new Emitter718(type, (int) Math.floor(cycle), library::effector, random), i));
				}
			}
			play.brief = brief;
			live.put(key, play);
			playing.add(play);
		}
		play.seenFrame = frame;
		double a = (orientation & 2047) * Math.PI * 2 / 2048;
		double sin = StrictMath.sin(a), cos = StrictMath.cos(a);
		for (PlayingEmitter pe : play.emitters)
		{
			int[][] tri = emitters[pe.index].tri;
			double[] out = pe.emitter.corners;
			for (int k = 0; k < 3; k++)
			{
				int o = pe.index * 9 + k * 3;
				boolean moved = posed != null && o + 2 < posed.length;
				double mx = moved ? posed[o] : tri[k][0], my = moved ? posed[o + 1] : tri[k][1], mz = moved ? posed[o + 2] : tri[k][2];
				out[k * 3] = (x + mz * sin + mx * cos) * UNITS_PER_OSRS;
				out[k * 3 + 1] = (y + my) * UNITS_PER_OSRS;
				out[k * 3 + 2] = (z + mz * cos - mx * sin) * UNITS_PER_OSRS;
			}
		}
	}

	/** The library (the tracker asks it for worn items). */
	public Particle718Data.Library library()
	{
		return library;
	}

	/** Ends effects not reported this frame, steps every effect to now and fills {@link #data}. Returns the count. */
	public int finish()
	{
		int n = 0;
		float[] out = data;
		for (int pi = 0; pi < playing.size(); pi++)
		{
			Playing play = playing.get(pi);
			if (!play.ended && play.seenFrame != frame && (play.brief || cycle - play.firstCycle >= MIN_EMIT_CYCLES))
			{
				play.ended = true;
				if (live.get(play.key) == play)
				{
					live.remove(play.key);
				}
			}
			int delta = (int) Math.floor(cycle - play.lastCycle);
			if (delta > 0)
			{
				play.lastCycle += delta;
			}
			int liveParticles = 0;
			for (PlayingEmitter pe : play.emitters)
			{
				Emitter718 emitter = pe.emitter;
				if (delta > 0)
				{
					emitter.step((int) Math.floor(cycle), Math.min(delta, MAX_STEP_CYCLES), !play.ended);
				}
				List<Particle718> ps = emitter.particles;
				int layer = ps.isEmpty() || library == null ? 0 : textures.layer(emitter.type.texture, library::texture);
				for (int i = 0, len = ps.size(); i < len && n < MAX_PARTICLES; i++)
				{
					Particle718 p = ps.get(i);
					if (!p.alive)
					{
						continue;
					}
					double tone = subtle ? subtleFactor(p.seq, p.life, p.lifespan) : 1;
					if (tone <= 0)
					{
						continue;
					}
					int o = n * FLOATS_PER_PARTICLE;
					out[o] = (float) (p.x / 4096 / UNITS_PER_OSRS);
					out[o + 1] = (float) (p.y / 4096 / UNITS_PER_OSRS);
					out[o + 2] = (float) (p.z / 4096 / UNITS_PER_OSRS);
					out[o + 3] = (float) (Math.max(1, p.size / 4096) * (subtle ? SUBTLE_SIZE : 1) / UNITS_PER_OSRS);
					out[o + 4] = ((p.colour >> 16) & 0xff) / 255f;
					out[o + 5] = ((p.colour >> 8) & 0xff) / 255f;
					out[o + 6] = (p.colour & 0xff) / 255f;
					out[o + 7] = (float) (((p.colour >>> 24) & 0xff) / 255.0 * tone);
					out[o + 8] = layer;
					n++;
				}
				liveParticles += ps.size();
			}
			if (play.ended && liveParticles == 0)
			{
				playing.remove(pi--);
			}
		}
		count = n;
		return n;
	}
}
