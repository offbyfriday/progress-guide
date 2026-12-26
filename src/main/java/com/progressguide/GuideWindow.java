package com.progressguide;

import com.progressguide.Page.Mark;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.runelite.client.ui.FontManager;

/**
 * Draws the guide and answers clicks on it. Drawing happens on the client thread and clicks on the
 * AWT thread, so every entry point is synchronized.
 */
class GuideWindow extends PagePainter
{
	static final int WIDTH = 600;
	static final int HEIGHT = 414;
	private static final int TITLE = 26;
	private static final int TABS = 38;
	private static final int MENU = 178;
	private static final int BAR = 12;
	private static final int ROW = 20;
	private static final Color TIP = new Color(0xFFFFA0);
	private static final Color TIP_WARNING = new Color(0xA0, 0, 0);
	private static final int TIP_WIDTH = 270;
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

	private final Map<String, String> tabIcons;
	/** Carries out what the window can't: follow:quest, unlock:id and sort:order */
	private final Consumer<String> plugin;
	private final Map<String, String> openPages = new HashMap<>();
	private Map<String, List<Page>> tabs = Collections.emptyMap();
	private String tab;
	/** Tab and page the plan was switched on from, or null */
	private String[] beforePlan;
	private int menuScroll;
	private int pageScroll;
	private int menuHeight;
	private int pageHeight;
	private Point position = new Point(60, 40);
	private Point dragFrom;
	private Rectangle scrolling;
	private boolean visible;
	private String search = "";
	private boolean typing;
	/** Something is being typed over the chat, so Escape is not for this window */
	private volatile boolean asking;

	GuideWindow(Icons icons, Map<String, String> tabIcons, Consumer<String> plugin)
	{
		super(icons);
		this.plugin = plugin;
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

	@Override
	void act(String action)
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

	/** Opens a page from outside this window */
	synchronized void go(String action)
	{
		act(action);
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

	boolean isAsking()
	{
		return asking;
	}

	void setAsking(boolean asking)
	{
		this.asking = asking;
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

	/** The small window under the mouse, like the one over a skill in the game */
	private void drawTip(Graphics2D g)
	{
		if (tip.isEmpty())
		{
			return;
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics metrics = g.getFontMetrics();
		List<String> tip = new ArrayList<>();
		for (String line : this.tip)
		{
			boolean warning = line.startsWith(HowToGet.WARNING);
			List<String> lines = line.contains("\t") ? List.of(line) : wrap(warning ? line.substring(1) : line, metrics, TIP_WIDTH);
			lines.forEach(words -> tip.add(warning ? HowToGet.WARNING + words : words));
		}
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
			boolean warning = line.startsWith(HowToGet.WARNING);
			String[] part = (warning ? line.substring(1) : line).split("\t");
			g.setColor(warning ? TIP_WARNING : Color.BLACK);
			y += LINE;
			g.drawString(part[0], x + 6, y);
			if (part.length > 1)
			{
				g.drawString(part[1], x + width - 6 - metrics.stringWidth(part[1]), y);
			}
		}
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
}
