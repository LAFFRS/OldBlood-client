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
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * The box that asks which client to start: the banner, two big buttons (Standard Client, Custom Client
 * (Alpha Release)) with one plain line under each, a line for what went wrong or what is happening,
 * and the "Remember my choice" tick. It is a panel, shown in the launcher's own window, in its colours.
 */
final class ChooserPanel extends JPanel
{
	static final String STANDARD_TITLE = "Standard Client";
	static final String CUSTOM_TITLE = "Custom Client (Alpha Release)";
	static final String STANDARD_LINE = "The normal client. Works on everything.";
	static final String CUSTOM_LINE = "New 3D client with better graphics. Still in testing: expect faults. Windows only.";

	static final Color BACK = new Color(16, 12, 11);
	static final Color TEXT = new Color(214, 190, 150);
	private static final Color DIM = new Color(170, 150, 122);
	private static final Color WARN = new Color(238, 132, 110);
	private static final int CARD_WIDTH = 204;

	final JButton standard = new Card(STANDARD_TITLE);
	final JButton custom = new Card(CUSTOM_TITLE);
	final JCheckBox remember = new JCheckBox("Remember my choice");
	final JLabel customLine = new JLabel();
	final JLabel message = new JLabel();
	private String noCustom;
	private volatile boolean busy;

	/** @param answered told once per click of a button: which client, and whether to remember it */
	ChooserPanel(Consumer<ClientChoice.Answer> answered)
	{
		super(new BorderLayout(0, 10));
		setBackground(BACK);
		setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
		try
		{
			add(new JLabel(new ImageIcon(ImageIO.read(ChooserPanel.class.getResource("/banner.png")))), BorderLayout.NORTH);
		}
		catch (Exception noArt)
		{
			// run without the picture
		}

		JPanel cards = new JPanel(new GridLayout(1, 2, 12, 0));
		cards.setOpaque(false);
		cards.add(card(standard, line(STANDARD_LINE, new JLabel())));
		cards.add(card(custom, line(CUSTOM_LINE, customLine)));

		message.setAlignmentX(Component.CENTER_ALIGNMENT);
		message.setVisible(false);
		JPanel middle = new JPanel();
		middle.setOpaque(false);
		middle.setLayout(new BoxLayout(middle, BoxLayout.Y_AXIS));
		middle.add(cards);
		middle.add(Box.createVerticalStrut(8));
		middle.add(message);
		add(middle, BorderLayout.CENTER);

		remember.setOpaque(false);
		remember.setForeground(TEXT);
		remember.setFocusPainted(false);
		remember.setToolTipText("The launcher will not ask again. \"Change client\" in the launcher's window brings this box back.");
		JPanel bottom = new JPanel();
		bottom.setOpaque(false);
		bottom.add(remember);
		add(bottom, BorderLayout.SOUTH);

		standard.addActionListener(e -> answered.accept(new ClientChoice.Answer(false, remember.isSelected())));
		custom.addActionListener(e -> answered.accept(new ClientChoice.Answer(true, remember.isSelected())));
	}

	/**
	 * Makes the box ready for an answer.
	 *
	 * @param problem one plain line about why the Custom client did not start, or null
	 * @param noCustom why the Custom client can't be chosen here (its button is greyed and says so), or null
	 */
	void offer(String problem, String noCustom, boolean ticked)
	{
		this.noCustom = noCustom;
		busy = false;
		standard.setEnabled(true);
		custom.setEnabled(noCustom == null);
		remember.setEnabled(true);
		remember.setSelected(ticked);
		line(noCustom == null ? CUSTOM_LINE : noCustom + ".", customLine);
		say(problem, WARN);
	}

	/** While the Custom client is fetched or started: nothing can be pressed, and the line says what is going on. */
	void working(String text)
	{
		busy = true;
		standard.setEnabled(false);
		custom.setEnabled(false);
		remember.setEnabled(false);
		say(text, TEXT);
	}

	/**
	 * True while the Custom client is being fetched or started (between working and the next offer).
	 * Closing the window then stops that and closes the launcher; otherwise closing does what
	 * ClientChoice.CLOSING_THE_BOX_STARTS_STANDARD says (it closes the launcher).
	 */
	boolean busy()
	{
		return busy;
	}

