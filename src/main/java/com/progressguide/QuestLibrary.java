package com.progressguide;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.progressguide.Loadout.Entry;
import com.progressguide.Loadout.Want;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What every quest needs, gives and asks the player to do, read from quests.json. That file was made from the source of
 * the Quest Helper plugin, see LICENSE-quest-helper.
 */
class QuestLibrary
{
	private final Map<String, Data> quests;

	/** Many things here are kept once per quest and pointed at by their number */
	static class Data
	{
		String difficulty;
		List<String> fights = Collections.emptyList();
		List<String> needs = Collections.emptyList();
		List<String> recommended = Collections.emptyList();
		List<Item> items = Collections.emptyList();
		List<Item> usefulItems = Collections.emptyList();
		List<String> notes = Collections.emptyList();
		List<String> rewards = Collections.emptyList();
		List<Part> parts = Collections.emptyList();

		/** Where the game keeps how far the player is: one of these two */
		int varbit = -1;
		int varp = -1;
		/** What to do for each value of it, or for "any" of them. Zero and up is a list of branches, below zero a step. */
		Map<String, Integer> stages = Collections.emptyMap();
		List<List<Branch>> branches = Collections.emptyList();
		List<Step> steps = Collections.emptyList();
		List<String> texts = Collections.emptyList();
		List<Need> stepNeeds = Collections.emptyList();
		List<Check> checks = Collections.emptyList();
	}

	static class Item
	{
		String text;
		List<List<Amount>> options = Collections.emptyList();
	}

	static class Amount
	{
		List<String> names;
		int amount;
	}

	static class Part
	{
		String name;
		List<String> steps;
	}

	/** The first branch whose check is met is the one to take. The last one has no check. */
	static class Branch
	{
		int when = -1;
		int then;
	}

	static class Step
	{
		List<Integer> text = Collections.emptyList();
		/** Its place in the parts, or -1 */
		int part = -1;
		int step = -1;
		List<Integer> needs = Collections.emptyList();
	}

	static class Need
	{
		String text;
		/** The check that tells whether the player has it, or -1 */
		int met = -1;
	}

	/** Something about the player that tells how far they are */
	static class Check
	{
		String kind;
		int id;
		String op;
		int amount;
		int shift;
		/** Looks at one bit only */
		boolean bit;
		/** Stays met once it has been */
		boolean once;
		String skill;
		int[] values = {};
		/** From and to for x, y and the plane */
		int[][] zones = {};
		/** Other checks */
		int[] of = {};
	}

	private QuestLibrary(Map<String, Data> quests)
	{
		this.quests = quests;
	}

	static QuestLibrary load(Gson gson) throws IOException
	{
		try (InputStream in = QuestLibrary.class.getResourceAsStream("quests.json");
			Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8))
		{
			return new QuestLibrary(gson.fromJson(reader, new TypeToken<Map<String, Data>>()
			{
			}.getType()));
		}
	}

	Set<String> names()
	{
		return quests.keySet();
	}

	/** Null for a quest without a guide */
	Data find(String quest)
	{
		return quests.get(quest);
	}

	/** Null for a quest without a guide */
	QuestGuide guide(String quest, PlayerState state)
	{
		Data data = quest == null ? null : quests.get(quest);
		if (data == null)
		{
			return null;
		}
		return new QuestGuide(quest, data.difficulty, data.fights, checks(data.needs, state), checks(data.recommended, state),
			entries(data.items), entries(data.usefulItems), data.notes, data.rewards,
			data.parts.stream().map(part -> new QuestGuide.Part(part.name, part.steps)).collect(Collectors.toList()));
	}

	private static List<Requirement> checks(List<String> rules, PlayerState state)
	{
		return rules.stream().map(rule -> Requirement.check(rule, state)).collect(Collectors.toList());
	}

	private static List<Entry> entries(List<Item> items)
	{
		return items.stream().map(item -> new Entry(item.text, item.options.stream()
			.map(option -> option.stream().map(want -> new Want(want.names, want.amount)).collect(Collectors.toList()))
			.collect(Collectors.toList()))).collect(Collectors.toList());
	}

	/** Whether the player has the levels and quests to start each quest */
	Map<String, Boolean> ready(PlayerState state)
	{
		return quests.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
			quest -> checks(quest.getValue().needs, state).stream().noneMatch(check -> check.getStatus() == Requirement.Status.UNMET)));
	}
}
