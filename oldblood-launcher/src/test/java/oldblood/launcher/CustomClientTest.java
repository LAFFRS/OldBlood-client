package oldblood.launcher;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class CustomClientTest
{
	private static final String ADDRESS = "https://files.example/secret/";
	private static final byte[] GOOD = "the real OldBlood.exe".getBytes(StandardCharsets.UTF_8);
	private static final byte[] NEWER = "a newer real OldBlood.exe".getBytes(StandardCharsets.UTF_8);
	private static final byte[] SWAPPED = "somebody else's program".getBytes(StandardCharsets.UTF_8);
	private static KeyPair ours;
	private static KeyPair theirs;

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private File dir;
	private File godotHome;
	private final Map<String, byte[]> site = new HashMap<>();
	private final List<String> fetched = new ArrayList<>();
	private final List<byte[]> started = new ArrayList<>();
	private boolean offline;
	private boolean startWorks = true;

	@BeforeClass
	public static void keys() throws Exception
	{
		KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
		g.initialize(2048);
		ours = g.generateKeyPair();
		theirs = g.generateKeyPair();
	}

	@Before
	public void before() throws Exception
	{
		dir = new File(folder.newFolder(), "custom");
		godotHome = folder.newFolder();
	}

	private CustomClient client(boolean windows64, String address) throws Exception
	{
		return new CustomClient(windows64, dir, godotHome, address,
			(url, most) ->
			{
				fetched.add(url);
				byte[] data = site.get(url);
				if (offline || data == null)
				{
					throw new IOException("no answer");
				}
				if (data.length > most)
				{
					throw new IOException("too big");
				}
				return data;
			},
			exe ->
			{
				started.add(Files.readAllBytes(exe.toPath()));
				if (!startWorks)
				{
					throw new IOException("CreateProcess error=5");
				}
				return true;
			},
			CustomClient.sha256(GOOD), ours.getPublic());
	}

	private static byte[] list(byte[] exe) throws Exception
	{
		return ("version 5\nrun engine/OldBlood.exe --path game\nlauncher " + CustomClient.sha256(exe) + " " + exe.length + " 10\nfile abc 1 game/x")
			.getBytes(StandardCharsets.UTF_8);
	}

	private static byte[] sign(byte[] list, KeyPair with) throws Exception
	{
		Signature s = Signature.getInstance("SHA256withRSA");
		s.initSign(with.getPrivate());
		s.update(list);
		return s.sign();
	}

	private void install(byte[] exe) throws Exception
	{
		dir.mkdirs();
		Files.write(new File(dir, CustomClient.EXE_NAME).toPath(), exe);
	}

	private byte[] installed() throws Exception
	{
		File f = new File(dir, CustomClient.EXE_NAME);
		return f.isFile() ? Files.readAllBytes(f.toPath()) : null;
	}

	@Test
	public void onlyOfferedOn64BitWindows() throws Exception
	{
		assertTrue(CustomClient.isWindows64("Windows 11", "amd64", "AMD64"));
		assertTrue("32-bit Java on 64-bit Windows", CustomClient.isWindows64("Windows 10", "x86", "AMD64"));
		assertFalse("32-bit Windows", CustomClient.isWindows64("Windows 10", "x86", "x86"));
		assertFalse(CustomClient.isWindows64("Windows 11", "aarch64", "ARM64"));
		assertFalse(CustomClient.isWindows64("Linux", "amd64", null));
		assertFalse(CustomClient.isWindows64("Mac OS X", "aarch64", null));

		site.put(ADDRESS + "OldBlood.exe", GOOD);
		CustomClient mac = client(false, ADDRESS);
		assertEquals(CustomClient.WINDOWS_ONLY, mac.unavailable());
		assertTrue(mac.start() != null);
		assertTrue("nothing fetched, nothing started", fetched.isEmpty() && started.isEmpty());
		assertNull(installed());
	}

	@Test
	public void notInstalledIsFetchedCheckedAndStarted() throws Exception
	{
		site.put(ADDRESS + "OldBlood.exe", GOOD);
		CustomClient c = client(true, "https://files.example/secret"); // the / is added
		assertNull(c.unavailable());
		assertNull(c.start());
		assertEquals(1, fetched.size());
		assertEquals(ADDRESS + "OldBlood.exe", fetched.get(0));
		assertArrayEquals(GOOD, installed());
		assertEquals(1, started.size());
		assertArrayEquals(GOOD, started.get(0));
		assertEquals("no half file left", 1, dir.list().length);
	}

	@Test
	public void alreadyInstalledStartsWithoutTheNetwork() throws Exception
	{
		install(GOOD);
		offline = true;
		assertNull(client(true, ADDRESS).start());
		assertTrue(fetched.isEmpty());
		assertEquals(1, started.size());

		// and with no address set at all
		assertNull(client(true, null).unavailable());
		assertNull(client(true, null).start());
		assertEquals(2, started.size());
	}

	@Test
	public void installedOneThatRenewedItselfIsBelievedThroughItsSignedList() throws Exception
	{
		install(NEWER);
		Files.write(new File(godotHome, "list.txt").toPath(), list(NEWER));
		Files.write(new File(godotHome, "list.sig").toPath(), sign(list(NEWER), ours));
		offline = true;
		assertNull(client(true, ADDRESS).start());
		assertTrue(fetched.isEmpty());
		assertArrayEquals(NEWER, started.get(0));
	}

	@Test
	public void swappedInstalledFileIsNeverRunAndIsReplaced() throws Exception
	{
		install(SWAPPED);
		// a list signed by somebody else does not make it ours
		Files.write(new File(godotHome, "list.txt").toPath(), list(SWAPPED));
		Files.write(new File(godotHome, "list.sig").toPath(), sign(list(SWAPPED), theirs));
		site.put(ADDRESS + "OldBlood.exe", GOOD);
		assertNull(client(true, ADDRESS).start());
		assertEquals(1, started.size());
		assertArrayEquals("only the fresh, checked one ran", GOOD, started.get(0));
		assertArrayEquals(GOOD, installed());
	}

	@Test
	public void swappedInstalledFileAndNoInternetStartsNothing() throws Exception
	{
		install(SWAPPED);
		offline = true;
		assertEquals(CustomClient.NO_DOWNLOAD, client(true, ADDRESS).start());
		assertTrue(started.isEmpty());
	}

	@Test
	public void downloadFails() throws Exception
	{
		offline = true;
		assertEquals(CustomClient.NO_DOWNLOAD, client(true, ADDRESS).start());
		assertTrue(started.isEmpty());
		assertNull(installed());
	}

	@Test
	public void wrongHashIsNotSavedAndNotStarted() throws Exception
	{
		site.put(ADDRESS + "OldBlood.exe", SWAPPED);
		assertEquals(CustomClient.NOT_GENUINE, client(true, ADDRESS).start());
		assertTrue(started.isEmpty());
		assertNull(installed());

		// nor with a list that names it but is signed with another key, or not signed at all
		site.put(ADDRESS + "list.txt", list(SWAPPED));
		site.put(ADDRESS + "list.sig", sign(list(SWAPPED), theirs));
		assertEquals(CustomClient.NOT_GENUINE, client(true, ADDRESS).start());
		site.put(ADDRESS + "list.sig", new byte[256]);
		assertEquals(CustomClient.NOT_GENUINE, client(true, ADDRESS).start());
		// nor with our signed list for another file
		site.put(ADDRESS + "list.txt", list(NEWER));
		site.put(ADDRESS + "list.sig", sign(list(NEWER), ours));
		assertEquals(CustomClient.NOT_GENUINE, client(true, ADDRESS).start());
		assertTrue(started.isEmpty());
		assertNull(installed());
	}

	@Test
	public void newerReleaseThanThePinnedOneIsBelievedThroughTheSignedList() throws Exception
	{
		site.put(ADDRESS + "OldBlood.exe", NEWER);
		site.put(ADDRESS + "list.txt", list(NEWER));
		site.put(ADDRESS + "list.sig", sign(list(NEWER), ours));
		assertNull(client(true, ADDRESS).start());
		assertArrayEquals(NEWER, started.get(0));
		assertArrayEquals(NEWER, installed());
	}

	@Test
	public void startFails() throws Exception
	{
		install(GOOD);
		startWorks = false;
		assertEquals(CustomClient.NO_START, client(true, ADDRESS).start());

		CustomClient closesAtOnce = new CustomClient(true, dir, godotHome, ADDRESS, (url, most) -> GOOD, exe -> false,
			CustomClient.sha256(GOOD), ours.getPublic());
		assertEquals(CustomClient.NO_START, closesAtOnce.start());
	}

	@Test
	public void theAddressBuiltIntoTheLauncherMakesTheCustomButtonWork() throws Exception
	{
		java.util.Properties bundled = new java.util.Properties();
		try (java.io.InputStream in = Launcher.class.getResourceAsStream("/oldblood.properties"))
		{
			assertTrue("oldblood.properties is bundled", in != null);
			bundled.load(in);
		}
		String address = Launcher.customAddress(bundled, new HashMap<>());
		assertTrue("oldblood.customUrl is set in oldblood.properties", address != null);
		assertEquals("https, one line, ending in /", address, CustomClient.usable(address));
		assertTrue(address.startsWith("https://"));
		// a PC that never had the Custom client: the button is live
		assertNull(client(true, address).unavailable());
		assertEquals(CustomClient.WINDOWS_ONLY, client(false, address).unavailable());
		// and what it would ask for comes from that address and nowhere else
		assertEquals(CustomClient.NO_DOWNLOAD, client(true, address).start());
		assertEquals(Arrays.asList(address + "OldBlood.exe"), fetched);
		assertTrue(started.isEmpty());
	}

	@Test
	public void noAddressAndNotInstalledIsNotOffered() throws Exception
	{
		assertEquals(CustomClient.NOT_YET, client(true, null).unavailable());
		assertEquals("plain http is no address", CustomClient.NOT_YET, client(true, "http://files.example/x/").unavailable());
		assertTrue(client(true, null).start() != null);
		assertTrue(fetched.isEmpty() && started.isEmpty());
		assertNull(CustomClient.usable("ftp://files.example/"));
		assertNull(CustomClient.usable("https:// spaced.example/"));
		assertEquals("http://127.0.0.1:8080/x/", CustomClient.usable("http://127.0.0.1:8080/x"));
		assertEquals("https://files.example/", CustomClient.usable(" https://files.example "));
	}

	@Test
	public void noAddressAndAnInstalledFileThatFailsItsCheckDoesNotBlameTheInternet() throws Exception
	{
		install(SWAPPED);
		CustomClient c = client(true, null);
		assertNull("a file is here, so the button is offered", c.unavailable());
		String line = c.start();
		assertEquals(CustomClient.NOT_GENUINE_HERE, line);
		assertFalse(line, line.toLowerCase().contains("internet") || line.toLowerCase().contains("download"));
		assertFalse("one line", line.contains("\n"));
		assertTrue("nothing fetched, nothing started", fetched.isEmpty() && started.isEmpty());
		assertArrayEquals("left as it was", SWAPPED, installed());
	}

	@Test
	public void aDownloadThatTakesTooLongIsGivenUpAndNeverStartsAnythingLater() throws Exception
	{
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch finished = new CountDownLatch(1);
		CustomClient slow = new CustomClient(true, dir, godotHome, ADDRESS,
			(url, most) ->
			{
				try
				{
					release.await();
				}
				catch (InterruptedException stopped)
				{
					// given up on: carry on as a download that would not stop
				}
				finished.countDown();
				return GOOD;
			},
			exe ->
			{
				started.add(Files.readAllBytes(exe.toPath()));
				return true;
			},
			CustomClient.sha256(GOOD), ours.getPublic(), 300);
		long before = System.nanoTime();
		assertEquals(CustomClient.TOO_SLOW, slow.start());
		long took = (System.nanoTime() - before) / 1_000_000;
		assertTrue("gave up after about the longest wait, not " + took + " ms", took >= 250 && took < 10_000);

		release.countDown(); // the download ends after all, with a good file
		assertTrue(finished.await(10, TimeUnit.SECONDS));
		Thread.sleep(200);
		assertTrue("nothing is started behind the player's back", started.isEmpty());
		assertNull("and nothing was saved", installed());
		assertEquals("the real longest wait is about a minute", 60_000, CustomClient.MOST_WAIT_MILLIS);
		assertFalse(CustomClient.TOO_SLOW.contains("\n"));
	}

	@Test
	public void theProgramsOutputGoesToAFileNotToPipes() throws Exception
	{
		// stands in for OldBlood.exe: java with no arguments prints its usage and closes, no window
		File java = new File(System.getProperty("java.home"), "bin/java" + (System.getProperty("os.name").toLowerCase().startsWith("windows") ? ".exe" : ""));
		File log = new File(folder.newFolder(), "custom-start.log");
		ProcessBuilder b = CustomClient.process(java, log);
		assertEquals(java.getAbsoluteFile().getParentFile(), b.directory());
		assertTrue(b.redirectErrorStream());
		assertEquals(ProcessBuilder.Redirect.Type.WRITE, b.redirectOutput().type());
		assertEquals(log, b.redirectOutput().file());

		Process p = b.start();
		assertTrue(p.waitFor(60, TimeUnit.SECONDS));
		assertTrue("what it printed is in the file", log.length() > 0);
	}

	@Test
	public void theRealKeyAndHashAreWellFormed() throws Exception
	{
		assertTrue(CustomClient.LAUNCHER_SHA256.matches("[0-9a-f]{64}"));
		assertEquals(3072, ((java.security.interfaces.RSAPublicKey) CustomClient.rsa(CustomClient.KEY_MODULUS, CustomClient.KEY_EXPONENT)).getModulus().bitLength());
	}
}