	private void say(String text, Color colour)
	{
		message.setVisible(text != null);
		message.setForeground(colour);
		message.setText(text == null ? "" : wrapped(text, 2 * CARD_WIDTH, true));
	}

	private static JLabel line(String text, JLabel label)
	{
		label.setText(wrapped(text, CARD_WIDTH - 12, true));
		label.setForeground(DIM);
		label.setAlignmentX(Component.CENTER_ALIGNMENT);
		return label;
	}

	/** Swing's HTML counts a px as 1.3 screen pixels. */
	private static String wrapped(String text, int width, boolean centred)
	{
		String safe = text.replace("&", "&amp;").replace("<", "&lt;");
		return "<html><div style='width:" + (int) (width / 1.3) + "px;" + (centred ? "text-align:center" : "") + "'>" + safe + "</div></html>";
	}

	private static JPanel card(JButton button, JLabel line)
	{
		JPanel p = new JPanel();
		p.setOpaque(false);
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		button.setAlignmentX(Component.CENTER_ALIGNMENT);
		p.add(button);
		p.add(Box.createVerticalStrut(6));
		p.add(line);
		p.add(Box.createVerticalGlue());
		return p;
	}

	/** The box as a picture, without a window or a screen (for looking at it in tests). */
	BufferedImage picture()
	{
		return picture(this);
	}

	/** Any of the launcher's panels as a picture, without a window or a screen. */
	static BufferedImage picture(JPanel panel)
	{
		forget(panel); // without a window nothing tells the layouts that a line of text changed
		panel.setSize(panel.getPreferredSize());
		layOut(panel);
		BufferedImage image = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		panel.printAll(g);
		g.dispose();
		return image;
	}

	private static void forget(Component c)
	{
		if (c instanceof Container)
		{
			for (Component child : ((Container) c).getComponents())
			{
				forget(child);
			}
		}
		c.invalidate();
	}

	private static void layOut(Component c)
	{
		c.doLayout();
		if (c instanceof Container)
		{
			for (Component child : ((Container) c).getComponents())
			{
				layOut(child);
			}
		}
	}

	/** A big flat button in the launcher's colours; its title breaks before a bracket. */
	private static final class Card extends JButton
	{
		Card(String title)
		{
			super(title);
			setContentAreaFilled(false);
			setBorderPainted(false);
			setFocusPainted(false);
			setRolloverEnabled(true);
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			setFont(getFont().deriveFont(Font.BOLD, 15f));
			Dimension d = new Dimension(CARD_WIDTH, 64);
			setPreferredSize(d);
			setMinimumSize(d);
			setMaximumSize(d);
		}

		@Override
		protected void paintComponent(Graphics g0)
		{
			Graphics2D g = (Graphics2D) g0.create();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			boolean on = isEnabled();
			Color fill = !on ? new Color(38, 32, 30) : getModel().isPressed() ? new Color(92, 14, 14)
				: getModel().isRollover() ? new Color(150, 28, 26) : new Color(122, 20, 20);
			g.setColor(fill);
			g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
			g.setColor(on ? new Color(196, 150, 72) : new Color(70, 62, 56));
			g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
			if (isFocusOwner() && on)
			{
				g.drawRoundRect(3, 3, getWidth() - 7, getHeight() - 7, 7, 7);
			}
			String title = getText();
			int cut = title.indexOf(" (");
			String[] lines = cut < 0 ? new String[]{title} : new String[]{title.substring(0, cut), title.substring(cut + 1)};
			g.setColor(on ? new Color(244, 226, 190) : new Color(120, 110, 100));
			int y = (getHeight() - lines.length * 20) / 2;
			for (int i = 0; i < lines.length; i++)
			{
				g.setFont(i == 0 ? getFont() : getFont().deriveFont(Font.PLAIN, 12f));
				FontMetrics m = g.getFontMetrics();
				g.drawString(lines[i], (getWidth() - m.stringWidth(lines[i])) / 2, y + i * 20 + (20 - m.getHeight()) / 2 + m.getAscent());
			}
			g.dispose();
		}
	}
}
