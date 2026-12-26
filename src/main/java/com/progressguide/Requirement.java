package com.progressguide;

import java.awt.Color;
import java.util.Arrays;
import lombok.Value;
import net.runelite.api.QuestState;

/**
 * One requirement and whether the player meets it. Rules look like skill:Slayer:58 or quest:Cabin Fever.
 */
@Value
class Requirement
{
	enum Status
	{
		/** Finished for good, like a quest */
		COMPLETED,
		/** Something the player has or meets, like a level or an item */
		HAS,
		UNMET,
		/** Nothing in the game or the bank can tell */
		UNSURE
	}

	String text;
	Status status;

	boolean isMet()
	{
		return status == Status.COMPLETED || status == Status.HAS;
	}

	Color getColor()
	{
		switch (status)
		{
			case COMPLETED:
				return Palette.GREEN;
			case HAS:
				return Palette.MUTED;
			case UNMET:
				return Palette.RED;
			default:
				return Palette.TEXT;
		}
	}

	private static Requirement has(String text, boolean met)
	{
		return new Requirement(text, met ? Status.HAS : Status.UNMET);
	}

	/** Items can't be called missing before the bank has been seen. */
	private static Requirement item(String text, boolean owned, PlayerState state)
	{
		return new Requirement(text, owned ? Status.HAS : state.bankKnown ? Status.UNMET : Status.UNSURE);
	}

	private static Requirement completed(String text, boolean done, Status otherwise)
	{
		return new Requirement(text, done ? Status.COMPLETED : otherwise);
	}

	static Requirement check(String rule, PlayerState state)
	{
		String[] part = rule.split(":");
		String last = part[part.length - 1];
		switch (part[0])
		{
			case "skill":
				return has(part[2] + " " + part[1] + (part.length > 3 ? " (or a boost)" : ""), state.level(part[1]) >= Integer.parseInt(part[2]));
			case "sum":
				int sum = Arrays.stream(part[1].split("\\+")).mapToInt(state::level).sum();
				return has(part[2] + " " + part[1].replace("+", " + "), sum >= Integer.parseInt(part[2]));
			case "quest":
				return completed(last, state.finished(part[1]), Status.UNMET);
			case "started":
				return has(part[1] + " started", state.quest(part[1]) != QuestState.NOT_STARTED);
			case "begun":
				return completed(part[1] + " (started)", state.finished(part[1]),
					state.quest(part[1]) == QuestState.IN_PROGRESS ? Status.HAS : Status.UNMET);
			case "part":
				// How far a started quest is can't be told from here
				return completed(part[1] + " (part way)", state.finished(part[1]),
					state.quest(part[1]) == QuestState.IN_PROGRESS ? Status.UNSURE : Status.UNMET);
			case "combat":
				return has(part[1] + " combat", state.combatLevel >= Integer.parseInt(part[1]));
			case "qp":
				return has(part[1] + " quest points", state.questPoints >= Integer.parseInt(part[1]));
			case "kudos":
				return has(part[1] + " kudos", state.kudos >= Integer.parseInt(part[1]));
			case "diary":
				return completed(part[1] + " " + part[2] + " Diary", state.diaries.contains(part[1] + ":" + part[2]), Status.UNMET);
			case "coins":
				int coins = Integer.parseInt(part[1]);
				return item(String.format("%,d coins", coins), state.count("Coins") >= coins, state);
			case "item":
				int need = Integer.parseInt(part[2]);
				String name = part.length > 3 ? last : part[1];
				return item(need > 1 ? String.format("%,d %s", need, name) : name, state.count(part[1]) >= need, state);
			case "owned":
				int amount = Integer.parseInt(part[2]);
				return item(last, Arrays.stream(part[1].split("/")).anyMatch(any -> state.count(any) >= amount), state);
			case "nq":
				long done = Arrays.stream(part[2].split("/")).filter(state::finished).count();
				return completed(part[3], done >= Integer.parseInt(part[1]), Status.UNMET);
			case "ca":
				return has(String.format("%,d combat achievement points", Integer.parseInt(part[1])), state.combatPoints >= Integer.parseInt(part[1]));
			case "ask":
				return new Requirement(last, Status.UNSURE);
			case "yes":
				return has(part[1], true);
			case "no":
				return has(part[1], false);
			default:
				throw new IllegalArgumentException("Unknown requirement " + rule);
		}
	}

	/** Whether the player has finished what a doneWhen rule asks for */
	static boolean isDone(String rule, PlayerState state)
	{
		String[] part = rule.split(":");
		switch (part[0])
		{
			case "quest":
				return state.finished(part[1]);
			case "begun":
				return state.quest(part[1]) != QuestState.NOT_STARTED;
			case "diary":
				return state.diaries.contains(part[1] + ":" + part[2]);
			case "level":
				return state.level(part[1]) >= Integer.parseInt(part[2]);
			case "combat":
				return state.combatLevel >= Integer.parseInt(part[1]);
			case "kudos":
				return state.kudos >= Integer.parseInt(part[1]);
			case "ca":
				return state.combatPoints >= Integer.parseInt(part[1]);
			case "varbit":
				return state.varbits.getOrDefault(Integer.parseInt(part[1]), 0) >= Integer.parseInt(part[2]);
			case "got":
				return Arrays.stream(part[1].split("/")).anyMatch(name -> state.count(name) > 0);
			case "any":
				return state.count(part[1]) > 0 || state.slayerUnlocks.contains(part[2]);
			case "tell":
				return false;
			default:
				throw new IllegalArgumentException("Unknown rule " + rule);
		}
	}
}
