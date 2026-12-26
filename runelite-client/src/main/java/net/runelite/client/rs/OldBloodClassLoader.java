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
package net.runelite.client.rs;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;

/**
 * Loads the injected OSRS client (the default-package classes of injected-client.jar) with five
 * constants changed, so it plays on the OldBlood gateway without RSProx:
 * <ul>
 * <li>the login RSA modulus (a 1024-bit hex string) becomes the gateway's public modulus;</li>
 * <li>the game port 43594 becomes the gateway's port;</li>
 * <li>the host check accepts any host. The client only starts when its codebase host is a Jagex domain,
 * 192.168.1.x, or ends with "127.0.0.1" ("invalidhost" otherwise), so a public server IP was refused. In
 * the classes that have that check (they hold the "invalidhost" string), "127.0.0.1" becomes "", and
 * every host ends with "".</li>
 * <li>the disk cache's largest group grows from 1,000,000 bytes to {@link #DISK_STORE_MAX} bytes. OldBlood's
 * item definitions (index 2 group 10, with the Ancient Curses' objs) are over 1 MB, and the game refused to
 * save them ("[cache io] IllegalArgumentException: 2,10,..."). Revision 243's disk store constructor is
 * {@code vn(int, abm, abm, int)}; the 1000000 passed to it is changed in the classes that call it (each uses
 * that constant only there).</li>
 * <li>the disk cache's index files may grow from 1 MiB to {@link #INDEX_FILE_MAX} bytes. An index file holds 6
 * bytes for every id up to the highest, so 1 MiB ends at id 174,762, and OldBlood's own models go past 370,000.
 * A write past the limit is refused and leaves the file one byte over it, and a file over its limit is deleted
 * when the game next starts. So once one of those models had loaded, the next start threw the model index away,
 * downloaded all the models again (99 MB) and added them to the end of main_file_cache.dat2 (123 MB a start),
 * and models past the limit were never kept. Only the
 * classes that open those files (they hold the constructor {@code abs(File, String, long)}) are changed.</li>
 * <li>animation frame groups above 32767 load. The client splits a frame id with {@code id >> 16}, which
 * turns a group of 32768 or more negative; its frame loader then finds no such group and the game
 * crashed ("Cannot read the array length", error_game_crash). OldBlood's cache keeps imported animations'
 * frames in high groups (the Chaotic and pre-EoC crossbows' attack, seq 24230, uses group 46965). Where
 * that shifted value goes straight to the frame loader ({@code vq.al(II)} or RuneLite's {@code fg.xt(I)}
 * wrapper), the {@code ishr} becomes {@code iushr}: one opcode byte each, the same for every group below
 * 32768.</li>
 * <li>all six riders of a horse and cart are drawn on their one tile, see {@link CartPatches}.</li>
 * </ul>
 * The host comes from the jav_config's codebase, which {@link ClientLoader} points at the OldBlood host.
 * Apart from the frame-group shifts and the cart's calls, only constant-pool entries change. Every other class (RuneLite,
 * the RuneLite API, Jagex's public interfaces) still comes from the parent loader.
 */
@Slf4j
class OldBloodClassLoader extends ClassLoader
{
	static final int JAGEX_GAME_PORT = 43594;
	private static final Pattern MODULUS = Pattern.compile("[0-9a-f]{200,}");
	private static final byte[] INVALID_HOST = utf8Entry("invalidhost");
	private static final byte[] LOCALHOST = "127.0.0.1".getBytes(StandardCharsets.US_ASCII);
	/** Revision 243's disk store constructor descriptor, and the group size limit it is given. */
	private static final byte[] DISK_STORE_INIT = utf8Entry("(ILabm;Labm;I)V");
	static final int JAGEX_DISK_STORE_MAX = 1_000_000;
	/** Group sizes are 3 bytes in the index files, so up to 16,777,215. */
	static final int DISK_STORE_MAX = 16_000_000;

	/** The constructor descriptor of revision 243's size-limited file, and the limit its index files are given. */
	private static final byte[] LIMITED_FILE_INIT = utf8Entry("(Ljava/io/File;Ljava/lang/String;J)V");
	static final long JAGEX_INDEX_FILE_MAX = 1L << 20;
	/** Room for ids up to 2,796,201. */
	static final long INDEX_FILE_MAX = 1L << 24;

