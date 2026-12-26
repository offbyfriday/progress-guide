package com.progressguide;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the guide can suggest, read from library.json: steps, ways to train and goals.
 * Rules are the ones Requirement knows, and three more: step:id for another step, iron:rule for a rule that only
 * holds for accounts that can't buy the items, and ask:text for what the game can't tell.
 */
class StepLibrary
{
	List<Step> steps = Collections.emptyList();
	List<Method> methods = Collections.emptyList();
	List<Goal> goals = Collections.emptyList();
	Deaths deaths = new Deaths();
	List<Session> sessions = Collections.emptyList();
	Travel travel = new Travel();
	private transient Map<String, Step> byId;

	static class Step
	{
		String id;
		String title;
		/** quest, diary, unlock or gear */
		String kind;
		String icon;
		/** The quest to follow for this, or null */
		String quest;
		String gives;
		String how;
		String watch;
		List<String> rules = Collections.emptyList();
		/** What finishes this, all of it */
		List<String> doneWhen = Collections.emptyList();
		/** How an account that can trade gets it, and what it takes to use it then */
		String buy;
		List<String> buyRules;
		/** What to take, written like the lists in the guide. Several names with a / between them are all fine. */
		List<String> wear = Collections.emptyList();
		List<String> bring = Collections.emptyList();
		String enemy;
		int enemyLevel;
		/** How strong the hardest part is, lower than the enemy's level when it can be kept at a distance */
		int strength;
		boolean wilderness;
		/** solo when only a solo hardcore keeps their status after dying here */
		String safeFor;
		/** Takes a second player */
		boolean partner;
		Map<String, Integer> xp = Collections.emptyMap();
		int qp;
		/** Rough size, only used to compare steps */
		double hours;
		/** Can be done without membership */
		boolean free;
		boolean mini;
	}

	static class Method
	{
		String title;
		List<String> skills = Collections.emptyList();
		int low;
		int high;
		/** 0 barely looking, 1 a click a minute, 2 a quick job now and then, 3 full focus */
		int attention;
		String how;
		String where;
		String watch;
		List<String> rules = Collections.emptyList();
		/** What to take, written like the lists in the guide */
		List<String> wear = Collections.emptyList();
		List<String> bring = Collections.emptyList();
		int strength;
		String safeFor;
		boolean free;
		/** Only for accounts that can trade */
		boolean main;
		/** The quest this is about, gone once it is done */
		String once;
		/** Offered to choose, but never picked by the guide */
		boolean extra;
	}

	/** Something to save up in the bank and use in one go */
	static class Session
	{
		String name;
		String skill;
		/** What the player does with it, as in an hour of cooking */
		String doing;
		/** How many of the items an hour takes */
		int hour;
		/** Items more than this many levels below the player are left out, unless they are at the cap or higher */
		int span;
		int cap;
		/** Ways to train that use it up */
		List<String> ways = Collections.emptyList();
		/** Ways to train that bring it in */
		List<String> fill = Collections.emptyList();
		/** What to do while there isn't enough */
		String save;
		List<Stock> items = Collections.emptyList();
	}

	static class Stock
	{
		String name;
		int level;
		/** Good at any level */
		boolean always;
	}

	static class Goal
	{
		String id;
		String name;
		String about;
		String icon;
		List<String> steps = Collections.emptyList();
		Map<String, Integer> skills = Collections.emptyMap();
		/** The goal to go on with after this one */
		String then;
		/** Raise every skill to this */
		int all;
		boolean free;
	}

	static class Deaths
	{
		/** Safe for every hardcore */
		List<String> everyone = Collections.emptyList();
		/** Safe for a solo hardcore only */
		List<String> solo = Collections.emptyList();
		List<String> unsafe = Collections.emptyList();
	}

	Step step(String id)
	{
		if (byId == null)
		{
			byId = new HashMap<>();
			steps.forEach(step -> byId.put(step.id, step));
		}
		return byId.get(id);
	}

	Goal goal(String id)
	{
		return goals.stream().filter(goal -> goal.id.equals(id)).findFirst().orElse(null);
	}

	static StepLibrary load(Gson gson) throws IOException
	{
		try (InputStream in = StepLibrary.class.getResourceAsStream("library.json");
			Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8))
		{
			return gson.fromJson(reader, StepLibrary.class);
		}
	}
}
