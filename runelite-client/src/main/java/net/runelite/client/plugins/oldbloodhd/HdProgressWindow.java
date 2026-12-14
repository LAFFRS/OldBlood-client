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

import java.awt.BorderLayout;
import java.util.Arrays;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.WindowConstants;
import net.runelite.client.ui.ClientUI;

/** A small window showing the HD download's progress. Closing it doesn't stop the download. */
class HdProgressWindow extends JFrame
{
	private final JLabel label = new JLabel("Downloading OldBlood HD...");
	private final JProgressBar bar = new JProgressBar(0, 1000);

	HdProgressWindow()
	{
		super("OldBlood HD");
		setIconImages(Arrays.asList(ClientUI.ICON_128, ClientUI.ICON_16));
		setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
		JPanel panel = new JPanel(new BorderLayout(0, 8));
		panel.setBorder(BorderFactory.createEmptyBorder(12, 14, 14, 14));
		bar.setIndeterminate(true);
		bar.setStringPainted(false);
		panel.add(label, BorderLayout.NORTH);
		panel.add(bar, BorderLayout.CENTER);
		setContentPane(panel);
		setSize(340, 100);
		setResizable(false);
		setLocationRelativeTo(null);
		setAlwaysOnTop(true);
	}

	void update(long done, long total)
	{
		if (total > 0)
		{
			bar.setIndeterminate(false);
			bar.setValue((int) Math.min(1000, done * 1000 / total));
			label.setText(String.format(Locale.ROOT, "Downloading OldBlood HD... %.1f of %.1f MB", done / 1048576.0, total / 1048576.0));
		}
		else
		{
			label.setText(String.format(Locale.ROOT, "Downloading OldBlood HD... %.1f MB", done / 1048576.0));
		}
	}
}
