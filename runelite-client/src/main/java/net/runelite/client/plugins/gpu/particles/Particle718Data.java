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

import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

/**
 * The 718-era particle data in OldBlood's cache (written by the server repo's
 * tools/oldblood/particles/build_particles_718.cjs): config index 2, groups 718 (emitter types, the 718
 * cache's own bytes), 719 (effectors, ditto), 720 (the emitters each graphic carries, file = graphic id) and
 * 721 (the emitters a worn item carries, file = item id).
 * The browser client reads the same groups (client/render/particles/Particle718Data.ts); keep the two
 * decoders alike.
 */
@Slf4j
public final class Particle718Data
{
	public static final int PARTICLE_CONFIG_INDEX = 2;
	public static final int GROUP_EMITTERS = 718;
	public static final int GROUP_EFFECTORS = 719;
	public static final int GROUP_GRAPHICS = 720;
	public static final int GROUP_WORN = 721;
	public static final int GROUP_TEXTURES = 722;
	public static final int GRAPHIC_FORMAT = 1;
	/** Particle texture format byte (tools/oldblood/particles/lib718.cjs encodeTexture). */
	public static final int TEXTURE_FORMAT = 1;

	private Particle718Data()
	{
	}

	/** An emitter type (rev 718-727 ParticleProducerDefinition). */
	public static final class EmitterType
	{
		public final int id;
		public int[] angleH = {0, 0};
		public int[] angleV = {0, 0};
		public int[] speed = {0, 0};
		public int[] drag = {0, 0};
		public int[] size = {0, 0};
		/** ARGB, as unsigned 32-bit values kept in ints. */
		public int[] colour = {0, 0};
		public int[] life = {0, 0};
		public int[] rate = {0, 0};
		public int[] localEffectors;
		public int[] globalEffectors;
		public int floorKill = -2;
		public int ceilKill = -2;
		public int prewarm;
		public int texture = -1;
		/** Emission on/off cycle (opcode 16), or null for always on. */
		public Cycle cycle;
		public int lowDetail = -1;
		public int fadeColour;
		public int minSetting;
		public int colourFade = 100;
		public int alphaFade = 100;
		public int endSpeed = -1;
		public int speedChange = 100;
		public boolean uniformColour = true;
		public int[] spawnEffectors;
		public int endSize = -1;
		public int sizeChange = 100;
		public boolean textureAlways;

		/** Values the simulation works out once per type (Emitter718.derive). */
		Emitter718.Derived derived;

		public EmitterType(int id)
		{
			this.id = id;
		}
	}

	public static final class Cycle
	{
		public final boolean activeFirst;
		public final int switchAt;
		public final int length;
		public final boolean periodic;

		public Cycle(boolean activeFirst, int switchAt, int length, boolean periodic)
		{
			this.activeFirst = activeFirst;
			this.switchAt = switchAt;
			this.length = length;
			this.periodic = periodic;
		}
	}

	/** An effector, a push or pull on particles (rev 718-727 ParticleArchive1Def). */
	public static final class Effector
	{
		public final int id;
		public int kind;
		public int[] force = {0, 0, 0};
		public int falloff;
		public int strength;
		public int scope;
		public boolean moveDirect;
		public boolean radial;

		public Effector(int id)
		{
			this.id = id;
		}
	}

	/** One emitter on a graphic: its type and the corners of the face it emits from (model units, rest pose). */
	public static final class GraphicEmitter
	{
		public final int type;
		/** [corner][x, y, z]. */
		public final int[][] tri;

		public GraphicEmitter(int type, int[][] tri)
		{
			this.type = type;
			this.tri = tri;
		}
	}

	private static final class In
	{
		private final byte[] b;
		private int p;

		In(byte[] b)
		{
			this.b = b;
		}

		private void need(int n)
		{
			if (p + n > b.length)
			{
				throw new IllegalArgumentException("read past the end (" + b.length + " bytes)");
			}
		}

		int u8()
		{
			need(1);
			return b[p++] & 0xff;
		}

		int i8()
		{
			need(1);
			return b[p++];
		}

		int u16()
		{
			need(2);
			int v = ((b[p] & 0xff) << 8) | (b[p + 1] & 0xff);
			p += 2;
			return v;
		}

		int i16()
		{
			return (short) u16();
		}

		int i32()
		{
			need(4);
			int v = ((b[p] & 0xff) << 24) | ((b[p + 1] & 0xff) << 16) | ((b[p + 2] & 0xff) << 8) | (b[p + 3] & 0xff);
			p += 4;
			return v;
		}
	}

	private static int[] list(In r)
	{
		int n = r.u8();
		int[] out = new int[n];
		for (int i = 0; i < n; i++)
		{
			out[i] = r.u16();
		}
		return out;
	}

