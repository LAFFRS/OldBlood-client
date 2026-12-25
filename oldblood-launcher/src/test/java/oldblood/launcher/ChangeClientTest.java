package oldblood.launcher;

import java.io.File;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** "Change client" while a remembered choice is followed: the box now, or next time once the game is starting. */
public class ChangeClientTest
{
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private File settings;
	private ChangeClient change;

	@Before
	public void before() throws Exception
	{
		settings = new File(folder.newFolder(), "launcher.properties");
		ClientChoice.remember(settings, ClientChoice.STANDARD);
		change = new ChangeClient(settings);
	}

	@Test
	public void notPressedStartsTheStandardClient()
	{
		assertFalse(change.asked());
		assertTrue(change.beginStart());
		assertEquals("untouched", ClientChoice.STANDARD, ClientChoice.remembered(settings));
	}

	@Test
	public void pressedBeforeTheStartForgetsTheChoiceAndShowsTheBoxInsteadOfStarting()
	{
		assertEquals(ChangeClient.Reply.ASK_NOW, change.pressed());
		assertNull("forgotten at once", ClientChoice.remembered(settings));
		assertTrue(change.asked());
		assertFalse("the game must not start while the box is owed", change.beginStart());
		assertFalse(change.beginStart());

		assertTrue("the box is shown", change.take());
		assertFalse(change.asked());
		assertFalse(change.take());
		assertTrue("answered Standard in the box: now it starts", change.beginStart());
	}

	@Test
	public void pressedOnceTheStartHasBegunMeansNextTime()
	{
		assertTrue(change.beginStart());
		assertEquals(ChangeClient.Reply.ASK_NEXT_TIME, change.pressed());
		assertNull("asked at the next start", ClientChoice.remembered(settings));
		assertFalse("no box in this start", change.asked());
		assertEquals("You will be asked next time", ChangeClient.NEXT_TIME);
	}

	@Test
	public void aRememberedCustomChoiceIsForgottenTheSameWay()
	{
		ClientChoice.remember(settings, ClientChoice.CUSTOM);
		assertEquals(ChangeClient.Reply.ASK_NOW, change.pressed());
		assertNull(ClientChoice.remembered(settings));
	}
}
