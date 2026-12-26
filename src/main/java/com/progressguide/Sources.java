package com.progressguide;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every way to get an item, read from sources.json. Its facts come from the Old School RuneScape Wiki, see
 * LICENSE-osrs-wiki. HowToGet picks the best one for the player.
 */
class Sources
{
	/** An amount in front of or behind a name, as in 6 Nails or Coins x100 */
	private static final Pattern AMOUNT = Pattern.compile("^\\d[\\d,]* (?=\\p{L})| x ?\\d[\\d,]*$");
	/** Doses, charges and other remarks */
	private static final Pattern REMARK = Pattern.compile(" ?\\([^)]*\\)$");

	Map<String, Item> items = Collections.emptyMap();
	/** What to do about an item during a quest, by quest and item */
	Map<String, Map<String, String>> quests = Collections.emptyMap();

	static class Item
	{
		String name;
		/** The wiki page when it isn't the name */
		String page;
		/** 1 when players can trade it */
		int trade;
		/** 1 for members only */
		int m;
		List<Source> from = Collections.emptyList();

		String page()
		{
			return page == null ? name : page;
		}
	}

	static class Source
	{
		String kind;
		String text;
		/** Seconds to get there and start, and for each one more. For something with a chance, for each try. */
		double time;
		double each;
		/** Coins for each one */
		int cost;
		/** 1 when it is paid with something that has to be earned first */
		int token;
		/** What the shop has at a time, or 0 for more than enough */
		int stock;
		/** How many a kill or a try gives on average, or 0 when it always works */
		double chance;
		/** Combat level and hitpoints of the monster */
		int level;
		int hp;
		/** 1 for the Wilderness */
		int wild;
		int m;
		/** 1 where a death costs a solo hardcore nothing */
		int safe;
		/** What it takes, as rules */
		List<String> needs = Collections.emptyList();
		/** What one of them is made of: name and amount */
		List<List<Object>> mats = Collections.emptyList();
		List<String> tools = Collections.emptyList();
	}

	/** Null for something that isn't a known item */
	Item find(String name)
	{
		String key = AMOUNT.matcher(name.trim().toLowerCase(Locale.ROOT)).replaceAll("");
		for (int tries = 0; tries < 2; tries++)
		{
			Item item = plain(key);
			if (item != null)
			{
				return item;
			}
			Matcher remark = REMARK.matcher(key);
			if (!remark.find())
			{
				return null;
			}
			key = remark.replaceFirst("");
		}
		return null;
	}

	private Item plain(String key)
	{
		Item item = items.get(key);
		if (item == null && key.endsWith("s"))
		{
			item = items.get(key.substring(0, key.length() - 1));
		}
		return item;
	}

	/** Null when the quest has nothing to say about it */
	String during(String quest, String name)
	{
		return quest == null ? null : quests.getOrDefault(quest, Collections.emptyMap())
			.get(AMOUNT.matcher(name.trim().toLowerCase(Locale.ROOT)).replaceAll(""));
	}

	static Sources load(Gson gson) throws IOException
	{
		try (InputStream in = Sources.class.getResourceAsStream("sources.json"))
		{
			if (in == null)
			{
				throw new IOException("sources.json is missing");
			}
			try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				return gson.fromJson(reader, Sources.class);
			}
		}
	}
}
