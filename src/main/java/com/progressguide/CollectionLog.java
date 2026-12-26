package com.progressguide;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import lombok.Value;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.StructComposition;

/**
 * The game's collection log: its tabs and pages as the game itself lists them, and which items this character has.
 * The game only tells which items those are while the player looks at their log, so they are remembered from then on.
 */
class CollectionLog
{
	/** The tabs of the log, and where its pages and items are kept in the game's own files */
	private static final int TABS = 2102;
	private static final int TAB_PAGES = 683;
	private static final int PAGE_NAME = 689;
	private static final int PAGE_ITEMS = 690;
	/** The game's own order */
	private static final List<String> TAB_NAMES = List.of("Bosses", "Raids", "Clues", "Minigames", "Other");
	/** Items that got a new id later, by their old one */
	private static final int REPLACED = 3721;

	@Value
	static class Entry
	{
		String name;
		/** Item names by id, in the order of the log */
		Map<Integer, String> items;

		int have(Set<Integer> found)
		{
			return (int) items.keySet().stream().filter(found::contains).count();
		}
	}

	@Value
	static class Section
	{
		String name;
		List<Entry> entries;
	}

	private final List<Section> sections;
	private final Set<Integer> found = new LinkedHashSet<>();

	CollectionLog(List<Section> sections)
	{
		this.sections = Collections.unmodifiableList(sections);
	}

	/** Reads what the log holds from the game's files. Runs on the client thread. Null when they aren't there, as while loading. */
	static CollectionLog read(Client client, IntFunction<String> itemName)
	{
		EnumComposition tabs = client.getEnum(TABS);
		if (tabs == null || tabs.getIntVals() == null)
		{
			return null;
		}
		EnumComposition replaced = client.getEnum(REPLACED);
		List<Section> sections = new ArrayList<>();
		for (int tabId : tabs.getIntVals())
		{
			StructComposition tab = client.getStructComposition(tabId);
			List<Entry> entries = new ArrayList<>();
			for (int pageId : client.getEnum(tab.getIntValue(TAB_PAGES)).getIntVals())
			{
				StructComposition page = client.getStructComposition(pageId);
				Map<Integer, String> items = new LinkedHashMap<>();
				for (int id : client.getEnum(page.getIntValue(PAGE_ITEMS)).getIntVals())
				{
					int now = replaced == null ? -1 : replaced.getIntValue(id);
					items.put(now == -1 ? id : now, itemName.apply(now == -1 ? id : now));
				}
				entries.add(new Entry(page.getStringValue(PAGE_NAME), items));
			}
			sections.add(new Section(sections.size() < TAB_NAMES.size() ? TAB_NAMES.get(sections.size()) : "More", entries));
		}
		return new CollectionLog(sections);
	}

	List<Section> getSections()
	{
		return sections;
	}

	Set<Integer> getFound()
	{
		return Collections.unmodifiableSet(found);
	}

	void setFound(Collection<Integer> ids)
	{
		found.clear();
		found.addAll(ids);
	}

	/** Remembers an item. Says whether that is news. */
	boolean add(int id)
	{
		return knows(id) && found.add(id);
	}

	/** Remembers an item by its name, as chat messages have it */
	boolean add(String name)
	{
		boolean news = false;
		for (Section section : sections)
		{
			for (Entry entry : section.entries)
			{
				for (Map.Entry<Integer, String> item : entry.items.entrySet())
				{
					news |= name.equalsIgnoreCase(item.getValue()) && found.add(item.getKey());
				}
			}
		}
		return news;
	}

	boolean knows(int id)
	{
		return sections.stream().flatMap(section -> section.entries.stream()).anyMatch(entry -> entry.items.containsKey(id));
	}
}