	private final byte[] modulus;
	private final int port;
	private final AtomicInteger modulusPatches = new AtomicInteger();
	private final AtomicInteger portPatches = new AtomicInteger();
	private final AtomicInteger hostPatches = new AtomicInteger();
	private final AtomicInteger diskStorePatches = new AtomicInteger();
	private final AtomicInteger indexFilePatches = new AtomicInteger();
	private final AtomicInteger frameGroupPatches = new AtomicInteger();

	/** Revision 243's frame loader and RuneLite's wrapper of it: owner, name, descriptor. */
	private static final String[][] FRAME_LOADERS = {{"vq", "al", "(II)Lfg;"}, {"fg", "xt", "(I)Lfg;"}};
	private static final int BIPUSH = 0x10, LDC = 0x12, LDC_W = 0x13, ISHR = 0x7a, IUSHR = 0x7c, INVOKESTATIC = 0xb8;

	static
	{
		registerAsParallelCapable();
	}

	OldBloodClassLoader(ClassLoader parent, String modulusHex, int port)
	{
		super(parent);
		this.modulus = modulusHex.toLowerCase().getBytes(StandardCharsets.US_ASCII);
		this.port = port;
	}

	@Override
	protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException
	{
		if (name.indexOf('.') >= 0)
		{
			return super.loadClass(name, resolve);
		}

		synchronized (getClassLoadingLock(name))
		{
			Class<?> c = findLoadedClass(name);
			if (c == null)
			{
				byte[] original;
				try (InputStream in = getParent().getResourceAsStream(name + ".class"))
				{
					if (in == null)
					{
						return super.loadClass(name, resolve);
					}
					original = in.readAllBytes();
				}
				catch (IOException e)
				{
					throw new ClassNotFoundException(name, e);
				}
				int keysBefore = modulusPatches.get();
				int hostsBefore = hostPatches.get();
				int storesBefore = diskStorePatches.get();
				int indexesBefore = indexFilePatches.get();
				int framesBefore = frameGroupPatches.get();
				byte[] patched = CartPatches.patch(name, patchFrameGroups(patch(original)));
				if (modulusPatches.get() != keysBefore)
				{
					log.info("OldBlood: login key set in client class {}", name);
				}
				if (hostPatches.get() != hostsBefore)
				{
					log.info("OldBlood: host check opened in client class {}", name);
				}
				if (diskStorePatches.get() != storesBefore)
				{
					log.info("OldBlood: disk cache group limit raised in client class {}", name);
				}
				if (indexFilePatches.get() != indexesBefore)
				{
					log.info("OldBlood: disk cache index file limit raised in client class {}", name);
				}
				if (frameGroupPatches.get() != framesBefore)
				{
					log.info("OldBlood: {} animation frame group shift(s) unsigned in client class {}", frameGroupPatches.get() - framesBefore, name);
				}
				c = defineClass(name, patched, 0, patched.length);
			}
			if (resolve)
			{
				resolveClass(c);
			}
			return c;
		}
	}

	int getModulusPatches()
	{
		return modulusPatches.get();
	}

	int getPortPatches()
	{
		return portPatches.get();
	}

	int getHostPatches()
	{
		return hostPatches.get();
	}

	int getDiskStorePatches()
	{
		return diskStorePatches.get();
	}

	int getIndexFilePatches()
	{
		return indexFilePatches.get();
	}

	int getFrameGroupPatches()
	{
		return frameGroupPatches.get();
	}

