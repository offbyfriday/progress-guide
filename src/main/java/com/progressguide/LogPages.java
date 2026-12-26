package com.progressguide;

import com.progressguide.CollectionLog.Entry;
import com.progressguide.CollectionLog.Section;
import com.progressguide.Page.Mark;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * The collection log on the Drops tab: how full it is, what is nearly complete, and every page of it.
 */
@RequiredArgsConstructor
class LogPages
{
	static final String GROUP = "Collection Log";
	static final String ALL = "Your Collection Log";
	private static final String ICON = "item:22711";
	private static final int CLOSEST = 5;
	/** Items to have for each staff from The Collector. The last one is for nine tenths of the whole log. */
	private static final int[] RANKS = {100, 300, 500, 700, 900, 1000, 1100, 1200};
	private static final String[] RANK_NAMES = {"Bronze", "Iron", "Steel", "Black", "Mithril", "Adamant", "Rune", "Dragon"};
	private static final int ROUNDED = 25;

	private final GuideData data;

	/** Other tabs have a page called Bosses too */
	private static String title(Section section)
	{
		return section.getName().replaceAll("(?<=ss)es$|(?<!s)s$", "") + " Log";
	}

	List<Page> build(PlayerState state)
	{
		List<Page> pages = new ArrayList<>();
		pages.add(all(state));
		if (state.log != null)
		{
			state.log.getSections().forEach(section -> pages.add(page(section, state)));
		}
		return pages;
	}

	private Page all(PlayerState state)
	{
		Page page = new Page(ALL, GROUP, Mark.NONE, ICON);
		int size = state.logSize;
		if (size > 0)
		{
			page.bar("Items", state.logCount, size);
			rank(page, state.logCount, size);
		}
		else
		{
			page.text("Open your collection log once to see your progress here.", Palette.TEXT);
		}
		if (state.log == null)
		{
			return page;
		}
		Set<Integer> found = state.log.getFound();
		if (found.size() < state.logCount)
		{
			page.text(found.isEmpty() ? "To see every item, open your collection log and press its search button." :
				String.format("The guide has seen %,d of your items. Open your collection log and press its search button to see them all.", found.size()), Palette.ORANGE);
		}
		List<Section> sections = state.log.getSections();
		if (sections.size() == state.logTabs.size())
		{
			page.heading("Progress");
			for (int i = 0; i < sections.size(); i++)
			{
				int[] count = state.logTabs.get(i);
				if (count[1] > 0)
				{
					page.bar(sections.get(i).getName(), count[0], count[1]);
				}
				else
				{
					page.text(sections.get(i).getName(), Palette.TEXT);
				}
				page.icon(icon(sections.get(i).getEntries().get(0))).action(GuideWindow.OPEN + title(sections.get(i)));
			}
		}
		List<Entry> closest = sections.stream().flatMap(section -> section.getEntries().stream())
			.filter(entry -> entry.have(found) > 0 && entry.have(found) < entry.getItems().size())
			.sorted(Comparator.comparingInt(entry -> entry.getItems().size() - entry.have(found))).limit(CLOSEST).collect(Collectors.toList());
		if (!closest.isEmpty())
		{
			page.heading("Closest to Done");
			closest.forEach(entry -> line(page, entry, state));
		}
		if (!state.logLatest.isEmpty())
		{
			page.heading("Latest Items");
			state.logLatest.forEach((id, name) -> page.text(name, Palette.TEXT).icon("item:" + id));
		}
		return page;
	}

	private static void rank(Page page, int have, int size)
	{
		int gilded = size * 9 / 10 / ROUNDED * ROUNDED;
		for (int i = 0; i <= RANKS.length; i++)
		{
			boolean last = i == RANKS.length;
			int need = last ? gilded : RANKS[i];
			String name = last ? "Gilded" : RANK_NAMES[i];
			if (have < need)
			{
				page.text(String.format("%,d more for the %s staff of collection", need - have, name), Palette.MUTED);
				return;
			}
		}
		page.text("Every staff of collection is yours", Palette.GREEN);
	}

	private Page page(Section section, PlayerState state)
	{
		Page page = new Page(title(section), GROUP, Mark.NONE, icon(section.getEntries().get(0)));
		section.getEntries().forEach(entry -> line(page, entry, state));
		return page;
	}

	/** One page of the log, with its items behind a click */
	private void line(Page page, Entry entry, PlayerState state)
	{
		Set<Integer> found = state.log.getFound();
		int have = entry.have(found);
		int size = entry.getItems().size();
		Page items = new Page("", null, Mark.NONE, null);
		entry.getItems().forEach((id, name) ->
		{
			if (found.contains(id))
			{
				items.struck(name, true).icon("item:" + id);
			}
			else
			{
				items.text(name, Palette.TEXT).icon("item:" + id).howTo(data.howToGet(List.of(name), 1, state));
			}
		});
		String line = entry.getName() + " " + have + "/" + size;
		if (have == size)
		{
			page.struck(line, true);
		}
		else
		{
			page.text(found.isEmpty() ? entry.getName() : line, have > 0 ? Palette.YELLOW : Palette.TEXT);
		}
		page.icon(icon(entry)).details(items.blocks);
	}

	private static String icon(Entry entry)
	{
		return entry.getItems().isEmpty() ? Icons.BLANK : "item:" + entry.getItems().keySet().iterator().next();
	}
}
