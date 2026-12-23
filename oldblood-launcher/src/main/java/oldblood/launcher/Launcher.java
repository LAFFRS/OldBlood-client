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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowListener;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;

/**
 * OldBlood.jar: the small launcher players download. It asks the OldBlood server (the one
 * oldblood.host setting, bundled from runelite-client/oldblood.properties, or -Doldblood.host=...)
 * for bootstrap.json, downloads the client jars that are new or changed into
 * .oldblood/repository (each checked against its SHA-256), and starts the client.
 * When the server can't be reached it starts the copy it has, if it has a complete one.
 *
 * It also keeps itself up to date: bootstrap.json's "launcher" entry is the published OldBlood.jar's
 * SHA-256. When that differs from this jar, the new one is downloaded (and checked) into
 * .oldblood/launcher and started with --oldblood-replace; this one closes, and the new one
 * copies itself over the old OldBlood.jar (Windows keeps a running jar locked, so it waits for this
 * one to close first), then carries on as usual. Any failure here just keeps the current launcher.
 *
 * Before the client is downloaded it asks which client to start, in a box in its own window:
 * the Standard Client (this one, everything below) or the Custom Client (Alpha Release), OldBlood's
 * optional 3D client for 64-bit Windows, see {@link CustomClient}. "Remember my choice" keeps the
 * answer in .oldblood/launcher.properties; "Change client" in the window, or starting with --choose,
 * brings the box back. Closing the box, or anything going wrong with the Custom client, means Standard.
 */
public final class Launcher
{
	/** From the jar's manifest (oldblood-launcher/build.gradle.kts). */
	static final String VERSION = Launcher.class.getPackage().getImplementationVersion() == null
		? "dev" : Launcher.class.getPackage().getImplementationVersion();
	/** Launcher-only arguments a launcher gives the new launcher it starts after updating itself. */
	private static final String REPLACE_ARG = "--oldblood-replace=";
	private static final String WAIT_ARG = "--oldblood-wait=";
	/** Asks which client to start even when a choice is remembered. Not passed on to the client. */
	private static final String CHOOSE_ARG = "--choose";

	/** -Doldblood.home=folder keeps everything (the client's .oldblood too) in that folder: a portable install or a test. */
	private static final String HOME = System.getProperty("oldblood.home", System.getProperty("user.home"));
	/**
	 * OldBlood's own folder, shared with the client (RuneLite.RUNELITE_DIR): never the player's real
	 * RuneLite folder (~/.runelite), so nothing from RuneLite comes across.
	 */
	static final String DIR_NAME = ".oldblood";
	static final File DIR = new File(HOME, DIR_NAME);
	private static final File REPO = new File(DIR, "repository");
	private static final File SAVED_BOOTSTRAP = new File(DIR, "bootstrap.json");
	/** New launchers, downloaded and checked, before they take OldBlood.jar's place. */
	private static final File LAUNCHERS = new File(DIR, "launcher");
	private static final File LOG = new File(DIR, "launcher.log");
	/** The launcher's own settings: the remembered client (ClientChoice). */
	private static final File SETTINGS = new File(DIR, "launcher.properties");
	/** Where the Custom client's OldBlood.exe is kept. */
	private static final File CUSTOM = new File(DIR, "custom");

	private static JFrame frame;
	private static JLabel label;
	private static JProgressBar bar;
	private static JPanel progress;
	/** "Change client" in the window, shown while a remembered choice is being followed. */
	private static JButton change;
	private static volatile boolean changeAsked;

	private Launcher()
	{
	}

	public static void main(String[] args)
	{
		try
		{
			run(args);
		}
		catch (Throwable t)
		{
			String message = t.getMessage() == null ? t.toString() : t.getMessage();
			JOptionPane.showMessageDialog(frame, "OldBlood could not start:\n" + message, "OldBlood", JOptionPane.ERROR_MESSAGE);
			System.exit(1);
		}
	}

