package oldblood.launcher;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ClientChoiceTest
{
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private File settings;
	private FakeBox box;
	private FakeCustom custom;

	/** A box that gives the answers queued for it and notes what it was shown. */
	private static final class FakeBox implements ClientChoice.Box
	{
		final Deque<ClientChoice.Answer> answers = new ArrayDeque<>();
		final List<String> shown = new ArrayList<>();

		@Override
		public ClientChoice.Answer ask(String problem, String noCustom, boolean ticked)
		{
			shown.add("ask problem=" + problem + " noCustom=" + noCustom + " ticked=" + ticked);
			return answers.remove();
		}

		@Override
		public void working(String text)
		{
			shown.add("working " + text);
		}

		int asked()
		{
			return (int) shown.stream().filter(s -> s.startsWith("ask")).count();
		}
	}

	private static final class FakeCustom implements ClientChoice.Custom
	{
		String unavailable;
		String problem;
		int starts;

		@Override
		public String unavailable()
		{
			return unavailable;
		}

		@Override
		public String start()
		{
			starts++;
			return problem;
		}
	}

	@Before
	public void before() throws Exception
	{
		settings = new File(folder.newFolder(), "launcher.properties");
		box = new FakeBox();
		custom = new FakeCustom();
	}

	@Test
	public void firstStartAsksAndStandardGoesOn()
	{
		box.answers.add(new ClientChoice.Answer(false, false));
		assertFalse(ClientChoice.decide(settings, false, custom, box));
		assertEquals(1, box.asked());
		assertEquals("ask problem=null noCustom=null ticked=false", box.shown.get(0));
		assertEquals(0, custom.starts);
		assertNull("not ticked: nothing kept", ClientChoice.remembered(settings));
		assertFalse(settings.exists());
	}

	@Test
	public void rememberedStandardSkipsTheBox()
	{
		box.answers.add(new ClientChoice.Answer(false, true));
		assertFalse(ClientChoice.decide(settings, false, custom, box));
		assertEquals(ClientChoice.STANDARD, ClientChoice.remembered(settings));

		FakeBox second = new FakeBox();
		assertFalse(ClientChoice.decide(settings, false, custom, second));
		assertTrue("no box, no word", second.shown.isEmpty());
		assertEquals(0, custom.starts);
	}

	@Test
	public void rememberedCustomStartsItWithoutTheBox()
	{
		box.answers.add(new ClientChoice.Answer(true, true));
		assertTrue(ClientChoice.decide(settings, false, custom, box));
		assertEquals(ClientChoice.CUSTOM, ClientChoice.remembered(settings));
		assertEquals(1, custom.starts);

		FakeBox second = new FakeBox();
		assertTrue(ClientChoice.decide(settings, false, custom, second));
		assertEquals(0, second.asked());
		assertEquals(2, custom.starts);
	}

	@Test
	public void chooseBringsTheBoxBackWithTheTickOn()
	{
		ClientChoice.remember(settings, ClientChoice.STANDARD);
		box.answers.add(new ClientChoice.Answer(false, false));
		assertFalse(ClientChoice.decide(settings, true, custom, box));
		assertEquals("ask problem=null noCustom=null ticked=true", box.shown.get(0));
		assertNull("tick taken off: forgotten", ClientChoice.remembered(settings));
	}

	@Test
	public void closingTheBoxIsStandardAndKeepsWhatWasRemembered()
	{
		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		box.answers.add(ClientChoice.Answer.CLOSED);
		assertFalse(ClientChoice.decide(settings, true, custom, box));
		assertEquals(0, custom.starts);
		assertEquals(ClientChoice.CUSTOM, ClientChoice.remembered(settings));
	}

	@Test
	public void customThatFailsIsSaidAndStandardIsOfferedAgain()
	{
		custom.problem = CustomClient.NO_DOWNLOAD;
		box.answers.add(new ClientChoice.Answer(true, true));
		box.answers.add(new ClientChoice.Answer(false, false));
		assertFalse("the player still gets the Standard client", ClientChoice.decide(settings, false, custom, box));
		assertEquals(1, custom.starts);
		assertEquals(2, box.asked());
		assertTrue(box.shown.get(2), box.shown.get(2).startsWith("ask problem=" + CustomClient.NO_DOWNLOAD));
		assertNull("a Custom client that did not start is never remembered", ClientChoice.remembered(settings));
	}

	@Test
	public void rememberedCustomThatFailsShowsTheBoxWithTheReason()
	{
		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		custom.problem = CustomClient.NOT_GENUINE;
		box.answers.add(new ClientChoice.Answer(false, true));
		assertFalse(ClientChoice.decide(settings, false, custom, box));
		assertEquals("working Starting the Custom Client...", box.shown.get(0));
		assertEquals("the tick is off: it is no longer remembered", "ask problem=" + CustomClient.NOT_GENUINE + " noCustom=null ticked=false", box.shown.get(1));
		assertEquals(ClientChoice.STANDARD, ClientChoice.remembered(settings));
	}

	@Test
	public void rememberedCustomThatFailsIsForgottenWhateverTheAnswer()
	{
		// the box is closed (the launcher quits), or the launcher is killed while the box is up
		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		custom.problem = CustomClient.NO_START;
		box.answers.add(ClientChoice.Answer.CLOSED);
		assertFalse(ClientChoice.decide(settings, false, custom, box));
		assertEquals(1, custom.starts);
		assertNull("the next start asks again", ClientChoice.remembered(settings));

		// forgotten before the box is even answered
		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		final String[] seenInTheBox = new String[1];
		ClientChoice.Box peeking = new ClientChoice.Box()
		{
			@Override
			public ClientChoice.Answer ask(String problem, String noCustom, boolean ticked)
			{
				seenInTheBox[0] = String.valueOf(ClientChoice.remembered(settings));
				return new ClientChoice.Answer(false, false);
			}

			@Override
			public void working(String text)
			{
			}
		};
		assertFalse(ClientChoice.decide(settings, false, custom, peeking));
		assertEquals("null", seenInTheBox[0]);

		// and one that cannot run here at all
		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		custom.unavailable = CustomClient.WINDOWS_ONLY;
		box.answers.add(ClientChoice.Answer.CLOSED);
		assertFalse(ClientChoice.decide(settings, false, custom, box));
		assertNull(ClientChoice.remembered(settings));
	}

	@Test
	public void rememberedCustomThatEndsWithAnErrorSoonAfterItsStartIsForgotten()
	{
		assertEquals(20_000, ClientChoice.CUSTOM_WATCH_MILLIS);
		assertEquals(4000, ClientChoice.CUSTOM_WAIT_MILLIS);
		final long[] waited = new long[1];

		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		assertTrue(ClientChoice.forgetIfItEndedBadly(settings, millis ->
		{
			waited[0] = millis;
			return 1;
		}, 18_000));
		assertEquals(18_000, waited[0]);
		assertNull("asked again at the next start", ClientChoice.remembered(settings));

		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		assertFalse("still running after the wait: it works", ClientChoice.forgetIfItEndedBadly(settings, millis -> null, 18_000));
		assertEquals(ClientChoice.CUSTOM, ClientChoice.remembered(settings));

		// OldBlood.exe ends by itself with 0 once the game is open, or when it hands over to a newer one
		assertFalse(ClientChoice.forgetIfItEndedBadly(settings, millis -> 0, 18_000));
		assertEquals(ClientChoice.CUSTOM, ClientChoice.remembered(settings));

		assertTrue("no time left: one look, no waiting", ClientChoice.forgetIfItEndedBadly(settings, millis ->
		{
			waited[0] = millis;
			return -1073741515;
		}, -5));
		assertEquals(0, waited[0]);
		assertNull(ClientChoice.remembered(settings));

		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		assertFalse(ClientChoice.forgetIfItEndedBadly(settings, millis ->
		{
			throw new InterruptedException();
		}, 100));
		assertTrue(Thread.interrupted());
		assertEquals(ClientChoice.CUSTOM, ClientChoice.remembered(settings));
	}

	@Test
	public void aRealProgramThatEndsWithAnErrorIsSeen() throws Exception
	{
		String javaExe = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		Process bad = new ProcessBuilder(javaExe, "--no-such-option-oldblood").redirectErrorStream(true)
			.redirectOutput(folder.newFile()).start();
		assertTrue(ClientChoice.forgetIfItEndedBadly(settings,
			millis -> bad.waitFor(millis, java.util.concurrent.TimeUnit.MILLISECONDS) ? bad.exitValue() : null, 20_000));
		assertNull(ClientChoice.remembered(settings));

		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		Process good = new ProcessBuilder(javaExe, "-version").redirectErrorStream(true)
			.redirectOutput(folder.newFile()).start();
		assertFalse(ClientChoice.forgetIfItEndedBadly(settings,
			millis -> good.waitFor(millis, java.util.concurrent.TimeUnit.MILLISECONDS) ? good.exitValue() : null, 20_000));
		assertEquals(ClientChoice.CUSTOM, ClientChoice.remembered(settings));
	}

	@Test
	public void rememberedCustomOnAPcThatCannotRunItAsksInstead()
	{
		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		custom.unavailable = CustomClient.WINDOWS_ONLY;
		box.answers.add(new ClientChoice.Answer(true, false)); // a greyed button can't be pressed, but if it were
		box.answers.add(new ClientChoice.Answer(false, false));
		assertFalse(ClientChoice.decide(settings, false, custom, box));
		assertEquals("never started where it can't run", 0, custom.starts);
		assertTrue(box.shown.get(0), box.shown.get(0).contains("noCustom=" + CustomClient.WINDOWS_ONLY));
	}

	@Test
	public void nothingThrownInTheChoosingStepStopsTheStandardClient()
	{
		List<Throwable> told = new ArrayList<>();
		assertTrue("a step that works is believed", ClientChoice.safely(() -> true, told::add));
		assertFalse(ClientChoice.safely(() -> false, told::add));
		assertTrue(told.isEmpty());

		assertFalse(ClientChoice.safely(() ->
		{
			throw new IllegalStateException("a fault in the box");
		}, told::add));
		assertFalse("an Error too", ClientChoice.safely(() ->
		{
			throw new NoClassDefFoundError("oldblood/launcher/ChooserPanel");
		}, told::add));
		assertFalse(ClientChoice.safely(() ->
		{
			throw new StackOverflowError();
		}, told::add));
		assertEquals(3, told.size());

		assertFalse("even when the telling fails", ClientChoice.safely(() ->
		{
			throw new OutOfMemoryError("pretend");
		}, t ->
		{
			throw new IllegalStateException("the log is broken too");
		}));
	}

	@Test
	public void closingTheBoxQuitsTheLauncher()
	{
		// the owner's decision: the X closes the launcher, nothing is started.
		// ClientChoice.CLOSING_THE_BOX_STARTS_STANDARD is the one line to change.
		assertFalse(ClientChoice.CLOSING_THE_BOX_STARTS_STANDARD);
		// a box that could not be shown at all still means the Standard client
		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		box.answers.add(ClientChoice.Answer.CLOSED);
		assertFalse(ClientChoice.decide(settings, true, custom, box));
		assertEquals(0, custom.starts);
		assertEquals("what is remembered stays", ClientChoice.CUSTOM, ClientChoice.remembered(settings));
	}

	@Test
	public void aBrokenSettingsFileMeansBeingAsked() throws Exception
	{
		Files.write(settings.toPath(), "client=something else\n\\u00zz".getBytes(StandardCharsets.ISO_8859_1));
		assertNull(ClientChoice.remembered(settings));
		Files.write(settings.toPath(), "other=kept\nclient = Custom \n".getBytes(StandardCharsets.ISO_8859_1));
		assertEquals(ClientChoice.CUSTOM, ClientChoice.remembered(settings));
		ClientChoice.remember(settings, null);
		assertNull(ClientChoice.remembered(settings));
		assertTrue("other lines stay", new String(Files.readAllBytes(settings.toPath()), StandardCharsets.ISO_8859_1).contains("other=kept"));
	}
}
