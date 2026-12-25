package oldblood.launcher;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The game files' download against a small server on this PC, with "Change client" pressed at every
 * moment of a request. The fault this guards against: the press used to close the connection from its own
 * thread, and when that fell while the server's answer was arriving, the JDK threw a RuntimeException
 * (a NullPointerException) out of getResponseCode, which ended the launcher with "OldBlood could not start".
 */
public class DownloadTest
{
	private static final byte[] FILE = new byte[200_000];

	static
	{
		for (int i = 0; i < FILE.length; i++)
		{
			FILE[i] = (byte) (i * 31);
		}
	}

	private ServerSocket server;
	/** How long the server takes to answer; below 0 it never answers. */
	private volatile int answerAfterMillis;
	/** How long it waits between the pieces of the file; below 0 it stalls after the first. */
	private volatile int betweenPiecesMillis;
	private volatile int answerCode = 200;
	private final List<Socket> open = new CopyOnWriteArrayList<>();

	@Before
	public void serve() throws Exception
	{
		server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
		Thread accept = new Thread(() ->
		{
			for (; ; )
			{
				final Socket socket;
				try
				{
					socket = server.accept();
				}
				catch (IOException closed)
				{
					return;
				}
				open.add(socket);
				Thread one = new Thread(() -> answer(socket), "test server");
				one.setDaemon(true);
				one.start();
			}
		}, "test server accept");
		accept.setDaemon(true);
		accept.start();
	}