	/**
	 * {@code bipush 16; ishr} straight before a call to a frame loader (with at most one ldc of its
	 * opaque argument between) becomes {@code bipush 16; iushr}. Returns the input when nothing matched.
	 */
	byte[] patchFrameGroups(byte[] b)
	{
		try
		{
			int count = ((b[8] & 0xff) << 8) | (b[9] & 0xff);
			String[] utf8 = new String[count];
			int[] a = new int[count];
			int[] c = new int[count];
			int[] tags = new int[count];
			int pos = 10;
			for (int i = 1; i < count; i++)
			{
				int tag = b[pos] & 0xff;
				tags[i] = tag;
				switch (tag)
				{
					case 1:
					{
						int len = u2(b, pos + 1);
						utf8[i] = new String(b, pos + 3, len, StandardCharsets.UTF_8);
						pos += 3 + len;
						break;
					}
					case 7:
					case 8:
					case 16:
					case 19:
					case 20:
						a[i] = u2(b, pos + 1);
						pos += 3;
						break;
					case 9:
					case 10:
					case 11:
					case 12:
						a[i] = u2(b, pos + 1);
						c[i] = u2(b, pos + 3);
						pos += 5;
						break;
					case 3:
					case 4:
					case 17:
					case 18:
						pos += 5;
						break;
					case 5:
					case 6:
						pos += 9;
						i++;
						break;
					case 15:
						pos += 4;
						break;
					default:
						throw new IllegalStateException("unknown constant pool tag " + tag);
				}
			}
			byte[] out = null;
			for (int i = 1; i < count; i++)
			{
				if (tags[i] != 10 || tags[a[i]] != 7 || tags[c[i]] != 12 || !isFrameLoader(utf8[a[a[i]]], utf8[a[c[i]]], utf8[c[c[i]]]))
				{
					continue;
				}
				for (int at = pos; at + 6 <= b.length; at++)
				{
					if ((b[at] & 0xff) != BIPUSH || b[at + 1] != 16 || (b[at + 2] & 0xff) != ISHR)
					{
						continue;
					}
					int call = at + 3;
					int op = b[call] & 0xff;
					if (op == LDC)
					{
						call += 2;
					}
					else if (op == LDC_W)
					{
						call += 3;
					}
					if (call + 3 <= b.length && (b[call] & 0xff) == INVOKESTATIC && u2(b, call + 1) == i)
					{
						if (out == null)
						{
							out = b.clone();
						}
						out[at + 2] = (byte) IUSHR;
						frameGroupPatches.incrementAndGet();
					}
				}
			}
			return out == null ? b : out;
		}
		catch (RuntimeException e)
		{
			log.warn("unable to patch a client class's frame groups, loading it without", e);
			return b;
		}
	}

	private static boolean isFrameLoader(String owner, String name, String descriptor)
	{
		for (String[] loader : FRAME_LOADERS)
		{
			if (loader[0].equals(owner) && loader[1].equals(name) && loader[2].equals(descriptor))
			{
				return true;
			}
		}
		return false;
	}

	private static int u2(byte[] b, int off)
	{
		return ((b[off] & 0xff) << 8) | (b[off + 1] & 0xff);
	}

