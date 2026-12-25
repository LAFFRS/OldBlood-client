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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * One file from the server, in a way that can be given up at any moment ("Change client").
 *
 * The request runs on a thread of its own that only ever hands the bytes back. The caller waits for
 * it and looks every few milliseconds whether it is to stop; when it is, the caller leaves at once
 * with {@link Stopped} and the request is left to end by itself (it closes its own connection, on its
 * own thread, at the next thing it reads or when its time-out passes). Nothing is ever closed from
 * another thread: that is what the JDK answers with a RuntimeException (a NullPointerException inside
 * getResponseCode) when it happens while the server's answer is on its way. So a stop takes a few
 * milliseconds however slow or silent the server is, and nothing the request throws after a stop
 * can reach the caller.
 */
final class Download
{
	/** How often the caller looks whether it is to stop. */
	private static final long LOOK_MILLIS = 20;

	/** The download was given up because it was asked to stop. */
	static final class Stopped extends RuntimeException
	{
		Stopped()
		{
			super("the download was stopped", null, false, false);
		}
	}

	interface Progress
	{
		/** So many bytes of this file have arrived. Called on the request's thread, never after a stop was seen. */
		void got(long bytes);
	}

	private Download()
	{
	}

	/**
	 * The whole of url.
	 *
	 * @param stop looked at often; once true this throws Stopped within a few milliseconds
	 * @param progress told as the bytes arrive, or null
	 * @throws Stopped when stop said so, whatever else happened
	 * @throws IOException for everything else that goes wrong (never a RuntimeException from the network)
	 */
	static byte[] get(String url, String agent, int connectMillis, int readMillis, BooleanSupplier stop, Progress progress) throws IOException
	{
		if (stop.getAsBoolean())
		{
			throw new Stopped();
		}
		final AtomicBoolean givenUp = new AtomicBoolean();
		FutureTask<byte[]> task = new FutureTask<>(() -> read(url, agent, connectMillis, readMillis, givenUp, progress));
		Thread thread = new Thread(task, "OldBlood download");
		thread.setDaemon(true);
		thread.start();
		try
		{
			for (; ; )
			{
				try
				{
					byte[] data = task.get(LOOK_MILLIS, TimeUnit.MILLISECONDS);
					if (stop.getAsBoolean())
					{
						throw new Stopped();
					}
					return data;
				}
				catch (TimeoutException notYet)
				{
					if (stop.getAsBoolean())
					{
						throw new Stopped();
					}
				}
			}
		}
		catch (ExecutionException failed)
		{
			if (stop.getAsBoolean())
			{
				throw new Stopped();
			}
			Throwable why = failed.getCause();
			if (why instanceof IOException)
			{
				throw (IOException) why;
			}
			throw new IOException("the download failed: " + why, why);
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			throw new IOException("the download was interrupted");
		}
		finally
		{
			givenUp.set(true); // nothing to do when it is done already
		}
	}

	/** On the request's own thread. */
	private static byte[] read(String url, String agent, int connectMillis, int readMillis, AtomicBoolean givenUp, Progress progress) throws IOException
	{
		HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
		try
		{
			c.setConnectTimeout(connectMillis);
			c.setReadTimeout(readMillis);
			c.setRequestProperty("User-Agent", agent);
			c.setUseCaches(false);
			int code = c.getResponseCode();
			if (givenUp.get())
			{
				return null;
			}
			if (code != 200)
			{
				throw new IOException("the server answered " + code + " for " + url);
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, (int) Math.min(64 << 20, c.getContentLengthLong())));
			try (InputStream in = c.getInputStream())
			{
				byte[] buf = new byte[65536];
				int n;
				long got = 0;
				while ((n = in.read(buf)) > 0)
				{
					if (givenUp.get())
					{
						return null;
					}
					out.write(buf, 0, n);
					got += n;
					if (progress != null)
					{
						progress.got(got);
					}
				}
			}
			return out.toByteArray();
		}
		finally
		{
			if (givenUp.get())
			{
				try
				{
					c.disconnect(); // by the thread that uses it, so nothing is pulled from under a read
				}
				catch (Throwable ignored)
				{
					// nobody is waiting for this request any more
				}
			}
		}
	}
}