	private void answer(Socket socket)
	{
		try
		{
			BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1));
			String line;
			while ((line = in.readLine()) != null && !line.isEmpty())
			{
				// the request
			}
			if (answerAfterMillis < 0)
			{
				return; // silent: the socket stays open until the test ends
			}
			Thread.sleep(answerAfterMillis);
			OutputStream out = socket.getOutputStream();
			if (answerCode != 200)
			{
				out.write(("HTTP/1.1 " + answerCode + " No\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
				out.flush();
				socket.close();
				return;
			}
			out.write(("HTTP/1.1 200 OK\r\nContent-Length: " + FILE.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
			out.flush();
			for (int at = 0; at < FILE.length; at += 20_000)
			{
				out.write(FILE, at, 20_000);
				out.flush();
				if (betweenPiecesMillis < 0)
				{
					return;
				}
				Thread.sleep(betweenPiecesMillis);
			}
			socket.close();
		}
		catch (Exception gone)
		{
			try
			{
				socket.close();
			}
			catch (IOException ignored)
			{
				// the launcher's side went away
			}
		}
	}

	@After
	public void stop() throws Exception
	{
		server.close();
		for (Socket s : open)
		{
			s.close();
		}
	}

	private String url()
	{
		return "http://127.0.0.1:" + server.getLocalPort() + "/api/client-files/repository/client.jar";
	}

	@Test
	public void theWholeFileWithItsProgress() throws Exception
	{
		answerAfterMillis = 5;
		betweenPiecesMillis = 1;
		List<Long> progress = new ArrayList<>();
		byte[] got = Download.get(url(), "OldBlood-launcher/test", 5000, 5000, () -> false, progress::add);
		assertArrayEquals(FILE, got);
		assertFalse(progress.isEmpty());
		assertEquals(FILE.length, (long) progress.get(progress.size() - 1));
		for (int i = 1; i < progress.size(); i++)
		{
			assertTrue(progress.get(i) > progress.get(i - 1));
		}
		assertArrayEquals("no progress wanted", FILE, Download.get(url(), "OldBlood-launcher/test", 5000, 5000, () -> false, null));
	}

	@Test
	public void aRefusalAndAServerThatIsNotThereAreIOExceptions() throws Exception
	{
		answerAfterMillis = 0;
		answerCode = 404;
		try
		{
			Download.get(url(), "OldBlood-launcher/test", 5000, 5000, () -> false, null);
			fail();
		}
		catch (IOException e)
		{
			assertTrue(e.getMessage(), e.getMessage().contains("the server answered 404"));
		}
		String nobody = url();
		server.close();
		try
		{
			Download.get(nobody, "OldBlood-launcher/test", 2000, 2000, () -> false, null);
			fail();
		}
		catch (IOException expected)
		{
			// what the launcher's "cannot reach the server" is made from
		}
		try
		{
			Download.get("not an address", "OldBlood-launcher/test", 2000, 2000, () -> false, null);
			fail();
		}
		catch (IOException expected)
		{
			// never a RuntimeException
		}
	}

	@Test
	public void alreadyAskedToStopNothingIsRequested() throws Exception
	{
		answerAfterMillis = 0;
		try
		{
			Download.get(url(), "OldBlood-launcher/test", 5000, 5000, () -> true, null);
			fail();
		}
		catch (Download.Stopped expected)
		{
			assertTrue(open.isEmpty());
		}
	}

	/**
	 * The reviewer's fault: presses timed all around the moment the server's answer arrives (from 12 ms
	 * before its first byte to 18 ms after, in steps under a tenth of a millisecond), and a few during the
	 * file. Every one must end as "stopped": nothing else may come out.
	 */
	@Test
	public void pressesAllAroundTheServersAnswerOnlyEverStopTheDownload() throws Exception
	{
		final int answerAfter = 30;
		answerAfterMillis = answerAfter;
		betweenPiecesMillis = 20; // the file takes 200 ms: every press comes before its end
		Map<String, Integer> seen = new TreeMap<>();
		long slowestStop = 0;
		for (int round = 0; round < 360; round++)
		{
			final AtomicBoolean pressed = new AtomicBoolean();
			final AtomicLong pressedAt = new AtomicLong();
			// microseconds after the request starts: 18,000 to 48,000, and every sixth round later, inside the file
			final long pressAfterMicros = round % 6 == 5 ? (answerAfter + 20 + round % 40) * 1000L : (answerAfter - 12) * 1000L + (round * 83L) % 30_000;
			final AtomicLong progressAfterPress = new AtomicLong();
			Thread press = new Thread(() ->
			{
				long until = System.nanoTime() + pressAfterMicros * 1000;
				while (System.nanoTime() < until)
				{
					Thread.onSpinWait();
				}
				pressedAt.set(System.nanoTime());
				pressed.set(true);
			}, "test press");
			press.start();
			String what;
			try
			{
				byte[] got = Download.get(url(), "OldBlood-launcher/test", 5000, 5000, pressed::get, bytes ->
				{
					if (pressed.get() && System.nanoTime() - pressedAt.get() > 1_000_000_000L)
					{
						progressAfterPress.incrementAndGet();
					}
				});
				assertArrayEquals(FILE, got);
				what = "the whole file";
			}
			catch (Download.Stopped stopped)
			{
				slowestStop = Math.max(slowestStop, System.nanoTime() - pressedAt.get());
				what = "stopped";
			}
			catch (Throwable anythingElse)
			{
				what = "ESCAPED " + anythingElse;
			}
			press.join();
			assertEquals(0, progressAfterPress.get());
			seen.merge(what, 1, Integer::sum);
		}
		System.out.println("DownloadTest: 360 presses around the server's answer: " + seen + ", slowest stop " + slowestStop / 1_000_000 + " ms");
		assertEquals("every press stops the download and nothing else comes out: " + seen, 1, seen.size());
		assertEquals(Integer.valueOf(360), seen.get("stopped"));
		assertTrue("a stop is at once (" + slowestStop / 1_000_000 + " ms)", slowestStop < 1_000_000_000L);
	}

	/** A server that takes the request and then says nothing: a press does not wait out the 30 second time-out. */
	@Test
	public void aPressWhileTheServerIsSilentStopsAtOnce() throws Exception
	{
		answerAfterMillis = -1;
		assertStopsAtOnce(url());
	}

	/** The same in the middle of the file. */
	@Test
	public void aPressWhileTheFileHasStalledStopsAtOnce() throws Exception
	{
		answerAfterMillis = 0;
		betweenPiecesMillis = -1;
		assertStopsAtOnce(url());
	}

	/** And while still connecting: an address nothing answers at (a full queue on this PC stands in for a server that is down). */
	@Test
	public void aPressWhileStillConnectingStopsAtOnce() throws Exception
	{
		try (ServerSocket full = new ServerSocket(0, 1, InetAddress.getLoopbackAddress()))
		{
			List<Socket> filling = new ArrayList<>();
			try
			{
				// nobody accepts: once the queue is full further connections hang (or are refused, which is as good)
				for (int i = 0; i < 4; i++)
				{
					Socket s = new Socket();
					try
					{
						s.connect(full.getLocalSocketAddress(), 300);
						filling.add(s);
					}
					catch (IOException queueIsFull)
					{
						s.close();
						break;
					}
				}
				assertStopsAtOnce("http://127.0.0.1:" + full.getLocalPort() + "/x.jar");
			}
			finally
			{
				for (Socket s : filling)
				{
					s.close();
				}
			}
		}
	}

	/** The launcher's own game download, with the real "Change client" pressed: the box is owed, nothing else is thrown. */
	@Test
	public void theLaunchersGameDownloadEndsWithTheBoxWhenChangeClientIsPressed() throws Exception
	{
		assertTrue("the test folder, not the player's", Launcher.SETTINGS.getPath().contains("test-home"));
		ClientChoice.remember(Launcher.SETTINGS, ClientChoice.STANDARD);
		try
		{
			for (int answer : new int[]{-1, 40, 0})
			{
				Launcher.changer.newStart();
				Launcher.progressPanel();
				answerAfterMillis = answer;
				betweenPiecesMillis = 30;
				final AtomicLong pressedAt = new AtomicLong();
				Thread press = new Thread(() ->
				{
					try
					{
						Thread.sleep(answer == 0 ? 60 : 40);
						pressedAt.set(System.nanoTime());
						javax.swing.SwingUtilities.invokeAndWait(() -> Launcher.change.doClick(0));
					}
					catch (Exception e)
					{
						throw new IllegalStateException(e);
					}
				}, "test press");
				press.start();
				try
				{
					Launcher.fetchTo(url(), 0, FILE.length);
					fail("pressed long before the file could be here");
				}
				catch (Launcher.ChangeAsked box)
				{
					long millis = (System.nanoTime() - pressedAt.get()) / 1_000_000;
					assertTrue("the box " + millis + " ms after the press", millis < 1000);
				}
				press.join();
				assertEquals("You will be asked in a moment", Launcher.change.getText());
				assertTrue(Launcher.changer.asked());
			}

			// not pressed: the file, and the bar has moved
			Launcher.changer.newStart();
			Launcher.progressPanel();
			answerAfterMillis = 0;
			betweenPiecesMillis = 0;
			assertArrayEquals(FILE, Launcher.fetchTo(url(), 0, FILE.length));
			javax.swing.SwingUtilities.invokeAndWait(() -> assertEquals("Downloading the game... 100%", Launcher.label.getText()));
		}
		finally
		{
			ClientChoice.remember(Launcher.SETTINGS, null);
			Launcher.changer.newStart();
		}
	}

	private static void assertStopsAtOnce(String url) throws Exception
	{
		final AtomicBoolean pressed = new AtomicBoolean();
		final AtomicLong pressedAt = new AtomicLong();
		Thread press = new Thread(() ->
		{
			try
			{
				Thread.sleep(300);
			}
			catch (InterruptedException e)
			{
				return;
			}
			pressedAt.set(System.nanoTime());
			pressed.set(true);
		}, "test press");
		press.start();
		try
		{
			// the launcher's real time-outs: ten seconds to connect, thirty for an answer
			Download.get(url, "OldBlood-launcher/test", 10_000, 30_000, pressed::get, null);
			fail("it cannot have downloaded anything");
		}
		catch (Download.Stopped stopped)
		{
			long millis = (System.nanoTime() - pressedAt.get()) / 1_000_000;
			assertTrue("stopped " + millis + " ms after the press", millis < 1000);
		}
		catch (IOException refused)
		{
			// only the "still connecting" case on a system that refuses instead of hanging: nothing to stop
			assertFalse("an error after the press must be a stop", pressed.get());
		}
		press.join();
	}
}
