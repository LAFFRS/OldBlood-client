package oldblood.launcher;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** A launcher newer than the server's keeps itself; an older or unreadable one takes the server's. */
public class NewerTest
{
	@Test
	public void compares()
	{
		assertTrue(Launcher.newer("1.3", "1.2"));
		assertTrue(Launcher.newer("1.10", "1.9"));
		assertTrue(Launcher.newer("2", "1.9"));
		assertFalse(Launcher.newer("1.2", "1.3"));
		assertFalse(Launcher.newer("1.3", "1.3"));
		assertFalse(Launcher.newer("dev", "1.2"));
		assertFalse(Launcher.newer("1.3", "null"));
	}
}
