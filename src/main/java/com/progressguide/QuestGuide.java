package com.progressguide;

import com.progressguide.Loadout.Entry;
import java.util.List;
import lombok.Value;

/**
 * Everything about one quest, checked against the player.
 */
@Value
class QuestGuide
{
	@Value
	static class Part
	{
		String name;
		List<String> steps;
	}

	/** The quest's name in the game */
	String quest;
	/** Such as Experienced */
	String difficulty;
	/** Enemies that have to be beaten */
	List<String> fights;
	List<Requirement> needs;
	List<Requirement> recommended;
	List<Entry> items;
	List<Entry> usefulItems;
	List<String> notes;
	List<String> rewards;
	/** The whole quest from start to end */
	List<Part> parts;
}