	/** An emitter type (rev 718-727 ParticleProducerDefinition.decode). Unknown opcodes throw. */
	public static EmitterType readEmitter(int id, byte[] data)
	{
		In r = new In(data);
		EmitterType e = new EmitterType(id);
		for (;;)
		{
			int op = r.u8();
			if (op == 0)
			{
				break;
			}
			switch (op)
			{
				case 1:
					e.angleH = new int[]{r.u16() << 3, r.u16() << 3};
					e.angleV = new int[]{r.u16() << 3, r.u16() << 3};
					break;
				case 2:
					r.u8();
					break;
				case 3:
					e.speed = new int[]{r.i32(), r.i32()};
					break;
				case 4:
					e.drag = new int[]{r.u8(), r.i8()};
					break;
				case 5:
				{
					int s = r.u16() << 14;
					e.size = new int[]{s, s};
					break;
				}
				case 6:
					e.colour = new int[]{r.i32(), r.i32()};
					break;
				case 7:
					e.life = new int[]{r.u16(), r.u16()};
					break;
				case 8:
					e.rate = new int[]{r.u16(), r.u16()};
					break;
				case 9:
					e.localEffectors = list(r);
					break;
				case 10:
					e.globalEffectors = list(r);
					break;
				case 12:
					e.floorKill = r.i8();
					break;
				case 13:
					e.ceilKill = r.i8();
					break;
				case 14:
					e.prewarm = r.u16();
					break;
				case 15:
					e.texture = r.u16();
					break;
				case 16:
				{
					boolean activeFirst = r.u8() == 1;
					int switchAt = r.u16();
					int length = r.u16();
					boolean periodic = r.u8() == 1;
					e.cycle = new Cycle(activeFirst, switchAt, length, periodic);
					break;
				}
				case 17:
					e.lowDetail = r.u16();
					break;
				case 18:
					e.fadeColour = r.i32();
					break;
				case 19:
					e.minSetting = r.u8();
					break;
				case 20:
					e.colourFade = r.u8();
					break;
				case 21:
					e.alphaFade = r.u8();
					break;
				case 22:
					e.endSpeed = r.i32();
					break;
				case 23:
					e.speedChange = r.u8();
					break;
				case 24:
					e.uniformColour = false;
					break;
				case 25:
					e.spawnEffectors = list(r);
					break;
				case 26:
				case 32:
				case 33:
				case 34:
					// flags the simulation does not use yet
					break;
				case 27:
					e.endSize = r.u16() << 14;
					break;
				case 28:
					e.sizeChange = r.u8();
					break;
				case 29:
					r.i16();
					break;
				case 30:
					e.textureAlways = true;
					break;
				case 31:
					e.size = new int[]{r.u16() << 14, r.u16() << 14};
					break;
				default:
					throw new IllegalArgumentException("718 emitter " + id + ": unknown opcode " + op);
			}
		}
		return e;
	}

	/** An effector, a push or pull on particles (rev 718-727 ParticleArchive1Def.decode). Unknown opcodes throw. */
	public static Effector readEffector(int id, byte[] data)
	{
		In r = new In(data);
		Effector f = new Effector(id);
		for (;;)
		{
			int op = r.u8();
			if (op == 0)
			{
				break;
			}
			switch (op)
			{
				case 1:
					f.kind = r.u16();
					break;
				case 2:
					r.u8();
					break;
				case 3:
					f.force = new int[]{r.i32(), r.i32(), r.i32()};
					break;
				case 4:
					f.falloff = r.u8();
					f.strength = r.i32();
					break;
				case 6:
					f.scope = r.u8();
					break;
				case 8:
					f.moveDirect = true;
					break;
				case 9:
					f.radial = true;
					break;
				case 10:
					// unused flag
					break;
				default:
					throw new IllegalArgumentException("718 effector " + id + ": unknown opcode " + op);
			}
		}
		return f;
	}

	/** A graphic's emitter table (group 720): u8 format, u8 count, then u16 type and 9 i16 corners each. */
	public static GraphicEmitter[] readGraphic(byte[] data)
	{
		In r = new In(data);
		int format = r.u8();
		if (format != GRAPHIC_FORMAT)
		{
			throw new IllegalArgumentException("particle graphic table format " + format + " is not known");
		}
		return readEmitterList(r);
	}

	/**
	 * The emitters a worn item carries (group 721): the male and the female lists. Corners are in the player's
	 * model space (y down, as the worn models), standing pose: the effect moves and turns with the player but
	 * does not follow the animation.
	 */
	public static final class WornEmitters
	{
		public final GraphicEmitter[] male;
		public final GraphicEmitter[] female;

		public WornEmitters(GraphicEmitter[] male, GraphicEmitter[] female)
		{
			this.male = male;
			this.female = female;
		}
	}

