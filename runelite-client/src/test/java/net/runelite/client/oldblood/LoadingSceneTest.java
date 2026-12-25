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
package net.runelite.client.oldblood;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class LoadingSceneTest
{
	private static BufferedImage paint(LoadingScene scene, int w, int h, double progress)
	{
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		scene.paint(g, w, h, "Loading", "50%", progress);
		g.dispose();
		return image;
	}

	@Test
	public void everyPictureIsInTheClient()
	{
		for (String name : LoadingScene.PICTURES)
		{
			assertNotNull(name, LoadingScene.class.getResource("loading/" + name + ".jpg"));
		}
	}

	@Test
	public void theBarIsThereFromTheFirstPaintAndThePictureFollows() throws Exception
	{
		try (LoadingScene scene = new LoadingScene())
		{
			BufferedImage first = paint(scene, 640, 360, 0.5);
			int y = 360 - 25 - 3; // the middle of the bar
			assertEquals(0xc08a35, first.getRGB(200, y) & 0xffffff);
			assertTrue((first.getRGB(500, y) >> 16 & 255) < 90);

			long until = System.currentTimeMillis() + 10_000;
			while ((paint(scene, 640, 360, 0.5).getRGB(320, 60) & 0xffffff) == (first.getRGB(320, 60) & 0xffffff))
			{
				assertTrue("no picture came", System.currentTimeMillis() < until);
				Thread.sleep(50);
			}
			paint(scene, 1920, 1080, -1);
			paint(scene, 10, 10, 2);
		}
	}

	@Test
	public void aTipFitsInLinesOfAboutTheSameLength()
	{
		FontMetrics m = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics().getFontMetrics(new Font(Font.DIALOG, Font.PLAIN, 16));
		for (String tip : LoadingTips.builtIn().getTips())
		{
			List<String> lines = LoadingScene.wrap(tip, 537, m);
			assertTrue(tip, lines.size() <= 2);
			assertEquals(tip, String.join(" ", lines));
			for (String line : lines)
			{
				assertTrue(line, m.stringWidth(line) <= 537);
			}
		}
		assertEquals(List.of("Unbreakable"), LoadingScene.wrap("Unbreakable", 3, m));
	}
}
