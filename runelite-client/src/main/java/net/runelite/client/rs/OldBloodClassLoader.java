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
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;

/**
 * Loads the injected OSRS client (the default-package classes of injected-client.jar) with four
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
 * </ul>
 * The host comes from the jav_config's codebase, which {@link ClientLoader} points at the OldBlood host.
 * Only constant-pool entries change, so the bytecode itself is untouched. Every other class (RuneLite,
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

	private final byte[] modulus;
	private final int port;
	private final AtomicInteger modulusPatches = new AtomicInteger();
	private final AtomicInteger portPatches = new AtomicInteger();
	private final AtomicInteger hostPatches = new AtomicInteger();
	private final AtomicInteger diskStorePatches = new AtomicInteger();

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
				byte[] patched = patch(original);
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