	/**
	 * Rewrites the constant pool: UTF-8 entries that are a long hex number become our modulus, and
	 * Integer 43594 becomes our port. Returns the input when nothing matched.
	 */
	byte[] patch(byte[] b)
	{
		try
		{
			int pos = 10; // magic, minor, major, constant_pool_count
			int count = ((b[8] & 0xff) << 8) | (b[9] & 0xff);
			ByteArrayOutputStream out = null;
			DataOutputStream data = null;
			int copied = 0;
			boolean hostCheck = indexOf(b, INVALID_HOST) >= 0;
			boolean diskStore = indexOf(b, DISK_STORE_INIT) >= 0;
			boolean limitedFile = indexOf(b, LIMITED_FILE_INIT) >= 0;
			for (int i = 1; i < count; i++)
			{
				int tag = b[pos] & 0xff;
				int start = pos;
				switch (tag)
				{
					case 1: // Utf8
					{
						int len = ((b[pos + 1] & 0xff) << 8) | (b[pos + 2] & 0xff);
						pos += 3 + len;
						if (len >= 200 && isModulus(b, start + 3, len))
						{
							if (out == null)
							{
								out = new ByteArrayOutputStream(b.length + 512);
								data = new DataOutputStream(out);
							}
							out.write(b, copied, start - copied);
							data.writeByte(1);
							data.writeShort(modulus.length);
							data.write(modulus);
							copied = pos;
							modulusPatches.incrementAndGet();
						}
						else if (hostCheck && len == LOCALHOST.length && regionEquals(b, start + 3, LOCALHOST))
						{
							if (out == null)
							{
								out = new ByteArrayOutputStream(b.length + 512);
								data = new DataOutputStream(out);
							}
							out.write(b, copied, start - copied);
							data.writeByte(1);
							data.writeShort(0); // ""
							copied = pos;
							hostPatches.incrementAndGet();
						}
						break;
					}
					case 3: // Integer
					{
						int value = ((b[pos + 1] & 0xff) << 24) | ((b[pos + 2] & 0xff) << 16) | ((b[pos + 3] & 0xff) << 8) | (b[pos + 4] & 0xff);
						pos += 5;
						if (value == JAGEX_GAME_PORT && port != JAGEX_GAME_PORT)
						{
							if (out == null)
							{
								out = new ByteArrayOutputStream(b.length + 512);
								data = new DataOutputStream(out);
							}
							out.write(b, copied, start - copied);
							data.writeByte(3);
							data.writeInt(port);
							copied = pos;
							portPatches.incrementAndGet();
						}
						else if (diskStore && value == JAGEX_DISK_STORE_MAX)
						{
							if (out == null)
							{
								out = new ByteArrayOutputStream(b.length + 512);
								data = new DataOutputStream(out);
							}
							out.write(b, copied, start - copied);
							data.writeByte(3);
							data.writeInt(DISK_STORE_MAX);
							copied = pos;
							diskStorePatches.incrementAndGet();
						}
						break;
					}
					case 4: // Float
					case 9: // Fieldref
					case 10: // Methodref
					case 11: // InterfaceMethodref
					case 12: // NameAndType
					case 17: // Dynamic
					case 18: // InvokeDynamic
						pos += 5;
						break;
					case 5: // Long
					case 6: // Double
						pos += 9;
						i++; // takes two slots
						if (tag == 5 && limitedFile && ByteBuffer.wrap(b, start + 1, 8).getLong() == JAGEX_INDEX_FILE_MAX)
						{
							if (out == null)
							{
								out = new ByteArrayOutputStream(b.length + 512);
								data = new DataOutputStream(out);
							}
							out.write(b, copied, start - copied);
							data.writeByte(5);
							data.writeLong(INDEX_FILE_MAX);
							copied = pos;
							indexFilePatches.incrementAndGet();
						}
						break;
					case 7: // Class
					case 8: // String
					case 16: // MethodType
					case 19: // Module
					case 20: // Package
						pos += 3;
						break;
					case 15: // MethodHandle
						pos += 4;
						break;
					default:
						throw new IllegalStateException("unknown constant pool tag " + tag);
				}
			}
			if (out == null)
			{
				return b;
			}
			out.write(b, copied, b.length - copied);
			return out.toByteArray();
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("unable to patch a client class, loading it unchanged", e);
			return b;
		}
	}

	/** A constant-pool Utf8 entry: tag 1, length, bytes. */
	private static byte[] utf8Entry(String text)
	{
		byte[] t = text.getBytes(StandardCharsets.US_ASCII);
		byte[] e = new byte[3 + t.length];
		e[0] = 1;
		e[1] = (byte) (t.length >> 8);
		e[2] = (byte) t.length;
		System.arraycopy(t, 0, e, 3, t.length);
		return e;
	}

	private static int indexOf(byte[] b, byte[] find)
	{
		outer:
		for (int i = 0; i + find.length <= b.length; i++)
		{
			for (int j = 0; j < find.length; j++)
			{
				if (b[i + j] != find[j])
				{
					continue outer;
				}
			}
			return i;
		}
		return -1;
	}

	private static boolean regionEquals(byte[] b, int off, byte[] find)
	{
		for (int j = 0; j < find.length; j++)
		{
			if (b[off + j] != find[j])
			{
				return false;
			}
		}
		return true;
	}

	private static boolean isModulus(byte[] b, int off, int len)
	{
		return MODULUS.matcher(new String(b, off, len, StandardCharsets.ISO_8859_1)).matches();
	}
}
