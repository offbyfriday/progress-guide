package com.progressguide;

import lombok.RequiredArgsConstructor;

/** The kinds of account, in the order the game numbers them */
@RequiredArgsConstructor
enum Account
{
	MAIN("Main"),
	IRONMAN("Ironman"),
	ULTIMATE("Ultimate Ironman"),
	HARDCORE("Hardcore Ironman"),
	GROUP("Group Ironman"),
	HARDCORE_GROUP("Hardcore Group Ironman");

	final String title;

	/** From the game's own number. Groups that lost their ranking have a number of their own. */
	static Account of(int number)
	{
		return number >= 0 && number < values().length ? values()[number] : GROUP;
	}

	/** Whether they have to get everything themselves */
	boolean isIron()
	{
		return this != MAIN;
	}

	boolean isHardcore()
	{
		return this == HARDCORE || this == HARDCORE_GROUP;
	}

	/** What an unsafe death costs, or null when it costs no status */
	String deathCost()
	{
		return this == HARDCORE ? "A death here ends your hardcore status" : this == HARDCORE_GROUP ? "A death here counts against your group" : null;
	}
}
