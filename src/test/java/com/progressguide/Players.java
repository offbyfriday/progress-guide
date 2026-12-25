package com.progressguide;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Experience;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;

/** Made-up players to try the route on */
class Players
{
	private Players()
	{
	}

	/** Fresh off Tutorial Island */
	static PlayerState fresh(Account account)
	{
		PlayerState state = new PlayerState();
		state.account = account;
		state.member = true;
		state.bankKnown = true;
		for (Quest quest : Quest.values())
		{
			state.quests.put(quest.getName(), QuestState.NOT_STARTED);
		}
		levels(state, 1);
		level(state, "Hitpoints", 10);
		return state;
	}

	static void levels(PlayerState state, int level)
	{
		ProgressPages.SKILLS.forEach(skill -> level(state, skill, level));
	}

	static void level(PlayerState state, String skill, int level)
	{
		state.levels.put(skill, level);
		state.xp.put(skill, Experience.getXpForLevel(level));
		state.combatLevel = Experience.getCombatLevel(state.level("Attack"), state.level("Strength"), state.level("Defence"),
			state.level("Hitpoints"), state.level("Magic"), state.level("Ranged"), state.level("Prayer"));
	}

	static void finish(PlayerState state, StepLibrary library, String... quests)
	{
		for (String quest : quests)
		{
			state.quests.put(quest, QuestState.FINISHED);
			state.questPoints += library.step("quest:" + quest).qp;
		}
	}

	/** Everything there is */
	static PlayerState maxed(Account account, StepLibrary library)
	{
		PlayerState state = fresh(account);
		levels(state, 99);
		library.steps.stream().filter(step -> step.quest != null).forEach(step -> finish(state, library, step.quest));
		return state;
	}

	static Setup setup(String goal, Setup.Care care, Setup.Attention attention)
	{
		Setup setup = new Setup();
		setup.goal = goal;
		setup.care = care;
		setup.attention = attention;
		return setup;
	}

	static Map<String, Integer> items(List<String> names)
	{
		Map<String, Integer> items = new HashMap<>();
		names.forEach(name -> items.put(name, 1));
		return items;
	}
}
