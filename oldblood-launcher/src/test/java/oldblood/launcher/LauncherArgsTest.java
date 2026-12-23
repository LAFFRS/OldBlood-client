package oldblood.launcher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** The launcher's own arguments never reach the client, nor another (maybe older) launcher. */
public class LauncherArgsTest
{
	private final Map<String, String> properties = new HashMap<>();

	private LauncherArgs parse(String... args)
	{
		return LauncherArgs.parse(args, properties::get);
	}

	@Test
	public void nothingGiven()
	{
		LauncherArgs a = parse();
		assertFalse(a.choose);
		assertFalse(a.standard);
		assertNull(a.replace);
		assertEquals(-1, a.waitFor);
		assertTrue(a.passOn.isEmpty());
	}

	@Test
	public void standardAndChooseAreTakenOutAndTheRestIsForTheClient()
	{
		LauncherArgs a = parse("--safe-mode", "--standard", "--developer-mode", "--choose");
		assertTrue(a.standard);
		assertTrue(a.choose);
		assertEquals(Arrays.asList("--safe-mode", "--developer-mode"), a.passOn);

		assertTrue(parse("--STANDARD").standard);
		assertFalse(parse("--standard").choose);
		assertEquals("only the exact word", Arrays.asList("--standards"), parse("--standards").passOn);
	}

	@Test
	public void theHandOverArgumentsAreRead()
	{
		LauncherArgs a = parse("--oldblood-replace=C:\\Games\\OldBlood.jar", "--oldblood-wait=4321", "--safe-mode");
		assertEquals("C:\\Games\\OldBlood.jar", a.replace);
		assertEquals(4321, a.waitFor);
		assertEquals(Arrays.asList("--safe-mode"), a.passOn);
		assertEquals(-1, parse("--oldblood-wait=soon").waitFor);
	}

	@Test
	public void theWishesAlsoComeAsSettings()
	{
		properties.put("oldblood.standard", "true");
		assertTrue(parse().standard);
		assertFalse(parse().choose);
		properties.clear();
		properties.put("oldblood.choose", "TRUE");
		assertTrue(parse().choose);
		properties.put("oldblood.choose", "no");
		assertFalse(parse().choose);
	}

	@Test
	public void aHandOverNeverCarriesChooseOrStandardAsArguments()
	{
		List<String[]> settings = new ArrayList<>();
		settings.add(new String[]{"oldblood.host", "localhost"});
		settings.add(new String[]{"oldblood.choose", "true"});
		LauncherArgs a = parse("--choose", "--standard", "--safe-mode");
		// even if they were somehow still among the client's arguments
		List<String> leaked = new ArrayList<>(a.passOn);
		leaked.add("--choose");
		leaked.add("--standard");
		List<String> command = LauncherArgs.handOver("java", settings, "new.jar", "OldBlood.jar", 77, a.choose, a.standard, leaked);

		assertFalse(command.contains("--choose"));
		assertFalse(command.contains("--standard"));
		assertEquals(Arrays.asList("java", "-Doldblood.host=localhost", "-Doldblood.choose=true", "-Doldblood.standard=true",
			"-jar", "new.jar", "--oldblood-replace=OldBlood.jar", "--oldblood-wait=77", "--safe-mode"), command);

		// and what an older launcher (or this one) then gives the client has neither
		LauncherArgs next = LauncherArgs.parse(command.subList(command.indexOf("new.jar") + 1, command.size()).toArray(new String[0]), properties::get);
		assertEquals(Arrays.asList("--safe-mode"), next.passOn);
	}

	@Test
	public void aHandOverWithoutWishesCarriesNone()
	{
		List<String[]> settings = new ArrayList<>();
		settings.add(new String[]{"oldblood.standard", "true"}); // a stale setting is not passed on by itself
		List<String> command = LauncherArgs.handOver("java", settings, "new.jar", "OldBlood.jar", 1, false, false, Arrays.asList("--safe-mode"));
		assertEquals(Arrays.asList("java", "-jar", "new.jar", "--oldblood-replace=OldBlood.jar", "--oldblood-wait=1", "--safe-mode"), command);
	}

	@Test
	public void theLaunchersOwnSettingsAreNotForTheClient()
	{
		assertTrue(LauncherArgs.launcherOnly("oldblood.choose"));
		assertTrue(LauncherArgs.launcherOnly("oldblood.standard"));
		assertTrue(LauncherArgs.launcherOnly("oldblood.customUrl"));
		assertFalse(LauncherArgs.launcherOnly("oldblood.developer"));
	}
}
