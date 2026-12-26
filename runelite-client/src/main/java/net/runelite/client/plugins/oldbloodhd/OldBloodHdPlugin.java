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
package net.runelite.client.plugins.oldbloodhd;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import javax.inject.Inject;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.ExternalPluginsChanged;
import net.runelite.client.oldblood.OldBlood;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * OldBlood HD: a switch for the HD plugin (117 HD with OldBlood's foliage), which is not part of the
 * client download. Switching it on fetches the HD plugin jar from the OldBlood server, checks it
 * against the server's SHA-256, keeps it in .oldblood/hd and starts it. Switching it off
 * stops and unloads it and keeps the file, so switching it on again needs no download unless the
 * server has a newer version. If the download fails it says so and switches itself off.
 */
@PluginDescriptor(
	name = "OldBlood HD",
	description = "HD graphics for OldBlood. Downloads the HD plugin the first time you switch it on",
	tags = {"hd", "117", "gpu", "graphics", "lighting", "shadows", "oldblood"},
	enabledByDefault = false
)
@Slf4j
public class OldBloodHdPlugin extends Plugin
{
	static final File HD_DIR = new File(OldBlood.DIR, "hd");
	private static final File CACHED_MANIFEST = new File(HD_DIR, "oldblood-hd.json");

	@Inject
	private PluginManager pluginManager;

	@Inject
	private OkHttpClient okHttpClient;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private EventBus eventBus;

	@Inject
	private ClientThread clientThread;

	@Inject
	private Gson gson;

	@Inject
	private ChatMessageManager chatMessageManager;

	/** Bumped by every switch on and off, so a download from an earlier switch-on can tell it's stale. */
	private final AtomicInteger generation = new AtomicInteger();

	// EDT only
	private HdClassLoader loader;
	private List<Plugin> hdPlugins = new ArrayList<>();
	private HdProgressWindow progress;

	/**
	 * Whether one of these is the OldBlood HD switch and the other a plugin it loaded. The HD plugin
	 * may share the switch's name, which RuneLite would otherwise treat as a conflict and stop one.
	 */
	public static boolean belongTogether(Plugin a, Plugin b)
	{
		return (a instanceof OldBloodHdPlugin && b.getClass().getClassLoader() instanceof HdClassLoader)
			|| (b instanceof OldBloodHdPlugin && a.getClass().getClassLoader() instanceof HdClassLoader);
	}

	@Override
	protected void startUp()
	{
		int gen = generation.incrementAndGet();
		executor.execute(() -> install(gen));
	}

	@Override
	protected void shutDown()
	{
		generation.incrementAndGet();
		closeProgress();
		unload();
	}

	/** The server's answer to GET /api/client-files/hd/manifest. */
	static class Manifest
	{
		String version;
		String sha256;
		JsonElement pluginClass;
		long size;

		List<String> pluginClasses()
		{
			List<String> names = new ArrayList<>();
			if (pluginClass == null || pluginClass.isJsonNull())
			{
				return names;
			}
			if (pluginClass.isJsonArray())
			{
				JsonArray array = pluginClass.getAsJsonArray();
				for (JsonElement e : array)
				{
					names.add(e.getAsString().trim());
				}
			}
			else
			{
				for (String name : pluginClass.getAsString().split(","))
				{
					if (!name.trim().isEmpty())
					{
						names.add(name.trim());
					}
				}
			}
			return names;
		}

		boolean valid()
		{
			return version != null && sha256 != null && sha256.matches("[0-9a-fA-F]{64}") && !pluginClasses().isEmpty();
		}
	}

	// worker thread
	private void install(int gen)
	{
		File jar;
		Manifest manifest;
		try
		{
			manifest = fetchManifest();
			jar = jarFor(manifest);
			if (!jar.isFile() || !sha256(jar).equalsIgnoreCase(manifest.sha256))
			{
				download(manifest, jar, gen);
			}
			Files.write(CACHED_MANIFEST.toPath(), gson.toJson(manifest).getBytes(StandardCharsets.UTF_8));
			removeOtherVersions(jar);
		}
		catch (StaleException e)
		{
			return;
		}
		catch (Exception e)
		{
			// The server can't be reached (or sent something wrong): use the copy from last time, if any.
			Manifest cached = cachedManifest();
			File cachedJar = cached == null ? null : jarFor(cached);
			if (cachedJar != null && cachedJar.isFile() && sha256Quiet(cachedJar).equalsIgnoreCase(cached.sha256))
			{
				log.info("OldBlood HD: using the saved copy {} ({})", cached.version, e.getMessage());
				chat("OldBlood HD couldn't check for an update (" + e.getMessage() + "), so it uses the copy you already have.");
				manifest = cached;
				jar = cachedJar;
			}
			else
			{
				log.warn("OldBlood HD: download failed", e);
				fail(gen, "OldBlood HD could not be downloaded, so it stays off.\n\n" + reason(e));
				return;
			}
		}

		final File loadJar = jar;
		final Manifest loadManifest = manifest;
		SwingUtilities.invokeLater(() -> load(gen, loadJar, loadManifest));
	}

	private Manifest fetchManifest() throws IOException
	{
		Request request = new Request.Builder().url(OldBlood.api("hd/manifest")).build();
		try (Response response = okHttpClient.newCall(request).execute())
		{
			if (response.code() == 404)
			{
				throw new IOException("the server has no HD download yet");
			}
			if (!response.isSuccessful() || response.body() == null)
			{
				throw new IOException("the server answered " + response.code());
			}
			Manifest manifest = gson.fromJson(response.body().charStream(), Manifest.class);
			if (manifest == null || !manifest.valid())
			{
				throw new IOException("the server's HD manifest is incomplete");
			}
			return manifest;
		}
	}

	private Manifest cachedManifest()
	{
		try
		{
			Manifest m = gson.fromJson(new String(Files.readAllBytes(CACHED_MANIFEST.toPath()), StandardCharsets.UTF_8), Manifest.class);
			return m != null && m.valid() ? m : null;
		}
		catch (Exception e)
		{
			return null;
		}
	}

	static File jarFor(Manifest manifest)
	{
		String version = manifest.version.replaceAll("[^A-Za-z0-9._-]", "_");
		return new File(HD_DIR, "oldblood-hd-" + version + ".jar");
	}

	private void download(Manifest manifest, File jar, int gen) throws IOException, StaleException
	{
		HD_DIR.mkdirs();
		File tmp = new File(HD_DIR, jar.getName() + ".part");
		Request request = new Request.Builder().url(OldBlood.api("hd/jar")).build();
		SwingUtilities.invokeLater(() -> showProgress(gen));
		try (Response response = okHttpClient.newCall(request).execute())
		{
			ResponseBody body = response.body();
			if (!response.isSuccessful() || body == null)
			{
				throw new IOException("the server answered " + response.code());
			}
			long total = body.contentLength() > 0 ? body.contentLength() : manifest.size;
			MessageDigest digest = sha256Digest();
			try (InputStream in = body.byteStream(); OutputStream out = Files.newOutputStream(tmp.toPath()))
			{
				byte[] buf = new byte[64 * 1024];
				long done = 0;
				int n;
				while ((n = in.read(buf)) != -1)
				{
					if (generation.get() != gen)
					{
						throw new StaleException();
					}
					out.write(buf, 0, n);
					digest.update(buf, 0, n);
					done += n;
					final long d = done;
					SwingUtilities.invokeLater(() -> updateProgress(gen, d, total));
				}
			}
			String got = hex(digest.digest());
			if (!got.equalsIgnoreCase(manifest.sha256))
			{
				throw new IOException("the download was damaged (its SHA-256 doesn't match the server's)");
			}
			Files.move(tmp.toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING);
			log.info("OldBlood HD {} downloaded to {}", manifest.version, jar);
		}
		finally
		{
			Files.deleteIfExists(tmp.toPath());
			SwingUtilities.invokeLater(this::closeProgress);
		}
	}

	private static void removeOtherVersions(File keep)
	{
		File[] files = HD_DIR.listFiles((dir, name) -> name.startsWith("oldblood-hd-") && name.endsWith(".jar"));
		if (files == null)
		{
			return;
		}
		for (File f : files)
		{
			if (!f.equals(keep) && !f.delete())
			{
				log.debug("unable to delete old HD version {}", f);
			}
		}
	}

	// EDT
	private void load(int gen, File jar, Manifest manifest)
	{
		if (generation.get() != gen || !hdPlugins.isEmpty())
		{
			return;
		}
		List<Plugin> loaded = new ArrayList<>();
		HdClassLoader cl = null;
		try
		{
			cl = new HdClassLoader(jar.toURI().toURL());
			List<Class<?>> classes = new ArrayList<>();
			for (String name : manifest.pluginClasses())
			{
				classes.add(cl.loadClass(name));
			}
			loaded = pluginManager.loadPlugins(classes, null);
			pluginManager.loadDefaultPluginConfiguration(loaded);
			for (Plugin p : loaded)
			{
				pluginManager.setPluginEnabled(p, true);
				pluginManager.startPlugin(p);
			}
		}
		catch (ThreadDeath e)
		{
			throw e;
		}
		catch (Throwable e)
		{
			log.warn("OldBlood HD: unable to start the HD plugin", e);
			hdPlugins = loaded;
			loader = cl;
			unload();
			fail(gen, "OldBlood HD was downloaded but could not start, so it stays off.\n\n" + reason(e));
			return;
		}
		hdPlugins = loaded;
		loader = cl;
		log.info("OldBlood HD {} is on ({} from {})", manifest.version, manifest.pluginClasses(), jar.getName());
		eventBus.post(new ExternalPluginsChanged());
		chat("OldBlood HD " + manifest.version + " is on.");
	}

	// EDT
	private void unload()
	{
		for (Plugin p : hdPlugins)
		{
			try
			{
				pluginManager.stopPlugin(p);
			}
			catch (Exception e)
			{
				log.warn("OldBlood HD: unable to stop {}", p.getClass().getName(), e);
			}
			pluginManager.remove(p);
		}
		boolean had = !hdPlugins.isEmpty();
		if (had)
		{
			log.info("OldBlood HD is off (the downloaded file stays in {})", HD_DIR);
		}
		hdPlugins = new ArrayList<>();
		if (loader != null)
		{
			// Stopping the HD plugin only queues its clean-up on the client thread, and the clean-up still loads
			// classes from the jar. Close the jar behind it in the same queue: closed here, the clean-up died
			// halfway, HD stayed on the screen and none of its memory was freed.
			final HdClassLoader closing = loader;
			clientThread.invokeLater(() ->
			{
				try
				{
					closing.close();
				}
				catch (IOException e)
				{
					log.debug("unable to close the HD class loader", e);
				}
			});
			loader = null;
		}
		if (had)
		{
			eventBus.post(new ExternalPluginsChanged());
		}
	}

	/** Tells the player what went wrong and switches OldBlood HD back off. */
	private void fail(int gen, String message)
	{
		SwingUtilities.invokeLater(() ->
		{
			closeProgress();
			if (generation.get() != gen)
			{
				return; // switched off meanwhile
			}
			try
			{
				pluginManager.setPluginEnabled(this, false);
				pluginManager.stopPlugin(this);
			}
			catch (Exception e)
			{
				log.warn("unable to switch OldBlood HD off", e);
			}
			chat("OldBlood HD could not be switched on. It stays off.");
			JOptionPane.showMessageDialog(null, message, "OldBlood HD", JOptionPane.WARNING_MESSAGE);
		});
	}

	private void chat(String message)
	{
		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(message)
			.build());
	}

	// EDT
	private void showProgress(int gen)
	{
		if (generation.get() != gen || progress != null)
		{
			return;
		}
		progress = new HdProgressWindow();
		progress.setVisible(true);
	}

	// EDT
	private void updateProgress(int gen, long done, long total)
	{
		if (progress != null && generation.get() == gen)
		{
			progress.update(done, total);
		}
	}

	// EDT
	private void closeProgress()
	{
		if (progress != null)
		{
			progress.dispose();
			progress = null;
		}
	}

	private static String reason(Throwable e)
	{
		String message = e.getMessage();
		if (message == null || message.isEmpty())
		{
			message = e.getClass().getSimpleName();
		}
		return "Reason: " + message;
	}

	static String sha256(File file) throws IOException
	{
		MessageDigest digest = sha256Digest();
		try (InputStream in = Files.newInputStream(file.toPath()))
		{
			byte[] buf = new byte[64 * 1024];
			int n;
			while ((n = in.read(buf)) != -1)
			{
				digest.update(buf, 0, n);
			}
		}
		return hex(digest.digest());
	}

	private static String sha256Quiet(File file)
	{
		try
		{
			return sha256(file);
		}
		catch (IOException e)
		{
			return "";
		}
	}

	private static MessageDigest sha256Digest()
	{
		try
		{
			return MessageDigest.getInstance("SHA-256");
		}
		catch (NoSuchAlgorithmException e)
		{
			throw new IllegalStateException(e);
		}
	}

	private static String hex(byte[] bytes)
	{
		StringBuilder s = new StringBuilder(bytes.length * 2);
		for (byte b : bytes)
		{
			s.append(String.format(Locale.ROOT, "%02x", b));
		}
		return s.toString();
	}

	/** The player switched OldBlood HD off (or on and off again) while it was downloading. */
	private static class StaleException extends Exception
	{
	}
}
