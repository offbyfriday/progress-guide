package com.progressguide;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;

/**
 * What the player told the guide about how they play. Kept for each character.
 */
class Setup
{
	/** How long to wait before a hard fight. The numbers are the guide's own rule of thumb. */
	@RequiredArgsConstructor
	enum Care
	{
		SAFE("Safe", "Waits until you are strong, and leaves dangerous steps for last.", 0.75, 0.5, 1.5),
		BALANCED("Balanced", "Waits a little before hard fights.", 0.6, 0.35, 0.7),
		FAST("Fast", "Goes for the quickest order and expects you to handle hard fights.", 0.45, 0, 0.2);

		final String title;
		final String about;
		/** Combat level to have for a fight, as a share of the enemy's level */
		final double hardcore;
		final double others;
		/** What danger costs a step when choosing the next one */
		final double danger;
	}

	@RequiredArgsConstructor
	enum Attention
	{
		BARELY("Barely Looking", 0),
		SOME("A Click Every Minute or So", 1),
		FOCUS("Full Focus", 3),
		MIX("A Mix", -1);

		final String title;
		/** The same number the training methods have, or -1 for no wish */
		final int level;
	}

	String goal;
	Care care;
	Attention attention;
	/** The kind of account to plan for, or null for what the game says */
	Account as;
	/** Steps the player doesn't want now */
	Set<String> skipped = new LinkedHashSet<>();

	/** The ways to train the player chose over the guide's, by skill */
	Map<String, String> training = new LinkedHashMap<>();

	/** The teleports the player switched on or off, by id. The rest follow what the game says. */
	Map<String, Boolean> travel = new LinkedHashMap<>();
	/** Where the player says their house is, or null for what the game says */
	String house;

	/** Chooses how to train these skills. Null leaves it to the guide again. */
	void train(String skills, String way)
	{
		for (String skill : skills.split("\\+"))
		{
			if (way == null)
			{
				training.remove(skill);
			}
			else
			{
				training.put(skill, way);
			}
		}
	}

	boolean isComplete()
	{
		return goal != null && care != null && attention != null;
	}

	/** Carries out a choice like goal=cape */
	void choose(String choice)
	{
		String[] part = choice.split("=", 2);
		switch (part[0])
		{
			case "goal":
				goal = part[1];
				break;
			case "care":
				care = Care.valueOf(part[1]);
				break;
			case "attention":
				attention = Attention.valueOf(part[1]);
				break;
			case "as":
				as = part[1].isEmpty() ? null : Account.valueOf(part[1]);
				break;
			case "skip":
				if (!skipped.remove(part[1]))
				{
					skipped.add(part[1]);
				}
				break;
			case "travel":
				String[] means = part[1].split("=", 2);
				if (means[1].isEmpty())
				{
					travel.remove(means[0]);
				}
				else
				{
					travel.put(means[0], Boolean.valueOf(means[1]));
				}
				break;
			case "house":
				house = part[1].isEmpty() ? null : part[1];
				break;
			case "restore":
				skipped.clear();
				break;
			default:
				throw new IllegalArgumentException("Unknown choice " + choice);
		}
	}
}
