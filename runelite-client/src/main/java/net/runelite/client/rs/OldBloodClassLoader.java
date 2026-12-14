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
 * Loads the injected OSRS client (the default-package classes of injected-client.jar) with two
 * constants changed, so it plays on the OldBlood gateway without RSProx:
 * <ul>
 * <li>the login RSA modulus (a 1024-bit hex string) becomes the gateway's public modulus;</li>
 * <li>the game port 43594 becomes the gateway's port.</li>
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

	private final byte[] modulus;
	private final int port;
	private final AtomicInteger modulusPatches = new AtomicInteger();
	private final AtomicInteger portPatches = new AtomicInteger();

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
				byte[] patched = patch(original);
				if (modulusPatches.get() != keysBefore)
				{
					log.info("OldBlood: login key set in client class {}", name);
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

	private static boolean isModulus(byte[] b, int off, int len)
	{
		return MODULUS.matcher(new String(b, off, len, StandardCharsets.ISO_8859_1)).matches();
	}
}