	/** u8 format, then the male and the female lists, each u8 count and u16 type plus 9 i16 corners per emitter. */
	public static WornEmitters readWorn(byte[] data)
	{
		In r = new In(data);
		int format = r.u8();
		if (format != GRAPHIC_FORMAT)
		{
			throw new IllegalArgumentException("particle worn table format " + format + " is not known");
		}
		GraphicEmitter[] male = readEmitterList(r);
		return new WornEmitters(male, readEmitterList(r));
	}

	private static GraphicEmitter[] readEmitterList(In r)
	{
		int n = r.u8();
		GraphicEmitter[] out = new GraphicEmitter[n];
		for (int i = 0; i < n; i++)
		{
			int type = r.u16();
			int[][] tri = new int[3][3];
			for (int k = 0; k < 3; k++)
			{
				tri[k][0] = r.i16();
				tri[k][1] = r.i16();
				tri[k][2] = r.i16();
			}
			out[i] = new GraphicEmitter(type, tri);
		}
		return out;
	}

	/** A particle texture baked from a 718 material: size x size RGBA, rows top to bottom, alpha not premultiplied. */
	public static final class Texture
	{
		public final int size;
		public final byte[] rgba;

		public Texture(int size, byte[] rgba)
		{
			this.size = size;
			this.rgba = rgba;
		}
	}

	/** u8 format, u8 size (a power of two), then size * size RGBA pixels. */
	public static Texture readTexture(byte[] data)
	{
		int format = data[0] & 0xff;
		int size = data[1] & 0xff;
		if (format != TEXTURE_FORMAT)
		{
			throw new IllegalArgumentException("particle texture format " + format + " is not known");
		}
		if (size == 0 || (size & (size - 1)) != 0 || data.length != 2 + size * size * 4)
		{
			throw new IllegalArgumentException("particle texture of size " + size + " has " + (data.length - 2) + " pixel bytes");
		}
		byte[] rgba = new byte[size * size * 4];
		System.arraycopy(data, 2, rgba, 0, rgba.length);
		return new Texture(size, rgba);
	}

	/** Reads one config file: (group, file) -> bytes, or null when the group or file is missing. */
	@FunctionalInterface
	public interface ConfigFileSource
	{
		byte[] load(int group, int file);
	}

	@FunctionalInterface
	private interface Decoder<T>
	{
		T decode(int id, byte[] data);
	}

	/** Lazily decoded particle data; a missing or broken entry reads as none, so a bad cache never breaks a frame. */
	public static final class Library
	{
		private static final Object NONE = new Object();

		private final ConfigFileSource source;
		private final Map<Integer, Object> graphics = new HashMap<>();
		private final Map<Integer, Object> worns = new HashMap<>();
		private final Map<Integer, Object> emitters = new HashMap<>();
		private final Map<Integer, Object> effectors = new HashMap<>();
		private final Map<Integer, Object> textures = new HashMap<>();

		public Library(ConfigFileSource source)
		{
			this.source = source;
		}

		/** The graphic's emitters, or null when it has none. */
		public GraphicEmitter[] graphic(int spotId)
		{
			return lookup(graphics, GROUP_GRAPHICS, spotId, (id, d) -> readGraphic(d));
		}

		/** The emitters worn item {@code itemId} carries, or null (most items). */
		public WornEmitters worn(int itemId)
		{
			if (itemId < 0)
			{
				return null;
			}
			return lookup(worns, GROUP_WORN, itemId, (id, d) -> readWorn(d));
		}

		public EmitterType emitter(int id)
		{
			return lookup(emitters, GROUP_EMITTERS, id, Particle718Data::readEmitter);
		}

		public Effector effector(int id)
		{
			return lookup(effectors, GROUP_EFFECTORS, id, Particle718Data::readEffector);
		}

		/** The baked 718 texture an emitter type draws with, or null (none, or not in this cache). */
		public Texture texture(int id)
		{
			if (id < 0)
			{
				return null;
			}
			return lookup(textures, GROUP_TEXTURES, id, (i, d) -> readTexture(d));
		}

		@SuppressWarnings("unchecked")
		private <T> T lookup(Map<Integer, Object> cache, int group, int id, Decoder<T> decoder)
		{
			Object v = cache.get(id);
			if (v == null)
			{
				v = NONE;
				try
				{
					byte[] data = source.load(group, id);
					if (data != null && data.length > 0)
					{
						v = decoder.decode(id, data);
					}
				}
				catch (RuntimeException e)
				{
					log.warn("[particles718] group {} file {}: {}", group, id, e.toString());
				}
				cache.put(id, v);
			}
			return v == NONE ? null : (T) v;
		}
	}
}
