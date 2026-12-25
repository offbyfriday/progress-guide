package com.progressguide;

import java.util.List;
import lombok.Value;

/**
 * What to do right now for a quest.
 */
@Value
class QuestStepInfo
{
	enum Held
	{
		YES, NO, UNKNOWN
	}

	@Value
	static class Need
	{
		String text;
		Held held;
	}

	String quest;
	/** Where in the quest this is, such as "Part 1 of 5: Getting started", or null */
	String part;
	List<String> steps;
	/** What it could be instead, when the plugin can't tell for sure */
	List<String> maybe;
	List<Need> needs;
	List<String> next;
}
