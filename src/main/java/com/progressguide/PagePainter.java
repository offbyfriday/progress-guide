package com.progressguide;

import com.progressguide.Page.Block;
import com.progressguide.Page.Cell;
import com.progressguide.Page.Kind;
import com.progressguide.Page.Span;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import lombok.RequiredArgsConstructor;
import net.runelite.client.ui.FontManager;

/**
 * Draws the lines of a page, and remembers what is clickable and what the mouse is over.
 */
@RequiredArgsConstructor
abstract class PagePainter
{
	static final int PAD = 8;
	static final int LINE = 16;
	/** Square that holds an icon in a line of text, and the gap after it */
	static final int ICON = 18;
	static final int INDENT = ICON + 5;
	private static final int TITLE_ICON = 32;
	private static final int CHART = 220;
	/** Room for the triangle on a line that opens */
	private static final int FOLD = 16;
	/** Square of the X beside a title */
	private static final int CLOSE = 20;
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);

	final Icons icons;
	final Map<Rectangle, Runnable> clicks = new LinkedHashMap<>();
	/** Lines the player opened, or closed when they start open */
	final Set<String> unfolded = new HashSet<>();
	/** The lines around the one being drawn. An item can lead back to itself, and must not open inside its own details. */
	private final List<String> around = new ArrayList<>();
	/** What to show beside the mouse. Empty for nothing. */
	List<String> tip = Collections.emptyList();
	Point mouse = new Point(-1, -1);

	/** Carries out a click on a line */
	abstract void act(String action);

	int title(Graphics2D g, Page page, int x, int width, int y, boolean draw)
	{
		g.setFont(FontManager.getRunescapeBoldFont());
		int indent = page.icon == null ? 0 : TITLE_ICON + 8;
		List<String> title = wrap(page.title, g.getFontMetrics(), width - indent - (page.close == null ? 0 : CLOSE));
		int height = Math.max(page.icon == null ? 0 : TITLE_ICON, title.size() * (LINE + 2));
		if (draw)
		{
			icons.draw(g, page.icon, x, y, TITLE_ICON, TITLE_ICON);
			int line = y + (height - title.size() * (LINE + 2)) / 2;
			for (String words : title)
			{
				line += LINE + 2;
				text(g, words, x + indent, line - 4, Palette.ORANGE);
			}
			if (page.close != null)
			{
				Rectangle close = new Rectangle(x + width - CLOSE, y, CLOSE, CLOSE);
				center(g, "X", close, close.contains(mouse) ? Color.WHITE : Palette.ORANGE);
				clicks.put(close, () -> act(page.close));
			}
		}
		return y + height + (page.icon == null ? 0 : 4);
	}

	int blocks(Graphics2D g, List<Block> blocks, Rectangle area, int x, int width, int y, boolean draw)
	{
		for (Block block : blocks)
		{
			g.setFont(block.getKind() == Kind.HEADING ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeSmallFont());
			switch (block.getKind())
			{
				case BAR:
					y += 6;
					if (draw)
					{
						bar(g, block, area, x, y, width);
					}
					y += LINE + 16;
					break;
				case GRID:
					y = grid(g, block.getGrid(), area, x, y + 4, draw) + 4;
					break;
				case CHART:
					if (draw)
					{
						chart(g, block.getPoints(), new Rectangle(x, y + 6, width, CHART), area);
					}
					y += CHART + 12;
					break;
				case SPANS:
					y = spans(g, block.getSpans(), area, x + PAD, width - PAD, y, draw) + 3;
					for (Span span : block.getSpans())
					{
						if (span.getHowTo() != null && unfolded.contains(span.getText()) && !around.contains(span.getText()))
						{
							around.add(span.getText());
							y = blocks(g, span.getHowTo().details(), area, x + 2 * PAD, width - 2 * PAD, y, draw) + PAD;
							around.remove(around.size() - 1);
						}
					}
					break;
				default:
					y = line(g, block, area, x, width, y + (block.getKind() == Kind.HEADING ? 8 : 0), draw);
			}
		}
		return y;
	}

	private int line(Graphics2D g, Block block, Rectangle area, int x, int width, int y, boolean draw)
	{
		int left = x + (block.getIcon() == null ? 0 : INDENT);
		HowToGet howTo = block.getHowTo();
		boolean folds = (block.getDetails() != null || howTo != null) && !around.contains(block.getText());
		boolean open = folds && unfolded.contains(block.getText()) != block.isOpen();
		List<String> lines = wrap(block.getText(), g.getFontMetrics(), x + width - left - (folds ? FOLD : 0));
		Color color = block.getColor();
		if (draw && (folds || block.getAction() != null))
		{
			Rectangle row = new Rectangle(x, y, width, Math.max(ICON, lines.size() * LINE + 2)).intersection(area);
			if (block.getKind() == Kind.HEADING)
			{
				g.setColor(Palette.SECTION);
				g.fillRect(x - 4, y - 1, width + 8, lines.size() * LINE + 3);
			}
			if (!row.isEmpty())
			{
				clicks.put(row, folds ? () -> fold(block.getText()) : () -> act(block.getAction()));
				color = row.contains(mouse) ? Color.WHITE : color;
				tip = howTo != null && !open && row.contains(mouse) ? howTo.tip() : tip;
			}
			if (folds)
			{
				triangle(g, x + width - FOLD / 2, y + LINE / 2 + 1, open, color);
			}
		}
		if (block.getIcon() != null)
		{
			if (draw && seen(y, ICON, area))
			{
				icon(g, block.getIcon(), x, y, color);
			}
			y += 1;
		}
		for (String words : lines)
		{
			y += LINE;
			if (draw)
			{
				text(g, words, left, y - 3, color);
				if (block.isStrike())
				{
					g.drawLine(left, y - 7, left + g.getFontMetrics().stringWidth(words), y - 7);
				}
			}
		}
		y += 3;
		if (!open)
		{
			return y;
		}
		around.add(block.getText());
		y = howTo == null ? y : blocks(g, howTo.details(), area, x + PAD, width - PAD, y, draw);
		y = block.getDetails() == null ? y : blocks(g, block.getDetails(), area, x + PAD, width - PAD, y, draw);
		around.remove(around.size() - 1);
		return y + PAD;
	}

	private void fold(String line)
	{
		if (!unfolded.remove(line))
		{
			unfolded.add(line);
		}
	}

	/** Words in several colors, separated by commas and wrapped together */
	private int spans(Graphics2D g, List<Span> spans, Rectangle area, int x, int width, int y, boolean draw)
	{
		FontMetrics metrics = g.getFontMetrics();
		int space = metrics.charWidth(' ');
		int at = 0;
		y += LINE;
		for (Span span : spans)
		{
			boolean last = span == spans.get(spans.size() - 1);
			boolean hover = false;
			List<Rectangle> places = new ArrayList<>();
			String[] words = span.getText().split(" ");
			for (int i = 0; i < words.length; i++)
			{
				int size = metrics.stringWidth(words[i]);
				if (at > 0 && at + size > width)
				{
					at = 0;
					y += LINE;
				}
				if (draw)
				{
					Rectangle place = new Rectangle(x + at, y - LINE + 1, size + space, LINE).intersection(area);
					if (span.getHowTo() != null && !place.isEmpty())
					{
						places.add(place);
						hover |= place.contains(mouse);
					}
					text(g, words[i], x + at, y - 3, span.getColor());
					if (span.isStrike())
					{
						g.drawLine(x + at, y - 7, x + at + size + (i < words.length - 1 ? space : 0), y - 7);
					}
				}
				at += size;
				if (i == words.length - 1 && !last)
				{
					if (draw)
					{
						text(g, ",", x + at, y - 3, Palette.MUTED);
					}
					at += metrics.charWidth(',');
				}
				at += space;
			}
			if (hover && !unfolded.contains(span.getText()))
			{
				tip = span.getHowTo().tip();
			}
			places.forEach(place -> clicks.put(place, () -> fold(span.getText())));
		}
		return y;
	}

	private int grid(Graphics2D g, Page.Grid grid, Rectangle area, int x, int y, boolean draw)
	{
		int columns = grid.getWidths().length;
		int rows = (grid.getCells().size() + columns - 1) / columns;
		if (draw)
		{
			int left = x;
			for (int i = 0; i < grid.getCells().size(); i++)
			{
				left = i % columns == 0 ? x : left + grid.getWidths()[(i - 1) % columns];
				Rectangle box = new Rectangle(left, y + i / columns * grid.getRowHeight(), grid.getWidths()[i % columns], grid.getRowHeight());
				if (seen(box.y, box.height, area))
				{
					cell(g, grid.getCells().get(i), box, area);
				}
			}
		}
		return y + rows * grid.getRowHeight();
	}

	private void cell(Graphics2D g, Cell cell, Rectangle box, Rectangle area)
	{
		Rectangle inner = new Rectangle(box.x, box.y, box.width - 2, box.height - 2);
		Rectangle seen = inner.intersection(area);
		boolean hover = seen.contains(mouse);
		if (cell.getNeed() > 0)
		{
			boolean full = cell.getHave() >= cell.getNeed();
			g.setColor(Palette.TRACK);
			g.fill(inner);
			g.setColor(full ? Palette.FILL_DONE : Palette.FILL);
			g.fillRect(inner.x, inner.y, inner.width * cell.getHave() / cell.getNeed(), inner.height);
			g.setColor(hover ? Palette.ORANGE : Palette.EDGE_DARK);
			g.drawRect(inner.x, inner.y, inner.width - 1, inner.height - 1);
			center(g, cell.getText(), inner, hover ? Color.WHITE : cell.getColor());
		}
		else if (cell.getIcon() == null)
		{
			center(g, cell.getText(), inner, cell.getColor(), cell.getColor() == Palette.TEXT);
		}
		else
		{
			g.setColor(hover ? Palette.ROW_HOVER : Palette.TRACK);
			g.fill(inner);
			Composite before = g.getComposite();
			if (cell.isDim())
			{
				g.setComposite(AlphaComposite.SrcOver.derive(0.6f));
			}
			icons.draw(g, cell.getIcon(), inner.x + 4, inner.y, 22, inner.height);
			g.setComposite(before);
			center(g, cell.getText(), new Rectangle(inner.x + 26, inner.y, inner.width - 28, inner.height), cell.getColor());
		}
		if (hover)
		{
			tip = cell.getTip();
		}
		if (cell.getAction() != null && !seen.isEmpty())
		{
			clicks.put(seen, () -> act(cell.getAction()));
		}
	}

	private void bar(Graphics2D g, Block block, Rectangle area, int x, int y, int width)
	{
		Rectangle row = new Rectangle(x, y, width, LINE + 12).intersection(area);
		boolean clicks = block.getAction() != null && !row.isEmpty();
		boolean hover = clicks && row.contains(mouse);
		if (clicks)
		{
			this.clicks.put(row, () -> act(block.getAction()));
		}
		if (block.getIcon() != null)
		{
			if (seen(y, ICON, area))
			{
				icon(g, block.getIcon(), x, y + 5, block.getColor());
			}
			x += INDENT;
			width -= INDENT;
		}
		text(g, block.getText(), x, y + 12, hover ? Color.WHITE : clicks ? Palette.ORANGE : Palette.TEXT);
		text(g, block.getRight(), x + width - g.getFontMetrics().stringWidth(block.getRight()), y + 12, Palette.TEXT);
		g.setColor(Palette.TRACK);
		g.fillRect(x, y + LINE, width, 10);
		g.setColor(Palette.FILL);
		g.fillRect(x, y + LINE, share(width, block.getHave(), block.getNeed()), 10);
		g.setColor(hover ? Palette.YELLOW : Palette.EDGE_DARK);
		g.drawRect(x, y + LINE, width - 1, 9);
		if (block.getGoal() > 0)
		{
			int at = x + share(width, block.getGoal(), block.getNeed());
			g.setColor(Palette.EDGE_DARK);
			g.fillRect(at - 2, y + LINE - 2, 5, 14);
			g.setColor(Palette.YELLOW);
			g.fillRect(at - 1, y + LINE - 1, 3, 12);
		}
	}

	private static int share(int width, int have, int need)
	{
		return (int) Math.max(0, Math.min(width, (long) width * have / Math.max(1, need)));
	}

	/** One line over time. The value and date of the nearest point show under the mouse. */
	private void chart(Graphics2D g, SortedMap<String, Integer> points, Rectangle box, Rectangle area)
	{
		if (points.isEmpty())
		{
			return;
		}
		FontMetrics metrics = g.getFontMetrics();
		int low = Collections.min(points.values());
		int high = Collections.max(points.values());
		int step = Math.max(1, List.of(5, 10, 25, 50, 100, 250, 500, 1000).stream().filter(s -> (high - low) / s < 4).findFirst().orElse(1000));
		int bottom = low / step * step;
		int top = Math.max(bottom + step, (high + step - 1) / step * step);
		int labels = metrics.stringWidth(String.format("%,d", top)) + 8;
		Rectangle plot = new Rectangle(box.x + labels, box.y + 6, box.width - labels - 8, box.height - 28);

		for (int value = bottom; value <= top; value += step)
		{
			int y = plot.y + plot.height - share(plot.height, value - bottom, top - bottom);
			g.setColor(Palette.ROW_HOVER);
			g.drawLine(plot.x, y, plot.x + plot.width, y);
			String label = String.format("%,d", value);
			text(g, label, plot.x - 6 - metrics.stringWidth(label), y + 5, Palette.MUTED);
		}

		long first = LocalDate.parse(points.firstKey()).toEpochDay();
		long days = Math.max(1, LocalDate.parse(points.lastKey()).toEpochDay() - first);
		List<Point> line = new ArrayList<>();
		List<String> dates = new ArrayList<>(points.keySet());
		for (String date : dates)
		{
			int x = plot.x + (int) (plot.width * (LocalDate.parse(date).toEpochDay() - first) / days);
			line.add(new Point(x, plot.y + plot.height - share(plot.height, points.get(date) - bottom, top - bottom)));
		}
		text(g, day(dates.get(0)), plot.x, plot.y + plot.height + 18, Palette.MUTED);
		if (dates.size() > 1)
		{
			String end = day(points.lastKey());
			text(g, end, plot.x + plot.width - metrics.stringWidth(end), plot.y + plot.height + 18, Palette.MUTED);
		}

		int near = 0;
		for (int i = 0; i < line.size(); i++)
		{
			near = Math.abs(line.get(i).x - mouse.x) < Math.abs(line.get(near).x - mouse.x) ? i : near;
		}
		boolean hover = box.contains(mouse) && area.contains(mouse);
		if (hover)
		{
			g.setColor(Palette.EDGE_LIGHT);
			g.drawLine(line.get(near).x, plot.y, line.get(near).x, plot.y + plot.height);
			tip = List.of(day(dates.get(near)) + "\t" + String.format("%,d", points.get(dates.get(near))));
		}
		g.setStroke(new BasicStroke(2));
		g.setColor(Palette.ORANGE);
		for (int i = 1; i < line.size(); i++)
		{
			g.drawLine(line.get(i - 1).x, line.get(i - 1).y, line.get(i).x, line.get(i).y);
		}
		g.setStroke(new BasicStroke(1));
		for (int i = 0; i < line.size(); i++)
		{
			g.setColor(Palette.PANEL);
			g.fillRect(line.get(i).x - 5, line.get(i).y - 5, 10, 10);
			g.setColor(hover && i == near ? Color.WHITE : Palette.ORANGE);
			g.fillRect(line.get(i).x - 4, line.get(i).y - 4, 8, 8);
		}
	}

	static String day(String date)
	{
		return LocalDate.parse(date).format(DAY);
	}

	/** Icons the window draws itself, and the ones that are pictures */
	private void icon(Graphics2D g, String icon, int x, int y, Color color)
	{
		if (icon.startsWith("pick:"))
		{
			g.setColor(Palette.TRACK);
			g.fillOval(x + 3, y + 2, 12, 12);
			g.setColor(Palette.EDGE_LIGHT);
			g.drawOval(x + 3, y + 2, 12, 12);
			if (icon.equals("pick:on"))
			{
				g.setColor(Palette.YELLOW);
				g.fillOval(x + 6, y + 5, 7, 7);
			}
			return;
		}
		if (!icon.startsWith("tick:") && !icon.equals("sort"))
		{
			icons.draw(g, icon, x, y, ICON, ICON);
			return;
		}
		if (icon.equals("sort"))
		{
			triangle(g, x + ICON / 2, y + ICON / 2, true, color);
			return;
		}
		g.setColor(Palette.TRACK);
		g.fillRect(x + 2, y + 2, 13, 13);
		g.setColor(Palette.EDGE_LIGHT);
		g.drawRect(x + 2, y + 2, 13, 13);
		if (icon.equals("tick:on"))
		{
			g.setColor(Palette.GREEN);
			g.setStroke(new BasicStroke(2));
			g.drawLine(x + 5, y + 9, x + 7, y + 12);
			g.drawLine(x + 7, y + 12, x + 12, y + 5);
			g.setStroke(new BasicStroke(1));
		}
	}

	static void triangle(Graphics2D g, int x, int y, boolean down, Color color)
	{
		g.setColor(color);
		if (down)
		{
			g.fillPolygon(new int[]{x - 5, x + 5, x}, new int[]{y - 2, y - 2, y + 4}, 3);
		}
		else
		{
			g.fillPolygon(new int[]{x - 2, x - 2, x + 4}, new int[]{y - 5, y + 5, y}, 3);
		}
	}

	static boolean seen(int y, int height, Rectangle area)
	{
		return y + height > area.y && y < area.y + area.height;
	}

	static void bevel(Graphics2D g, Rectangle r)
	{
		g.setColor(Palette.EDGE_DARK);
		g.drawRect(r.x, r.y, r.width - 1, r.height - 1);
		g.setColor(Palette.EDGE_LIGHT);
		g.drawLine(r.x + 1, r.y + 1, r.x + r.width - 3, r.y + 1);
		g.drawLine(r.x + 1, r.y + 1, r.x + 1, r.y + r.height - 3);
	}

	static void center(Graphics2D g, String text, Rectangle area, Color color)
	{
		center(g, text, area, color, false);
	}

	static void center(Graphics2D g, String text, Rectangle area, Color color, boolean left)
	{
		FontMetrics metrics = g.getFontMetrics();
		int x = left ? area.x : area.x + (area.width - metrics.stringWidth(text)) / 2;
		int y = area.y + (area.height - metrics.getHeight()) / 2 + metrics.getAscent();
		text(g, text, x, y, color);
	}

	static void text(Graphics2D g, String text, int x, int y, Color color)
	{
		g.setColor(Color.BLACK);
		g.drawString(text, x + 1, y + 1);
		g.setColor(color);
		g.drawString(text, x, y);
	}

	static List<String> wrap(String text, FontMetrics metrics, int width)
	{
		List<String> lines = new ArrayList<>();
		String indent = text.startsWith("   ") ? "   " : "";
		StringBuilder line = new StringBuilder(indent);
		for (String word : text.trim().split(" "))
		{
			if (line.length() > indent.length() && metrics.stringWidth(line + " " + word) > width)
			{
				lines.add(line.toString());
				line = new StringBuilder(indent);
			}
			if (line.length() > indent.length())
			{
				line.append(' ');
			}
			line.append(word);
		}
		lines.add(line.toString());
		return lines;
	}
}
