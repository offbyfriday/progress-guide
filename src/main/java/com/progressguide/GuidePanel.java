package com.progressguide;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import net.runelite.client.plugins.config.ConfigPlugin;
import net.runelite.client.plugins.info.InfoPanel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.SwingUtil;

/**
 * The guide's place in RuneLite's sidebar. Shows one page, drawn like the pages of the big window.
 */
class GuidePanel extends PluginPanel
{
	static final String GUIDE = "side:guide";
	static final String SETTINGS = "side:settings";
	static final String REPORT = "side:report";
	private static final int TIP_WIDTH = 230;

	private final Consumer<String> plugin;
	private final Sheet sheet;
	private final JScrollPane scroll;
	private Page page = SidePages.message("");
	private volatile boolean open;

	/** The plugin carries out every click, also those on the buttons at the top */
	GuidePanel(Icons icons, Consumer<String> plugin)
	{
		super(false);
		this.plugin = plugin;
		sheet = new Sheet(icons);
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		JLabel title = new JLabel("Progress Guide");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Palette.ORANGE);
		JPanel links = new JPanel(new GridLayout(1, 2, 8, 0));
		links.setOpaque(false);
		links.add(link(ImageUtil.loadImageResource(ConfigPlugin.class, "config_edit_icon.png"), "Settings", SETTINGS));
		links.add(link(ImageUtil.loadImageResource(InfoPanel.class, "github_icon.png"), "Report a bug or an idea on GitHub", REPORT));
		JPanel row = new JPanel(new BorderLayout());
		row.setOpaque(false);
		row.add(title, BorderLayout.CENTER);
		row.add(links, BorderLayout.EAST);

		JButton guide = new JButton("Open the Full Guide");
		guide.setFont(FontManager.getRunescapeSmallFont());
		guide.setFocusPainted(false);
		guide.addActionListener(event -> plugin.accept(GUIDE));

		JPanel header = new JPanel(new BorderLayout(0, 8));
		header.setBackground(ColorScheme.DARK_GRAY_COLOR);
		header.setBorder(new EmptyBorder(10, 8, 8, 8));
		header.add(row, BorderLayout.NORTH);
		header.add(guide, BorderLayout.SOUTH);
		add(header, BorderLayout.NORTH);

		scroll = new JScrollPane(sheet, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(null);
		scroll.getViewport().setBackground(ColorScheme.DARK_GRAY_COLOR);
		scroll.getVerticalScrollBar().setUnitIncrement(PagePainter.LINE);
		add(scroll, BorderLayout.CENTER);
	}

	private JButton link(BufferedImage icon, String tip, String action)
	{
		JButton button = new JButton(new ImageIcon(ImageUtil.resizeImage(icon, 16, 16, true)));
		SwingUtil.removeButtonDecorations(button);
		button.setPreferredSize(new Dimension(20, 20));
		button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		button.setToolTipText(tip);
		button.addActionListener(event -> plugin.accept(action));
		return button;
	}

	boolean isOpen()
	{
		return open;
	}

	@Override
	public void onActivate()
	{
		open = true;
		// An empty action only asks for the newest page
		plugin.accept("");
	}

	@Override
	public void onDeactivate()
	{
		open = false;
	}

	/** Can be called from any thread */
	void show(Page page)
	{
		SwingUtilities.invokeLater(() ->
		{
			boolean other = !page.title.equals(this.page.title);
			this.page = page;
			sheet.changed();
			if (other)
			{
				scroll.getVerticalScrollBar().setValue(0);
			}
		});
	}

	/** Everything below the buttons */
	private class Sheet extends JComponent
	{
		private final PagePainter painter;
		/** To measure on, and to find out what is under the mouse */
		private final Graphics2D scratch = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics();

		private Sheet(Icons icons)
		{
			painter = new PagePainter(icons)
			{
				@Override
				void act(String action)
				{
					plugin.accept(action);
				}
			};
			MouseAdapter mouse = new MouseAdapter()
			{
				@Override
				public void mouseMoved(MouseEvent event)
				{
					point(event.getPoint());
				}

				@Override
				public void mouseExited(MouseEvent event)
				{
					point(new Point(-1, -1));
				}

				@Override
				public void mousePressed(MouseEvent event)
				{
					if (SwingUtilities.isLeftMouseButton(event))
					{
						point(event.getPoint());
						Runnable click = under();
						if (click != null)
						{
							click.run();
							changed();
						}
					}
				}
			};
			addMouseListener(mouse);
			addMouseMotionListener(mouse);
		}

		private Runnable under()
		{
			return painter.clicks.entrySet().stream().filter(click -> click.getKey().contains(painter.mouse))
				.map(click -> click.getValue()).findFirst().orElse(null);
		}

		private void point(Point mouse)
		{
			painter.mouse = mouse;
			layout(scratch, true);
			setCursor(Cursor.getPredefinedCursor(under() == null ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
			setToolTipText(painter.tip.isEmpty() ? null : tip(scratch));
			repaint();
		}

		private void changed()
		{
			setPreferredSize(new Dimension(PANEL_WIDTH, layout(scratch, false)));
			revalidate();
			point(painter.mouse);
		}

		private int layout(Graphics2D g, boolean draw)
		{
			painter.clicks.clear();
			painter.tip = List.of();
			int width = PANEL_WIDTH - 2 * PagePainter.PAD;
			Rectangle area = new Rectangle(0, 0, PANEL_WIDTH, Integer.MAX_VALUE / 2);
			int y = page.title.isEmpty() ? PagePainter.PAD : painter.title(g, page, PagePainter.PAD, width, PagePainter.PAD, draw);
			return painter.blocks(g, page.blocks, area, PagePainter.PAD, width, y, draw) + PagePainter.PAD;
		}

		private String tip(Graphics2D g)
		{
			FontMetrics metrics = g.getFontMetrics(FontManager.getRunescapeSmallFont());
			List<String> lines = new ArrayList<>();
			for (String line : painter.tip)
			{
				boolean warning = line.startsWith(HowToGet.WARNING);
				for (String words : PagePainter.wrap((warning ? line.substring(1) : line).replace('\t', ' '), metrics, TIP_WIDTH))
				{
					String safe = words.replace("&", "&amp;").replace("<", "&lt;");
					lines.add(warning ? "<font color='#ff5a4d'>" + safe + "</font>" : safe);
				}
			}
			return "<html>" + String.join("<br>", lines) + "</html>";
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			Graphics2D g = (Graphics2D) graphics.create();
			g.setColor(ColorScheme.DARK_GRAY_COLOR);
			g.fillRect(0, 0, getWidth(), getHeight());
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
			layout(g, true);
			g.dispose();
		}
	}
}
