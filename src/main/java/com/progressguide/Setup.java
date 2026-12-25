package com.progressguide;

import java.util.LinkedHashSet;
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
			case "restore":
				skipped.clear();
				break;
			default:
				throw new IllegalArgumentException("Unknown choice " + choice);
		}
	}
}
