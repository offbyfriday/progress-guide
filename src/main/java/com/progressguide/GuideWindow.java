package com.progressguide;

import com.progressguide.Page.Block;
import com.progressguide.Page.Cell;
import com.progressguide.Page.Kind;
import com.progressguide.Page.Mark;
import com.progressguide.Page.Span;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.function.Consumer;
import net.runelite.client.ui.FontManager;

/**
 * Draws the guide and answers clicks on it. Drawing happens on the client thread and clicks on the
 * AWT thread, so every entry point is synchronized.
 */
class GuideWindow
{
	static final int WIDTH = 600;
	static final int HEIGHT = 414;
	private static final int TITLE = 26;
	private static final int TABS = 38;
	private static final int MENU = 178;
	private static final int BAR = 12;
	private static final int PAD = 8;
	private static final int ROW = 20;
	private static final int LINE = 16;
	/** Square that holds an icon in a line of text, and the gap after it */
	private static final int ICON = 18;
	private static final int INDENT = ICON + 5;
	private static final int TITLE_ICON = 32;
	private static final int CHART = 220;
	/** Room for the triangle on a line that opens */
	private static final int FOLD = 16;
	private static final Color TIP = new Color(0xFFFFA0);
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);
	private static final int TOP = TITLE + TABS + 4;
	private static final int VIEW = HEIGHT - TOP - 6;

	private static final Rectangle CLOSE = new Rectangle(WIDTH - 26, 4, 20, 19);
	private static final Rectangle MENU_AREA = new Rectangle(6, TOP, MENU, VIEW);
	/** Where a page's overview goes, with the Back button above it */
	private static final Rectangle BACK = new Rectangle(6, TOP, MENU, 24);
	private static final Rectangle ASIDE_AREA = new Rectangle(6, TOP + 26, MENU, VIEW - 26);
	/** Asks the plugin for a text field, and to take it away again */
	static final String START_SEARCH = "search:start";
	/** Followed by the name of a wiki page, which opens in the browser */
	static final String WIKI = "wiki:";
	static final String END_SEARCH = "search:end";
	/** The two halves of the Route tab, and the search bar under them */
	private static final List<String> HALVES = List.of("Route", QuestPages.TAB);
	private static final Rectangle HALVES_AREA = new Rectangle(6, TOP, MENU, 24);
	private static final Rectangle SEARCH = new Rectangle(6, TOP + 26, MENU, 22);
	private static final Rectangle CLEAR = new Rectangle(MENU - 14, TOP + 26, 20, 22);
	private static final int LONGEST_SEARCH = 22;
	private static final Rectangle PAGE_AREA = new Rectangle(MENU + 10, TOP, WIDTH - MENU - 16, VIEW);

	/** Actions this window carries out itself. The rest go to the plugin. */
	static final String OPEN = "open:";
	/** Opens a page of a certain tab, as in turn:Questing/Cook's Assistant */
	static final String TURN = "turn:";
	/** Tells the plugin that a page was opened, for pages that are only filled in once they are */
	static final String LOOK = "look:";
	static final String PLAN = "Get Ready";

	private final Icons icons;
	private final Map<String, String> tabIcons;
	/** Carries out what the window can't: follow:quest, unlock:id and sort:order */
	private final Consumer<String> plugin;
	private final Map<Rectangle, Runnable> clicks = new LinkedHashMap<>();
	private final Map<String, String> openPages = new HashMap<>();
	/** Lines whose details are showing */
	private final Set<String> unfolded = new HashSet<>();
	/** The small window under the mouse, drawn last. Empty for none. */
	private List<String> tip = Collections.emptyList();
	private Map<String, List<Page>> tabs = Collections.emptyMap();
	private String tab;
	/** Tab and page the plan was switched on from, or null */
	private String[] beforePlan;
	private int menuScroll;
	private int pageScroll;
	private int menuHeight;
	private int pageHeight;
	private Point position = new Point(60, 40);
	private Point mouse = new Point(-1, -1);
	private Point dragFrom;
	private Rectangle scrolling;
	private boolean visible;
	private String search = "";
	private boolean typing;

	GuideWindow(Icons icons, Map<String, String> tabIcons, Consumer<String> plugin)
	{
		this.plugin = plugin;
		this.icons = icons;
		this.tabIcons = tabIcons;
	}

	synchronized boolean isVisible()
	{
		return visible;
	}

	synchronized void setVisible(boolean visible)
	{
		endSearch();
		this.visible = visible;
		dragFrom = null;
		scrolling = null;
	}

	synchronized Point getPosition()
	{
		return new Point(position);
	}

	synchronized void setPosition(Point position)
	{
		this.position = new Point(position);
	}

	synchronized void setTabs(Map<String, List<Page>> tabs)
	{
		this.tabs = tabs;
		if (!tabs.containsKey(tab))
		{
			tab = tabs.keySet().stream().findFirst().orElse(null);
		}
	}

	synchronized void open(String tab, String page)
	{
		if (!tab.equals(this.tab))
		{
			menuScroll = 0;
		}
		this.tab = tab;
		openPages.put(tab, page);
		pageScroll = 0;
		look();
	}

	private void look()
	{
		if (tab.equals(QuestPages.TAB))
		{
			plugin.accept(LOOK + tab);
		}
	}

	synchronized boolean isOpen(String tab)
	{
		return visible && tab.equals(this.tab);
	}

	/** Turns to the plan, keeping the page this was asked on. */
	synchronized void openPlan()
	{
		if (!openTitle().equals(PLAN))
		{
			beforePlan = new String[]{tab, openTitle()};
			open("Overview", PLAN);
		}
	}

	/** Forgets which pages were open, for a character with other pages. */
	synchronized void forget()
	{
		openPages.clear();
		unfolded.clear();
		beforePlan = null;
		search = "";
		typing = false;
		menuScroll = 0;
		pageScroll = 0;
	}

	/** Turns to a tab, on the page it would open by itself. */
	synchronized void show(String tab)
	{
		openPages.remove(tab);
		openTab(tab);
	}

	/** Returns from the plan to the page it was asked on. Stays put when that isn't known, or when another page is open. */
	synchronized void leavePlan()
	{
		if (beforePlan != null && openTitle().equals(PLAN))
		{
			open(beforePlan[0], beforePlan[1]);
		}
		beforePlan = null;
	}

	/** Title of the page showing now */
	synchronized String openTitle()
	{
		return openTitle(tab);
	}

	/** Title of the page a tab is on, or empty when it has none */
	synchronized String openTitle(String tab)
	{
		List<Page> pages = tabs.getOrDefault(tab, Collections.emptyList());
		return pages.isEmpty() ? "" : pages.get(openPage(tab, pages)).title;
	}

	private void act(String action)
	{
		if (action.startsWith(TURN))
		{
			int slash = action.indexOf('/');
			search = "";
			menuScroll = 0;
			open(action.substring(TURN.length(), slash), action.substring(slash + 1));
		}
		else if (action.startsWith(OPEN))
		{
			String page = action.substring(OPEN.length());
			String home = tabs.keySet().stream().filter(name -> tabs.get(name).stream().anyMatch(p -> p.title.equals(page))).findFirst().orElse(tab);
			boolean here = tabs.get(tab).stream().anyMatch(p -> p.title.equals(page));
			open(here ? tab : home, page);
			menuScroll = 0;
		}
		else
		{
			// Whatever the click changes, this page stays open
			openPages.put(tab, openTitle());
			plugin.accept(action);
		}
	}

	private synchronized void openTab(String name)
	{
		tab = name;
		menuScroll = 0;
		pageScroll = 0;
		look();
	}

	// Search, in the Questing half of the Route tab

	synchronized boolean isTyping()
	{
		return visible && typing;
	}

	synchronized void stopTyping()
	{
		typing = false;
	}

	/** Ends the search from outside the text field */
	synchronized void endSearch()
	{
		if (typing)
		{
			typing = false;
			plugin.accept(END_SEARCH);
		}
	}

	synchronized String getSearch()
	{
		return search;
	}

	synchronized void setSearch(String text)
	{
		search = text.length() > LONGEST_SEARCH ? text.substring(0, LONGEST_SEARCH) : text;
		menuScroll = 0;
	}

	synchronized void clearSearch()
	{
		search = "";
		typing = false;
		menuScroll = 0;
	}

	synchronized void openFirstFound()
	{
		typing = false;
		if (!search.trim().isEmpty())
		{
			tabs.getOrDefault(QuestPages.TAB, Collections.emptyList()).stream().filter(this::isFound).findFirst()
				.ifPresent(page -> open(QuestPages.TAB, page.title));
		}
	}

	private boolean isFound(Page page)
	{
		return !tab.equals(QuestPages.TAB) || search.trim().isEmpty() || QuestPages.matches(page.title, search);
	}

	/** The page picked in this tab, or the next step to do when none was. */
	private int openPage(String tab, List<Page> pages)
	{
		String picked = openPages.get(tab);
		for (int i = 0; i < pages.size(); i++)
		{
			if (pages.get(i).title.equals(picked))
			{
				return i;
			}
		}
		for (int i = 0; i < pages.size(); i++)
		{
			if (pages.get(i).mark == Mark.NEXT)
			{
				return i;
			}
		}
		return 0;
	}

	// Mouse, in canvas coordinates

	synchronized boolean contains(Point point)
	{
		return visible && new Rectangle(position.x, position.y, WIDTH, HEIGHT).contains(point);
	}

	synchronized boolean isBusy()
	{
		return dragFrom != null || scrolling != null;
	}

	synchronized void press(Point point)
	{
		boolean typed = typing;
		typing = false;
		click(local(point));
		if (typed && !typing)
		{
			plugin.accept(END_SEARCH);
		}
	}

	private void click(Point at)
	{
		if (CLOSE.contains(at))
		{
			setVisible(false);
			return;
		}
		if (at.y < TITLE)
		{
			dragFrom = at;
			return;
		}
		for (Rectangle area : List.of(side(), PAGE_AREA))
		{
			if (track(area).contains(at))
			{
				scrolling = area;
				scrollTo(at.y);
				return;
			}
		}
		for (Map.Entry<Rectangle, Runnable> click : clicks.entrySet())
		{
			if (click.getKey().contains(at))
			{
				click.getValue().run();
				return;
			}
		}
	}

	synchronized void drag(Point point)
	{
		if (dragFrom != null)
		{
			position = new Point(point.x - dragFrom.x, point.y - dragFrom.y);
		}
		else if (scrolling != null)
		{
			scrollTo(local(point).y);
		}
	}

	synchronized void release()
	{
		dragFrom = null;
		scrolling = null;
	}

	synchronized void move(Point point)
	{
		mouse = local(point);
	}

	synchronized void wheel(Point point, int notches)
	{
		if (side().contains(local(point)))
		{
			menuScroll += notches * ROW * 2;
		}
		else
		{
			pageScroll += notches * LINE * 3;
		}
	}

	/** The scrolling area left of the page */
	private Rectangle side()
	{
		List<Page> pages = tabs.getOrDefault(tab, Collections.emptyList());
		return pages.isEmpty() || pages.get(openPage(tab, pages)).aside == null ? menu() : ASIDE_AREA;
	}

	/** The side menu, below what sits on top of it */
	private Rectangle menu()
	{
		int top = !HALVES.contains(tab) ? 0 : tab.equals(QuestPages.TAB) ? 50 : 26;
		return new Rectangle(MENU_AREA.x, MENU_AREA.y + top, MENU_AREA.width, MENU_AREA.height - top);
	}

	private Point local(Point point)
	{
		return new Point(point.x - position.x, point.y - position.y);
	}

	private static Rectangle track(Rectangle area)
	{
		return new Rectangle(area.x + area.width - BAR, area.y, BAR, area.height);
	}

	private void scrollTo(int y)
	{
		int height = scrolling == PAGE_AREA ? pageHeight : menuHeight;
		int target = (y - scrolling.y) * height / scrolling.height - scrolling.height / 2;
		if (scrolling != PAGE_AREA)
		{
			menuScroll = target;
		}
		else
		{
			pageScroll = target;
		}
	}

	// Drawing

	/** Keeps the whole window on the canvas. */
	synchronized void fit(Dimension canvas)
	{
		position.x = Math.max(0, Math.min(position.x, canvas.width - WIDTH));
		position.y = Math.max(0, Math.min(position.y, canvas.height - HEIGHT));
	}

	/** Draws with the window's top left corner at the origin. */
	synchronized void draw(Graphics2D g)
	{
		clicks.clear();
		tip = Collections.emptyList();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
		g.setStroke(new BasicStroke(1));

		g.setColor(Palette.BACK);
		g.fillRect(0, 0, WIDTH, HEIGHT);
		bevel(g, new Rectangle(0, 0, WIDTH, HEIGHT));
		bevel(g, new Rectangle(3, 3, WIDTH - 6, HEIGHT - 6));

		g.setFont(FontManager.getRunescapeBoldFont());
		center(g, "Progress Guide", new Rectangle(0, 3, WIDTH, TITLE - 3), Palette.ORANGE);
		center(g, "X", CLOSE, CLOSE.contains(mouse) ? Color.WHITE : Palette.ORANGE);
		bevel(g, CLOSE);

		drawTabs(g);
		List<Page> pages = tabs.getOrDefault(tab, Collections.emptyList());
		if (pages.isEmpty())
		{
			return;
		}
		int open = openPage(tab, pages);
		Page page = pages.get(open);
		if (page.aside == null)
		{
			if (HALVES.contains(tab))
			{
				drawHalves(g);
			}
			drawMenu(g, pages, open);
		}
		else
		{
			drawAside(g, page);
		}
		pageHeight = drawBlocks(g, page, PAGE_AREA, pageScroll);
		pageScroll = clamp(pageScroll, pageHeight, PAGE_AREA);
		drawTip(g);
	}

	private void drawTabs(Graphics2D g)
	{
		g.setFont(FontManager.getRunescapeSmallFont());
		List<String> names = new ArrayList<>(tabs.keySet());
		names.remove(QuestPages.TAB);
		int width = (WIDTH - 12) / Math.max(1, names.size());
		int x = 6;
		for (String name : names)
		{
			Rectangle area = new Rectangle(x, TITLE, width - 2, TABS);
			boolean open = name.equals(tab) || HALVES.contains(name) && HALVES.contains(tab);
			g.setColor(open ? Palette.ROW_OPEN : area.contains(mouse) ? Palette.ROW_HOVER : Palette.PANEL);
			g.fill(area);
			bevel(g, area);
			icons.draw(g, tabIcons.get(name), area.x, area.y + 3, area.width, ICON);
			center(g, name, new Rectangle(area.x, area.y + ICON + 3, area.width, TABS - ICON - 4), open ? Color.WHITE : Palette.ORANGE);
			clicks.put(area, () -> openTab(name));
			x += width;
		}
	}

	/** Switches between the route and every quest, with a search bar for the quests */
	private void drawHalves(Graphics2D g)
	{
		g.setFont(FontManager.getRunescapeSmallFont());
		for (int i = 0; i < HALVES.size(); i++)
		{
			String name = HALVES.get(i);
			Rectangle half = new Rectangle(HALVES_AREA.x + i * MENU / 2, HALVES_AREA.y, MENU / 2, HALVES_AREA.height);
			boolean open = name.equals(tab);
			g.setColor(open ? Palette.ROW_OPEN : half.contains(mouse) ? Palette.ROW_HOVER : Palette.PANEL);
			g.fill(half);
			bevel(g, half);
			center(g, name, half, open ? Color.WHITE : Palette.ORANGE);
			clicks.put(half, () -> openTab(name));
		}
		if (!tab.equals(QuestPages.TAB))
		{
			return;
		}
		g.setColor(Palette.TRACK);
		g.fill(SEARCH);
		bevel(g, SEARCH);
		g.setColor(typing ? Palette.YELLOW : SEARCH.contains(mouse) ? Palette.EDGE_LIGHT : Palette.EDGE_DARK);
		g.drawRect(SEARCH.x, SEARCH.y, SEARCH.width - 1, SEARCH.height - 1);
		boolean empty = search.isEmpty() && !typing;
		text(g, empty ? "Search quests" : search + (typing ? "|" : ""), SEARCH.x + PAD, SEARCH.y + 16, empty ? Palette.MUTED : Color.WHITE);
		if (!search.isEmpty())
		{
			center(g, "X", CLEAR, CLEAR.contains(mouse) ? Color.WHITE : Palette.ORANGE);
			clicks.put(CLEAR, this::clearSearch);
		}
		clicks.put(SEARCH, () ->
		{
			typing = true;
			plugin.accept(START_SEARCH);
		});
	}

	private void drawMenu(Graphics2D g, List<Page> pages, int open)
	{
		Rectangle area = menu();
		int width = MENU - BAR;
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics metrics = g.getFontMetrics();

		List<List<String>> names = new ArrayList<>();
		menuHeight = 0;
		String group = null;
		for (Page page : pages)
		{
			if (!isListed(page))
			{
				names.add(Collections.emptyList());
				continue;
			}
			if (page.group != null && !page.group.equals(group))
			{
				menuHeight += ROW;
			}
			group = page.group;
			List<String> name = wrap(page.title, metrics, width - 2 * PAD - INDENT);
			names.add(name);
			menuHeight += name.size() * LINE + 6;
		}
		menuScroll = clamp(menuScroll, menuHeight, area);

		Shape clip = panel(g, area);
		int y = area.y - menuScroll;
		if (names.stream().allMatch(List::isEmpty))
		{
			text(g, "No quest found.", area.x + PAD, y + 20, Palette.MUTED);
		}
		group = null;
		for (int i = 0; i < pages.size(); i++)
		{
			Page page = pages.get(i);
			if (!isListed(page))
			{
				continue;
			}
			if (page.group != null && !page.group.equals(group))
			{
				g.setColor(Palette.TRACK);
				g.fillRect(MENU_AREA.x, y, width, ROW);
				text(g, page.group, MENU_AREA.x + PAD, y + 15, Palette.MUTED);
				y += ROW;
			}
			group = page.group;

			Rectangle row = new Rectangle(MENU_AREA.x, y, width, names.get(i).size() * LINE + 6);
			Rectangle seen = row.intersection(area);
			boolean hover = !seen.isEmpty() && seen.contains(mouse);
			if (i == open || hover)
			{
				g.setColor(i == open ? Palette.ROW_OPEN : Palette.ROW_HOVER);
				g.fill(row);
			}
			Color color = i == open ? Color.WHITE : markColor(page.mark);
			if (!seen.isEmpty())
			{
				icons.draw(g, page.icon, MENU_AREA.x + PAD - 2, y + (row.height - ICON) / 2, ICON, ICON);
			}
			for (String line : names.get(i))
			{
				int left = MENU_AREA.x + PAD + INDENT - 2;
				text(g, line, left, y + 15, color);
				if (page.mark == Mark.DONE)
				{
					g.drawLine(left, y + 11, left + metrics.stringWidth(line), y + 11);
				}
				y += LINE;
			}
			y += 6;
			g.setColor(Palette.EDGE_DARK);
			g.drawLine(row.x, y - 1, row.x + width, y - 1);
			if (!seen.isEmpty())
			{
				clicks.put(seen, () -> open(tab, page.title));
			}
		}
		g.setClip(clip);
		scrollbar(g, area, menuScroll, menuHeight);
	}

	private boolean isListed(Page page)
	{
		return page.listed && isFound(page);
	}

	/** What a page needs at a glance, in place of the side menu, with a Back button above it */
	private void drawAside(Graphics2D g, Page page)
	{
		boolean hover = BACK.contains(mouse);
		g.setColor(hover ? Palette.ROW_HOVER : Palette.PANEL);
		g.fill(BACK);
		bevel(g, BACK);
		g.setFont(FontManager.getRunescapeBoldFont());
		center(g, "< Back", BACK, hover ? Color.WHITE : Palette.ORANGE);
		clicks.put(BACK, () -> act(OPEN + page.back));

		menuHeight = drawBlocks(g, page.aside, ASIDE_AREA, menuScroll);
		menuScroll = clamp(menuScroll, menuHeight, ASIDE_AREA);
	}

	/** Draws a page's title and lines into an area, and returns how tall they are. */
	private int drawBlocks(Graphics2D g, Page page, Rectangle area, int scroll)
	{
		Shape clip = panel(g, area);
		// The height is only known after the text is wrapped, so measure first and then draw
		int height = layout(g, page, area, 0, false);
		int from = clamp(scroll, height, area);
		layout(g, page, area, area.y - from, true);
		g.setClip(clip);
		scrollbar(g, area, from, height);
		return height;
	}

	private int layout(Graphics2D g, Page page, Rectangle area, int top, boolean draw)
	{
		int x = area.x + PAD;
		int width = area.width - BAR - 2 * PAD;
		int y = top + PAD;
		if (!page.title.isEmpty())
		{
			y = title(g, page, x, width, y, draw);
		}
		return blocks(g, page.blocks, area, x, width, y, draw) + PAD - top;
	}

	private int title(Graphics2D g, Page page, int x, int width, int y, boolean draw)
	{
		g.setFont(FontManager.getRunescapeBoldFont());
		int indent = page.icon == null ? 0 : TITLE_ICON + 8;
		List<String> title = wrap(page.title, g.getFontMetrics(), width - indent);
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
		}
		return y + height + (page.icon == null ? 0 : 4);
	}

	private int blocks(Graphics2D g, List<Block> blocks, Rectangle area, int x, int width, int y, boolean draw)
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
						chart(g, block.getPoints(), new Rectangle(x, y + 6, width, CHART));
					}
					y += CHART + 12;
					break;
				case SPANS:
					y = spans(g, block.getSpans(), x + PAD, width - PAD, y, draw) + 3;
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
		boolean folds = block.getDetails() != null;
		boolean open = folds && unfolded.contains(block.getText());
		List<String> lines = wrap(block.getText(), g.getFontMetrics(), x + width - left - (folds ? FOLD : 0));
		Color color = block.getColor();
		if (draw && (folds || block.getAction() != null))
		{
			Rectangle row = new Rectangle(x, y, width, Math.max(ICON, lines.size() * LINE + 2)).intersection(area);
			if (!row.isEmpty())
			{
				clicks.put(row, folds ? () -> fold(block.getText()) : () -> act(block.getAction()));
				color = row.contains(mouse) ? Color.WHITE : color;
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
		return open ? blocks(g, block.getDetails(), area, x + PAD, width - PAD, y, draw) + PAD : y;
	}

	private void fold(String line)
	{
		if (!unfolded.remove(line))
		{
			unfolded.add(line);
		}
	}

	/** Words in several colors, separated by commas and wrapped together */
	private static int spans(Graphics2D g, List<Span> spans, int x, int width, int y, boolean draw)
	{
		FontMetrics metrics = g.getFontMetrics();
		int space = metrics.charWidth(' ');
		int at = 0;
		y += LINE;
		for (Span span : spans)
		{
			boolean last = span == spans.get(spans.size() - 1);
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
	private void chart(Graphics2D g, SortedMap<String, Integer> points, Rectangle box)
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
		boolean hover = box.contains(mouse) && PAGE_AREA.contains(mouse);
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

	/** The small window under the mouse, like the one over a skill in the game */
	private void drawTip(Graphics2D g)
	{
		if (tip.isEmpty())
		{
			return;
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics metrics = g.getFontMetrics();
		int width = tip.stream().mapToInt(line -> metrics.stringWidth(line.replace("\t", "")) + (line.contains("\t") ? 14 : 0)).max().orElse(0) + 12;
		int height = tip.size() * LINE + 8;
		int x = Math.max(4, Math.min(mouse.x + 10, WIDTH - width - 4));
		int y = mouse.y + 22 + height > HEIGHT ? mouse.y - height - 4 : mouse.y + 22;
		g.setColor(TIP);
		g.fillRect(x, y, width, height);
		g.setColor(Color.BLACK);
		g.drawRect(x, y, width - 1, height - 1);
		for (String line : tip)
		{
			String[] part = line.split("\t");
			y += LINE;
			g.drawString(part[0], x + 6, y);
			if (part.length > 1)
			{
				g.drawString(part[1], x + width - 6 - metrics.stringWidth(part[1]), y);
			}
		}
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

	private static void triangle(Graphics2D g, int x, int y, boolean down, Color color)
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

	private static boolean seen(int y, int height, Rectangle area)
	{
		return y + height > area.y && y < area.y + area.height;
	}

	private static Color markColor(Mark mark)
	{
		switch (mark)
		{
			case DONE:
				return Palette.GREEN;
			case NEXT:
				return Palette.YELLOW;
			case SHORT:
				return Palette.RED;
			default:
				return Palette.ORANGE;
		}
	}

	private static int clamp(int scroll, int height, Rectangle area)
	{
		return Math.max(0, Math.min(scroll, height - area.height));
	}

	/** Fills a panel and clips drawing to it. Returns the clip to put back. */
	private static Shape panel(Graphics2D g, Rectangle area)
	{
		Shape clip = g.getClip();
		g.setColor(Palette.PANEL);
		g.fill(area);
		g.clip(area);
		return clip;
	}

	private void scrollbar(Graphics2D g, Rectangle area, int scroll, int height)
	{
		Rectangle track = track(area);
		g.setColor(Palette.TRACK);
		g.fill(track);
		if (height > area.height)
		{
			int size = Math.max(20, area.height * area.height / height);
			int y = track.y + (area.height - size) * scroll / (height - area.height);
			Rectangle thumb = new Rectangle(track.x, y, track.width, size);
			g.setColor(area.equals(scrolling) || track.contains(mouse) ? Palette.ROW_OPEN : Palette.ROW_HOVER);
			g.fill(thumb);
			bevel(g, thumb);
		}
		bevel(g, area);
	}

	private static void bevel(Graphics2D g, Rectangle r)
	{
		g.setColor(Palette.EDGE_DARK);
		g.drawRect(r.x, r.y, r.width - 1, r.height - 1);
		g.setColor(Palette.EDGE_LIGHT);
		g.drawLine(r.x + 1, r.y + 1, r.x + r.width - 3, r.y + 1);
		g.drawLine(r.x + 1, r.y + 1, r.x + 1, r.y + r.height - 3);
	}

	private static void center(Graphics2D g, String text, Rectangle area, Color color)
	{
		center(g, text, area, color, false);
	}

	private static void center(Graphics2D g, String text, Rectangle area, Color color, boolean left)
	{
		FontMetrics metrics = g.getFontMetrics();
		int x = left ? area.x : area.x + (area.width - metrics.stringWidth(text)) / 2;
		int y = area.y + (area.height - metrics.getHeight()) / 2 + metrics.getAscent();
		text(g, text, x, y, color);
	}

	private static void text(Graphics2D g, String text, int x, int y, Color color)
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