	private static void run(String[] allArgs) throws Exception
	{
		String replace = null;
		long waitFor = -1;
		boolean choose = false;
		List<String> passOn = new ArrayList<>();
		for (String arg : allArgs)
		{
			if (arg.startsWith(REPLACE_ARG))
			{
				replace = arg.substring(REPLACE_ARG.length());
			}
			else if (arg.startsWith(WAIT_ARG))
			{
				waitFor = Long.parseLong(arg.substring(WAIT_ARG.length()));
			}
			else if (arg.equals(CHOOSE_ARG))
			{
				choose = true;
			}
			else
			{
				passOn.add(arg);
			}
		}
		String[] args = passOn.toArray(new String[0]);

		String spec = System.getProperty("java.specification.version", "1.8");
		int major = spec.startsWith("1.") ? 8 : Integer.parseInt(spec.split("\\.")[0]);
		if (major < 11)
		{
			JOptionPane.showMessageDialog(null, "OldBlood needs Java 11 or newer (17 or 21 recommended). This PC has Java " + spec + ".\n\n"
				+ "Install \"Temurin 21 (JRE)\" from https://adoptium.net and then open OldBlood.jar again.",
				"OldBlood", JOptionPane.WARNING_MESSAGE);
			System.exit(1);
		}

		Properties bundled = new Properties();
		try (InputStream in = Launcher.class.getResourceAsStream("/oldblood.properties"))
		{
			if (in != null)
			{
				bundled.load(in);
			}
		}
		String host = setting("oldblood.host", bundled, "oldblood.duckdns.org");
		String httpPort = setting("oldblood.httpPort", bundled, "43705");
		String base = "http://" + (host.indexOf(':') >= 0 && !host.startsWith("[") ? "[" + host + "]" : host) + ":" + httpPort;

		SwingUtilities.invokeAndWait(Launcher::window);
		REPO.mkdirs();
		if (replace != null)
		{
			finishSelfUpdate(new File(replace), waitFor);
		}

		Map<String, Object> boot;
		boolean online;
		try
		{
			status("Checking for updates...");
			byte[] data = fetchTo(base + "/api/client-files/bootstrap", -1, -1);
			boot = asMap(Json.parse(new String(data, StandardCharsets.UTF_8)));
			online = true;
		}
		catch (Exception offline)
		{
			if (!SAVED_BOOTSTRAP.isFile())
			{
				throw new Exception("Cannot reach the OldBlood server at " + host + ".\n"
					+ "Check your internet connection, or try again later.\n\n(" + offline.getMessage() + ")");
			}
			boot = asMap(Json.parse(new String(Files.readAllBytes(SAVED_BOOTSTRAP.toPath()), StandardCharsets.UTF_8)));
			online = false;
		}

		if (online && replace == null)
		{
			selfUpdate(boot, base, args, choose); // returns only when this launcher is the one to carry on
		}

		// Standard or Custom client? Asked by the newest launcher, so after the update above.
		if (chooseClient(choose, customAddress(bundled, boot)))
		{
			System.exit(0); // the Custom client is running
		}

		List<Map<String, Object>> artifacts = new ArrayList<>();
		for (Object o : asList(boot.get("artifacts")))
		{
			Map<String, Object> a = asMap(o);
			String name = String.valueOf(a.get("name"));
			if (!name.matches("[A-Za-z0-9._+-]+\\.jar"))
			{
				throw new Exception("The server's file list names a bad file: " + name);
			}
			artifacts.add(a);
		}
		if (artifacts.isEmpty())
		{
			throw new Exception("The server has no client to download yet.");
		}

		// What needs downloading: anything missing or whose size or SHA-256 differs.
		List<Map<String, Object>> needed = new ArrayList<>();
		long neededBytes = 0;
		status("Checking files...");
		for (Map<String, Object> a : artifacts)
		{
			File f = new File(REPO, (String) a.get("name"));
			long size = ((Number) a.get("size")).longValue();
			if (!f.isFile() || f.length() != size || !sha256(f).equalsIgnoreCase(String.valueOf(a.get("sha256"))))
			{
				needed.add(a);
				neededBytes += size;
			}
		}
		if (!needed.isEmpty() && !online)
		{
			throw new Exception("Cannot reach the OldBlood server at " + host + " to finish downloading the game.\n"
				+ "Check your internet connection, or try again later.");
		}

		long done = 0;
		for (Map<String, Object> a : needed)
		{
			String name = (String) a.get("name");
			status("Downloading the game... " + percent(done, neededBytes) + "%");
			byte[] data = fetchTo(base + "/api/client-files/repository/" + name, done, neededBytes);
			if (!hex(MessageDigest.getInstance("SHA-256").digest(data)).equalsIgnoreCase(String.valueOf(a.get("sha256"))))
			{
				throw new Exception("The download of " + name + " was damaged. Please try again.");
			}
			File tmp = new File(REPO, name + ".part");
			Files.write(tmp.toPath(), data);
			Files.move(tmp.toPath(), new File(REPO, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
			done += data.length;
		}

		if (online)
		{
			Files.write(SAVED_BOOTSTRAP.toPath(), toJson(boot).getBytes(StandardCharsets.UTF_8));
			// Old versions of jars the client no longer uses.
			Set<String> keep = new HashSet<>();
			for (Map<String, Object> a : artifacts)
			{
				keep.add((String) a.get("name"));
			}
			File[] files = REPO.listFiles();
			if (files != null)
			{
				for (File f : files)
				{
					if (!keep.contains(f.getName()))
					{
						f.delete();
					}
				}
			}
		}

		status("Starting OldBlood...");
		startClient(boot, artifacts, host, httpPort, args);
	}

	/**
	 * If the server's launcher differs from this one: fetch it (or reuse a checked copy), start it with
	 * --oldblood-replace=this jar, and close. Returns when this launcher should carry on: it is up to
	 * date, it isn't running from a jar, or anything went wrong (logged in launcher.log).
	 */
	private static void selfUpdate(Map<String, Object> boot, String base, String[] args, boolean choose)
	{
		try
		{
			if (!(boot.get("launcher") instanceof Map))
			{
				return;
			}
			String want = String.valueOf(asMap(boot.get("launcher")).get("sha256")).toLowerCase();
			File self = selfJar();
			if (!want.matches("[0-9a-f]{64}") || self == null)
			{
				return;
			}
			if (sha256(self).equals(want))
			{
				deleteStaged(null);
				return;
			}

			LAUNCHERS.mkdirs();
			File staged = new File(LAUNCHERS, "OldBlood-" + want.substring(0, 16) + ".jar");
			if (!staged.isFile() || !sha256(staged).equals(want))
			{
				status("Updating the launcher...");
				byte[] data = fetchTo(base + "/api/client-files/launcher", -1, -1);
				if (!hex(MessageDigest.getInstance("SHA-256").digest(data)).equals(want))
				{
					log("launcher update skipped: the downloaded OldBlood.jar doesn't match bootstrap.json");
					return;
				}
				File tmp = new File(LAUNCHERS, staged.getName() + ".part");
				Files.write(tmp.toPath(), data);
				Files.move(tmp.toPath(), staged.toPath(), StandardCopyOption.REPLACE_EXISTING);
			}
			deleteStaged(staged);

			List<String> command = new ArrayList<>();
			command.add(javaExe().getAbsolutePath());
			for (String key : System.getProperties().stringPropertyNames())
			{
				if (key.startsWith("oldblood."))
				{
					command.add("-D" + key + "=" + System.getProperty(key));
				}
			}
			command.add("-jar");
			command.add(staged.getAbsolutePath());
			command.add(REPLACE_ARG + self.getAbsolutePath());
			command.add(WAIT_ARG + ProcessHandle.current().pid());
			for (String arg : args)
			{
				command.add(arg);
			}
			if (choose || changeAsked)
			{
				command.add(CHOOSE_ARG);
			}
			new ProcessBuilder(command).directory(DIR).redirectErrorStream(true)
				.redirectOutput(ProcessBuilder.Redirect.appendTo(LOG)).start();
			log("launcher " + VERSION + " (" + self + ") is out of date: started the new one, " + staged.getName());
			SwingUtilities.invokeLater(() -> frame.dispose());
			System.exit(0);
		}
		catch (Exception e)
		{
			log("launcher update skipped: " + e);
		}
	}

	/**
	 * Where the Custom client's OldBlood.exe is downloaded from: -Doldblood.customUrl, else the bundled
	 * oldblood.properties, else the server's bootstrap.json ("custom": {"url": ...}). Null when none is
	 * set: the Custom client is then only offered where it is installed already.
	 */
	private static String customAddress(Properties bundled, Map<String, Object> boot)
	{
		String address = setting("oldblood.customUrl", bundled, "");
		if (address.isEmpty() && boot.get("custom") instanceof Map)
		{
			Object url = ((Map<?, ?>) boot.get("custom")).get("url");
			address = url == null ? "" : url.toString();
		}
		return address.isEmpty() ? null : address;
	}

	/**
	 * Asks which client to start, or follows the remembered choice, and starts the Custom client when
	 * that is it. Returns true when the Custom client is running, false to go on with the Standard one.
	 */
	private static boolean chooseClient(boolean choose, String address) throws Exception
	{
		String godot = System.getenv("OLDBLOOD_HOME");
		if (godot == null && System.getenv("LOCALAPPDATA") != null)
		{
			godot = new File(System.getenv("LOCALAPPDATA"), "OldBloodGodot").getPath();
		}
		String envArch = System.getenv("PROCESSOR_ARCHITEW6432") != null ? System.getenv("PROCESSOR_ARCHITEW6432") : System.getenv("PROCESSOR_ARCHITECTURE");
		CustomClient custom = new CustomClient(
			CustomClient.isWindows64(System.getProperty("os.name"), System.getProperty("os.arch"), envArch),
			CUSTOM, godot == null ? null : new File(godot), address, Launcher::fetchQuietly, Launcher::startCustom);

		String remembered = ClientChoice.remembered(SETTINGS);
		if (!choose && !changeAsked && ClientChoice.CUSTOM.equals(remembered) && custom.unavailable() == null)
		{
			// the Custom client starts at once: leave a moment to press "Change client"
			status("Starting the Custom Client...");
			for (int i = 0; i < 20 && !changeAsked; i++)
			{
				Thread.sleep(100);
			}
		}
		Window box = new Window();
		boolean started = ClientChoice.decide(SETTINGS, choose || changeAsked, custom, box);
		box.done();
		if (started)
		{
			log("started the Custom client: " + custom.exe());
		}
		return started;
	}

	/** Like fetchTo, without the progress bar, with a size limit, and with errors that don't name the address. */
	private static byte[] fetchQuietly(String url, int most) throws IOException
	{
		HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
		c.setConnectTimeout(10000);
		c.setReadTimeout(30000);
		c.setRequestProperty("User-Agent", "OldBlood-launcher/" + VERSION);
		c.setUseCaches(false);
		int code;
		try
		{
			code = c.getResponseCode();
		}
		catch (IOException e)
		{
			throw new IOException("no answer (" + e.getClass().getSimpleName() + ")");
		}
		if (code != 200)
		{
			throw new IOException("the server answered " + code);
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (InputStream in = c.getInputStream())
		{
			byte[] buf = new byte[65536];
			int n;
			while ((n = in.read(buf)) > 0)
			{
				out.write(buf, 0, n);
				if (out.size() > most)
				{
					throw new IOException("the file is too big");
				}
			}
		}
		return out.toByteArray();
	}

	/** Starts the Custom client's OldBlood.exe. False when it closed straight away with an error. */
	private static boolean startCustom(File exe) throws IOException
	{
		Process p = new ProcessBuilder(exe.getAbsolutePath()).directory(exe.getAbsoluteFile().getParentFile()).start();
		try
		{
			if (p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() != 0)
			{
				log("the Custom client's OldBlood.exe closed at once with code " + p.exitValue());
				return false;
			}
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
		}
		return true;
	}

	/** The choosing box, shown in the launcher's window in place of the progress bar. */
	private static final class Window implements ClientChoice.Box
	{
		private final LinkedBlockingQueue<ClientChoice.Answer> answers = new LinkedBlockingQueue<>();
		private ChooserPanel panel;
		private WindowListener closing;

		@Override
		public ClientChoice.Answer ask(String problem, String noCustom, boolean ticked)
		{
			try
			{
				answers.clear();
				SwingUtilities.invokeAndWait(() ->
				{
					if (panel == null)
					{
						panel = new ChooserPanel(answers::offer);
						closing = new WindowAdapter()
						{
							@Override
							public void windowClosing(WindowEvent e)
							{
								answers.offer(ClientChoice.Answer.CLOSED); // closing the box = the Standard client
							}
						};
						frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
						frame.addWindowListener(closing);
						frame.setContentPane(panel);
					}
					panel.offer(problem, noCustom, ticked);
					fit();
					panel.standard.requestFocusInWindow();
					frame.toFront();
				});
				return answers.take();
			}
			catch (Exception e)
			{
				log("the choosing box could not be shown: " + e);
				return ClientChoice.Answer.CLOSED;
			}
		}

		@Override
		public void working(String text)
		{
			SwingUtilities.invokeLater(() ->
			{
				if (panel != null)
				{
					panel.working(text);
					fit();
				}
				else
				{
					label.setText(text);
				}
			});
		}

		/** Back to the progress bar, for the Standard client's download and start. */
		void done()
		{
			SwingUtilities.invokeLater(() ->
			{
				change.setVisible(false);
				if (panel != null)
				{
					frame.removeWindowListener(closing);
					frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
					frame.setContentPane(progress);
					fit();
				}
			});
		}

		private static void fit()
		{
			frame.pack();
			frame.setLocationRelativeTo(null);
		}
	}

	/** In the new launcher: once the old one has closed, put this jar where the old OldBlood.jar is. */
	private static void finishSelfUpdate(File target, long oldPid)
	{
		status("Updating the launcher...");
		try
		{
			if (oldPid > 0)
			{
				ProcessHandle.of(oldPid).ifPresent(old ->
				{
					try
					{
						old.onExit().get(30, TimeUnit.SECONDS);
					}
					catch (Exception stillRunning)
					{
						// try anyway; the copy below retries
					}
				});
			}
			File self = selfJar();
			if (self == null)
			{
				return;
			}
			File tmp = new File(target.getAbsoluteFile().getParentFile(), target.getName() + ".new");
			IOException last = null;
			for (int attempt = 0; attempt < 20; attempt++)
			{
				try
				{
					Files.copy(self.toPath(), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
					Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
					log("launcher updated to " + VERSION + ": " + target);
					return;
				}
				catch (IOException e)
				{
					last = e;
					Thread.sleep(500);
				}
			}
			tmp.delete();
			log("could not replace " + target + " (" + last + "); this start uses the new launcher anyway");
		}
		catch (Exception e)
		{
			log("could not replace " + target + ": " + e);
		}
	}

	/** Deletes downloaded launchers in .oldblood/launcher except keep (when not null). */
	private static void deleteStaged(File keep)
	{
		File[] files = LAUNCHERS.listFiles();
		if (files != null)
		{
			for (File f : files)
			{
				if (keep == null || !f.getName().equals(keep.getName()))
				{
					f.delete();
				}
			}
		}
	}

	/** The jar this launcher runs from, or null (e.g. started from a classes folder). */
	private static File selfJar()
	{
		try
		{
			File f = new File(Launcher.class.getProtectionDomain().getCodeSource().getLocation().toURI());
			return f.isFile() && f.getName().toLowerCase().endsWith(".jar") ? f : null;
		}
		catch (Exception e)
		{
			return null;
		}
	}

	private static void log(String text)
	{
		try
		{
			DIR.mkdirs();
			Files.write(LOG.toPath(), (LocalDateTime.now().withNano(0) + " " + text + System.lineSeparator()).getBytes(StandardCharsets.UTF_8),
				StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		}
		catch (IOException ignored)
		{
			// logging must never stop the game starting
		}
	}

	private static File javaExe()
	{
		String bin = System.getProperty("java.home") + File.separator + "bin" + File.separator;
		File java = new File(bin + "javaw.exe");
		if (!java.isFile())
		{
			java = new File(bin + "java.exe");
		}
		if (!java.isFile())
		{
			java = new File(bin + "java");
		}
		return java;
	}

	private static void startClient(Map<String, Object> boot, List<Map<String, Object>> artifacts, String host, String httpPort, String[] launcherArgs) throws Exception
	{
		File java = javaExe();

		StringBuilder cp = new StringBuilder();
		for (Map<String, Object> a : artifacts)
		{
			if (cp.length() > 0)
			{
				cp.append(File.pathSeparatorChar);
			}
			cp.append(new File(REPO, (String) a.get("name")).getAbsolutePath());
		}

		List<String> command = new ArrayList<>();
		command.add(java.getAbsolutePath());
		for (Object o : asList(boot.get("jvmArgs")))
		{
			command.add(String.valueOf(o));
		}
		command.add("-Doldblood.host=" + host);
		command.add("-Doldblood.httpPort=" + httpPort);
		if (System.getProperty("oldblood.home") != null)
		{
			command.add("-Duser.home=" + HOME);
		}
		for (String key : System.getProperties().stringPropertyNames())
		{
			// other oldblood.* settings given to the launcher (test overrides) go to the client too
			if (key.startsWith("oldblood.") && !key.equals("oldblood.host") && !key.equals("oldblood.httpPort") && !key.equals("oldblood.home"))
			{
				command.add("-D" + key + "=" + System.getProperty(key));
			}
		}
		command.add("-Drunelite.launcher.version=OldBlood-" + VERSION);
		command.add("-cp");
		command.add(cp.toString());
		command.add(String.valueOf(boot.get("mainClass")));
		for (Object o : asList(boot.get("clientArgs")))
		{
			command.add(String.valueOf(o));
		}
		for (String arg : launcherArgs)
		{
			command.add(arg); // e.g. --safe-mode
		}

		File log = new File(DIR, "client-start.log");
		Process game = new ProcessBuilder(command).directory(DIR)
			.redirectErrorStream(true).redirectOutput(log).start();
		// If the game dies straight away, say why instead of vanishing.
		if (game.waitFor(15, TimeUnit.SECONDS))
		{
			String out = new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8);
			String tail = out.length() > 900 ? out.substring(out.length() - 900) : out;
			String why = out.contains("UnsupportedClassVersionError")
				? "This PC's Java is too old. Install \"Temurin 21 (JRE)\" from https://adoptium.net and try again.\n\n" : "";
			throw new Exception("The game closed while starting (code " + game.exitValue() + ").\n\n" + why + tail
				+ "\n\nFull details: " + log.getAbsolutePath());
		}
		System.exit(0);
	}

	private static String setting(String key, Properties bundled, String fallback)
	{
		String v = System.getProperty(key);
		if (v == null || v.trim().isEmpty())
		{
			v = bundled.getProperty(key);
		}
		return v == null || v.trim().isEmpty() ? fallback : v.trim();
	}

	/** Downloads url; when total > 0 the progress bar shows (before + this file's bytes) of total. */
	private static byte[] fetchTo(String url, long before, long total) throws IOException
	{
		HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
		c.setConnectTimeout(10000);
		c.setReadTimeout(30000);
		c.setRequestProperty("User-Agent", "OldBlood-launcher/" + VERSION);
		c.setUseCaches(false);
		int code = c.getResponseCode();
		if (code != 200)
		{
			throw new IOException("the server answered " + code + " for " + url);
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, (int) Math.min(Integer.MAX_VALUE, c.getContentLengthLong())));
		try (InputStream in = c.getInputStream())
		{
			byte[] buf = new byte[65536];
			int n;
			long got = 0;
			while ((n = in.read(buf)) > 0)
			{
				out.write(buf, 0, n);
				got += n;
				if (total > 0)
				{
					final int permille = (int) Math.min(1000, (before + got) * 1000 / total);
					final String text = "Downloading the game... " + percent(before + got, total) + "%";
					SwingUtilities.invokeLater(() ->
					{
						bar.setIndeterminate(false);
						bar.setValue(permille);
						label.setText(text);
					});
				}
			}
		}
		return out.toByteArray();
	}

	private static String sha256(File f) throws Exception
	{
		MessageDigest d = MessageDigest.getInstance("SHA-256");
		try (InputStream in = Files.newInputStream(f.toPath()))
		{
			byte[] buf = new byte[65536];
			int n;
			while ((n = in.read(buf)) > 0)
			{
				d.update(buf, 0, n);
			}
		}
		return hex(d.digest());
	}

	private static String hex(byte[] b)
	{
		StringBuilder s = new StringBuilder();
		for (byte x : b)
		{
			s.append(String.format("%02x", x));
		}
		return s.toString();
	}

	/** Whole-number percentage of done out of total, 0 to 100; the launcher never shows sizes. */
	private static int percent(long done, long total)
	{
		return total <= 0 ? 0 : (int) Math.min(100, Math.max(0, done * 100 / total));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asMap(Object o) throws IOException
	{
		if (!(o instanceof Map))
		{
			throw new IOException("the server's file list is not in the expected form");
		}
		return (Map<String, Object>) o;
	}

	@SuppressWarnings("unchecked")
	private static List<Object> asList(Object o)
	{
		return o instanceof List ? (List<Object>) o : new ArrayList<>();
	}

	/** Writes the values Json parses back out (numbers that are whole stay whole). */
	private static String toJson(Object o)
	{
		if (o == null)
		{
			return "null";
		}
		if (o instanceof Map)
		{
			StringBuilder b = new StringBuilder("{");
			for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet())
			{
				if (b.length() > 1)
				{
					b.append(',');
				}
				b.append(toJson(String.valueOf(e.getKey()))).append(':').append(toJson(e.getValue()));
			}
			return b.append('}').toString();
		}
		if (o instanceof List)
		{
			StringBuilder b = new StringBuilder("[");
			for (Object v : (List<?>) o)
			{
				if (b.length() > 1)
				{
					b.append(',');
				}
				b.append(toJson(v));
			}
			return b.append(']').toString();
		}
		if (o instanceof Double)
		{
			double d = (Double) o;
			return d == Math.rint(d) && Math.abs(d) < 1e15 ? Long.toString((long) d) : Double.toString(d);
		}
		if (o instanceof Boolean)
		{
			return o.toString();
		}
		String s = o.toString();
		StringBuilder b = new StringBuilder("\"");
		for (char c : s.toCharArray())
		{
			if (c == '"' || c == '\\')
			{
				b.append('\\').append(c);
			}
			else if (c < 0x20)
			{
				b.append(String.format("\\u%04x", (int) c));
			}
			else
			{
				b.append(c);
			}
		}
		return b.append('"').toString();
	}

	private static void window()
	{
		frame = new JFrame("OldBlood");
		label = new JLabel("Starting...");
		bar = new JProgressBar(0, 1000);
		bar.setIndeterminate(true);
		JPanel panel = new JPanel(new BorderLayout(0, 8));
		progress = panel;
		panel.setBorder(BorderFactory.createEmptyBorder(12, 14, 14, 14));
		panel.setBackground(new Color(16, 12, 11));
		label.setForeground(new Color(214, 190, 150));
		label.setHorizontalAlignment(JLabel.CENTER);
		try
		{
			frame.setIconImage(ImageIO.read(Launcher.class.getResource("/icon.png")));
			panel.add(new JLabel(new ImageIcon(ImageIO.read(Launcher.class.getResource("/banner.png")))), BorderLayout.NORTH);
		}
		catch (Exception noArt)
		{
			// run without pictures
		}
		panel.add(label, BorderLayout.CENTER);
		// With a remembered client the box is skipped; this small entry brings it back.
		change = new JButton("Change client");
		change.setContentAreaFilled(false);
		change.setBorderPainted(false);
		change.setFocusPainted(false);
		change.setMargin(new java.awt.Insets(0, 0, 0, 0));
		change.setForeground(new Color(170, 150, 122));
		change.setFont(change.getFont().deriveFont(11f));
		change.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		change.setToolTipText("Choose between the Standard Client and the Custom Client again");
		change.setVisible(ClientChoice.remembered(SETTINGS) != null);
		change.addActionListener(e ->
		{
			changeAsked = true;
			change.setEnabled(false);
			change.setText("You will be asked in a moment");
		});
		JPanel foot = new JPanel(new BorderLayout(0, 4));
		foot.setOpaque(false);
		foot.add(bar, BorderLayout.CENTER);
		JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
		right.setOpaque(false);
		right.add(change);
		foot.add(right, BorderLayout.SOUTH);
		panel.add(foot, BorderLayout.SOUTH);
		frame.setContentPane(panel);
		frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		frame.setResizable(false);
		frame.pack();
		frame.setLocationRelativeTo(null);
		frame.setVisible(true);
	}

	private static void status(String text)
	{
		SwingUtilities.invokeLater(() -> label.setText(text));
	}
}
