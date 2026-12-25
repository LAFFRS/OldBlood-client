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
package oldblood.launcher;

import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The Custom client (OldBlood's optional Godot client, 64-bit Windows only, an alpha). It has a small
 * launcher of its own, OldBlood.exe, which fetches the game into %LOCALAPPDATA%\OldBloodGodot, keeps the
 * game and itself up to date and starts it. This class only gets that OldBlood.exe onto the PC, into
 * .oldblood/custom, and starts it.
 *
 * A file is only ever started after it has been checked: its SHA-256 must be the one pinned here
 * ({@link #LAUNCHER_SHA256}), or the one named in the Custom client's own file list, which is signed
 * with OldBlood's release key ({@link #KEY_MODULUS}; the same check OldBlood.exe makes before it
 * believes that list). The second way is there because OldBlood.exe replaces itself with newer ones, and
 * because a newer OldBlood.exe may be put up before this launcher is rebuilt. A file that passes
 * neither is never run.
 *
 * The network and the starting of the program are handed in, so this is tested without either.
 */
final class CustomClient implements ClientChoice.Custom
{
	/** SHA-256 of the Custom client's OldBlood.exe as released on 2026-12-23 (35,840 bytes). */
	static final String LAUNCHER_SHA256 = "2a82bcfc866a51fe81e8afcd2a13194c881d74ff0e70b766cded422c668a6991";
	/** OldBlood's release key for the Custom client (public half, base64), as built into its OldBlood.exe. */
	static final String KEY_MODULUS = "tDywBeoj8XdV35VWcjGZ7rQ2ZhEx+TVv47uS/8ZdNw811H8FCP8FGMle6GIHZt32JDBSUmY2wNl9qwYuiGSSbE0pdGSBxxoq"
		+ "eeedDuQv7VBiuSG5J2iDItZx1wcoVbU2GgmhoqfQU6XAhfFftYp4E9bRsDczLHVQo+bdAhQJrJLE98KTSvzf9AlgrC3KAVxkfr0/LlU1GDLvCiq9441q1ocCvknF"
		+ "sSQ7R57rTjCjnRYTdIynaQswj1PJGT5lT8q0akbX3tPS2OgFhX5qwzOc/kOkEHLWDmuBOVFnBiaucKKepvDlvJdAgZz10vNHJumkfFcsVTkgNH/aJ4Uq6G3UlZZi"
		+ "umv5wk4pTEws9/44NWCfa3HWwmA7mpLQPybM0m01rHYt26UKWT0ScQy2Y7J9GDUyxdW6H0CmVw2cjGm7DVPT8Z17stwPbQQNux1CcuTyHVIqNXvWFMXMs4JxXM7c"
		+ "rb3cXXoEE1863LPTYPyv2Gud7FRhPkvNKO08sJ6gqhtJ";
	static final String KEY_EXPONENT = "AQAB";

	static final String EXE_NAME = "OldBlood.exe";
	static final String WINDOWS_ONLY = "Windows only";
	static final String NOT_YET = "Not available yet";
	static final String NO_DOWNLOAD = "The Custom Client could not be downloaded. Check your internet connection, or play the Standard Client.";
	static final String NOT_GENUINE = "The Custom Client download did not pass its safety check, so it was not started. Play the Standard Client for now.";
	/** No address to fetch from, and the copy on this PC is not one that can be vouched for. */
	static final String NOT_GENUINE_HERE = "The Custom Client on this PC did not pass its safety check, so it was not started. Play the Standard Client for now.";
	static final String TOO_SLOW = "The Custom Client download took too long and was stopped. Try again later, or play the Standard Client.";
	static final String NO_START = "The Custom Client could not be started on this PC. Play the Standard Client for now.";

	/** OldBlood.exe is about 36 KB and the signed list under 1 MB; anything far bigger is not ours. */
	private static final int MOST_EXE = 4 << 20;
	private static final int MOST_LIST = 16 << 20;
	/** The longest the whole fetch (OldBlood.exe and, when needed, the signed list) may take. */
	static final long MOST_WAIT_MILLIS = 60_000;

	interface Net
	{
		/** The whole of url, or an IOException (also when it is bigger than most bytes). */
		byte[] get(String url, int most) throws IOException;
	}

	interface Starter
	{
		/** Starts the program. Returns false when it closed straight away with an error. */
		boolean start(File exe) throws IOException;
	}

	private final boolean windows64;
	private final File exe;
	private final File godotHome;
	private final String address;
	private final Net net;
	private final Starter starter;
	private final String pinned;
	private final PublicKey key;
	private final long mostWaitMillis;

	/**
	 * @param windows64 whether this PC is 64-bit Windows ({@link #isWindows64})
	 * @param dir where OldBlood.exe is kept (.oldblood/custom)
	 * @param godotHome where the Custom client keeps its game files and signed list, or null
	 * @param address where OldBlood.exe is downloaded from (https, ending in /), or null when none is set
	 */
	CustomClient(boolean windows64, File dir, File godotHome, String address, Net net, Starter starter)
	{
		this(windows64, dir, godotHome, address, net, starter, LAUNCHER_SHA256, rsa(KEY_MODULUS, KEY_EXPONENT));
	}

	/** For tests: with another pinned SHA-256 and signing key. */
	CustomClient(boolean windows64, File dir, File godotHome, String address, Net net, Starter starter, String pinned, PublicKey key)
	{
		this(windows64, dir, godotHome, address, net, starter, pinned, key, MOST_WAIT_MILLIS);
	}

	/** For tests: with a shorter longest wait for the fetch. */
	CustomClient(boolean windows64, File dir, File godotHome, String address, Net net, Starter starter, String pinned, PublicKey key, long mostWaitMillis)
	{
		this.mostWaitMillis = mostWaitMillis;
		this.windows64 = windows64;
		this.exe = new File(dir, EXE_NAME);
		this.godotHome = godotHome;
		this.address = usable(address);
		this.net = net;
		this.starter = starter;
		this.pinned = pinned;
		this.key = key;
	}

	/** 64-bit Windows on an Intel/AMD processor: what the Custom client is built for. envArch is PROCESSOR_ARCHITEW6432, else PROCESSOR_ARCHITECTURE. */
	static boolean isWindows64(String osName, String osArch, String envArch)
	{
		if (osName == null || !osName.toLowerCase().startsWith("windows"))
		{
			return false;
		}
		String java = osArch == null ? "" : osArch.toLowerCase();
		// a 32-bit Java on 64-bit Windows says x86; Windows itself says what it is
		return java.equals("amd64") || java.equals("x86_64") || "AMD64".equalsIgnoreCase(envArch);
	}

	/** The address with a / at its end, or null when it is missing or not https (plain http only to this PC itself, for tests). */
	static String usable(String address)
	{
		if (address == null)
		{
			return null;
		}
		String a = address.trim();
		if (!a.matches("(?i)(https://[^/\\s]+|http://(127\\.0\\.0\\.1|localhost)(:\\d+)?)(/\\S*)?"))
		{
			return null;
		}
		return a.endsWith("/") ? a : a + "/";
	}

	File exe()
	{
		return exe;
	}

	@Override
	public String unavailable()
	{
		if (!windows64)
		{
			return WINDOWS_ONLY;
		}
		return address == null && !exe.isFile() ? NOT_YET : null;
	}

	@Override
	public String start()
	{
		if (unavailable() != null)
		{
			return "The Custom Client is not available on this PC.";
		}
		try
		{
			if (exe.isFile() && exe.length() <= MOST_EXE && genuineHere(Files.readAllBytes(exe.toPath())))
			{
				return starter.start(exe) ? null : NO_START;
			}
			// not here yet, or a file we can't vouch for: fetch a fresh one
			if (address == null)
			{
				// only reached with a file here (see unavailable): nothing was downloaded, so don't blame the internet
				return NOT_GENUINE_HERE;
			}
			Object fetched = fetch();
			if (fetched instanceof String)
			{
				return (String) fetched;
			}
			byte[] data = (byte[]) fetched;
			File dir = exe.getAbsoluteFile().getParentFile();
			dir.mkdirs();
			File part = new File(dir, EXE_NAME + ".part");
			try
			{
				Files.write(part.toPath(), data);
				Files.move(part.toPath(), exe.toPath(), StandardCopyOption.REPLACE_EXISTING);
			}
			catch (IOException e)
			{
				part.delete();
				return NO_START;
			}
			return starter.start(exe) ? null : NO_START;
		}
		catch (Exception e)
		{
			return NO_START;
		}
	}

	/**
	 * Downloads OldBlood.exe and checks it, giving up after the longest wait. The download runs on a
	 * thread of its own that only ever hands bytes back: saving and starting stay with the caller, so
	 * a download that is given up on can never start anything later. Closing the launcher ends it too.
	 *
	 * @return the checked file's bytes, or one plain line (a String) saying why not
	 */
	private Object fetch()
	{
		FutureTask<Object> task = new FutureTask<>(() ->
		{
			byte[] data;
			try
			{
				data = net.get(address + EXE_NAME, MOST_EXE);
			}
			catch (IOException offline)
			{
				return NO_DOWNLOAD;
			}
			String sha = sha256(data);
			return sha.equals(pinned) || sha.equals(listedOnline()) ? data : NOT_GENUINE;
		});
		Thread thread = new Thread(task, "OldBlood custom client download");
		thread.setDaemon(true);
		thread.start();
		try
		{
			return task.get(mostWaitMillis, TimeUnit.MILLISECONDS);
		}
		catch (TimeoutException slow)
		{
			task.cancel(true);
			return TOO_SLOW;
		}
		catch (InterruptedException e)
		{
			task.cancel(true);
			Thread.currentThread().interrupt();
			return NO_DOWNLOAD;
		}
		catch (Exception e)
		{
			return NO_DOWNLOAD;
		}
	}

	/**
	 * How OldBlood.exe is started: in its own folder, with what it prints going into a file (as the
	 * Standard client's start does), never into pipes of this launcher, which closes right after.
	 */
	static ProcessBuilder process(File exe, File log)
	{
		return new ProcessBuilder(exe.getAbsolutePath()).directory(exe.getAbsoluteFile().getParentFile())
			.redirectErrorStream(true).redirectOutput(log);
	}

	/** Whether the OldBlood.exe already on this PC is one of ours, judged without the network. */
	private boolean genuineHere(byte[] data) throws Exception
	{
		String sha = sha256(data);
		if (sha.equals(pinned))
		{
			return true;
		}
		// OldBlood.exe has replaced itself with a newer one: the signed list it keeps names that one
		if (godotHome == null)
		{
			return false;
		}
		File list = new File(godotHome, "list.txt");
		File sig = new File(godotHome, "list.sig");
		if (!list.isFile() || !sig.isFile() || list.length() > MOST_LIST || sig.length() > 4096)
		{
			return false;
		}
		return sha.equals(listed(Files.readAllBytes(list.toPath()), Files.readAllBytes(sig.toPath())));
	}

	/** The SHA-256 the signed list at the address gives for OldBlood.exe, or null. */
	private String listedOnline()
	{
		try
		{
			byte[] sig = net.get(address + "list.sig", 4096);
			return listed(net.get(address + "list.txt", MOST_LIST), sig);
		}
		catch (IOException e)
		{
			return null;
		}
	}

	/** The SHA-256 of OldBlood.exe in a file list ("launcher sha size packed"), or null when the list is not signed with our key. */
	String listed(byte[] list, byte[] sig)
	{
		try
		{
			Signature s = Signature.getInstance("SHA256withRSA");
			s.initVerify(key);
			s.update(list);
			if (!s.verify(sig))
			{
				return null;
			}
			for (String line : new String(list, StandardCharsets.UTF_8).split("\n"))
			{
				String[] p = line.trim().split(" ");
				if (p[0].equals("launcher") && p.length >= 2 && p[1].matches("[0-9a-f]{64}"))
				{
					return p[1];
				}
			}
		}
		catch (Exception e)
		{
			// not a list we believe
		}
		return null;
	}

	static PublicKey rsa(String modulus, String exponent)
	{
		try
		{
			return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(
				new BigInteger(1, Base64.getDecoder().decode(modulus)), new BigInteger(1, Base64.getDecoder().decode(exponent))));
		}
		catch (Exception e)
		{
			throw new IllegalStateException(e);
		}
	}

	static String sha256(byte[] data) throws Exception
	{
		StringBuilder s = new StringBuilder();
		for (byte b : MessageDigest.getInstance("SHA-256").digest(data))
		{
			s.append(String.format("%02x", b));
		}
		return s.toString();
	}
}
