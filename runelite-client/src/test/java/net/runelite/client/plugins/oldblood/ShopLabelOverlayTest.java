package net.runelite.client.plugins.oldblood;

import java.awt.Color;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import static org.mockito.Mockito.mock;

public class ShopLabelOverlayTest
{
	@Test
	public void readsTheServersNameLabels()
	{
		// server/plugins/oldblood/home/ShopNames.plugin.js sends "<oblabel><col=00ffff>Weapons Shop".
		ShopLabelOverlay.Label label = ShopLabelOverlay.parse("<oblabel><col=00ffff>Weapons Shop");
		assertEquals("Weapons Shop", label.text);
		assertEquals(new Color(0x00ffff), label.colour);
		assertEquals(new Color(0x39ff14), ShopLabelOverlay.parse("<oblabel><col=39ff14>Vote Shop").colour);
		assertEquals(Color.YELLOW, ShopLabelOverlay.parse("<oblabel>Plain").colour);
	}

	@Test
	public void leavesOrdinaryOverheadChatAlone()
	{
		assertNull(ShopLabelOverlay.parse("Hello there"));
		assertNull(ShopLabelOverlay.parse("<col=00ffff>Weapons Shop"));
		assertNull(ShopLabelOverlay.parse("Say <oblabel>later"));
		assertNull(ShopLabelOverlay.parse(""));
		assertNull(ShopLabelOverlay.parse(null));
	}

	@Test
	public void keepsLabelsForNpcsOnlyUntilTheyRunOut()
	{
		ShopLabelOverlay overlay = new ShopLabelOverlay();
		NPC npc = mock(NPC.class);
		assertTrue(overlay.offer(npc, "<oblabel><col=00ffff>Weapons Shop", 1000));
		assertFalse(overlay.offer(npc, "Buy something!", 1000));
		assertFalse("a player's line is never a label", overlay.offer(mock(Player.class), "<oblabel>Me", 1000));
		assertEquals(1, overlay.size());
		overlay.forget(npc);
		assertEquals(0, overlay.size());
	}

	@Test
	public void sitsCloserToTheHeadThanChat()
	{
		assertTrue(ShopLabelOverlay.HEIGHT_ABOVE_HEAD < 15);
		assertEquals("<oblabel>", ShopLabelOverlay.TAG);
	}
}
