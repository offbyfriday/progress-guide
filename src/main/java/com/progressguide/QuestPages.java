package com.progressguide;

import com.progressguide.GuideData.Topic;
import com.progressguide.Loadout.Entry;
import com.progressguide.Loadout.Place;
import com.progressguide.Page.Mark;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import net.runelite.api.QuestState;

/**
 * Every quest in the game, with a guide to the one that is open.
 */
@RequiredArgsConstructor
class QuestPages
{
	/** Shown as the second half of the Route tab */
	static final String TAB = "Questing";
	private static final String RECIPE = "Recipe for Disaster";
	private static final int NEXT_QUESTS = 10;

	private final GuideData data;
	private final GuideContent content;

	/** What a click has to do to open a quest here */
	static String open(String quest)
	{
		return GuideWindow.TURN + TAB + "/" + quest;
	}

	List<Page> build(PlayerState state, List<Topic> route)
	{
		Map<String, List<String>> groups = new LinkedHashMap<>();
		for (String group : List.of("Following Now", "In Progress", "Next on Your Route", "You Can Start", "Not Ready Yet", "Not Started", "Completed"))
		{
			groups.put(group, new ArrayList<>());
		}
		List<String> next = route.stream().flatMap(topic -> topic.quests.stream()).distinct()
			.filter(quest -> state.quests.containsKey(quest) && state.quest(quest) == QuestState.NOT_STARTED)
			.limit(NEXT_QUESTS).collect(Collectors.toList());
		state.quests.keySet().stream().sorted(String.CASE_INSENSITIVE_ORDER).forEach(quest -> groups.get(group(quest, next, state)).add(quest));
		groups.get("Next on Your Route").sort(Comparator.comparingInt(next::indexOf));

		List<Page> pages = new ArrayList<>();
		groups.forEach((group, quests) -> quests.forEach(quest -> pages.add(page(quest, group, state))));
		return pages;
	}

	private static String group(String quest, List<String> next, PlayerState state)
	{
		if (following(quest, state))
		{
			return "Following Now";
		}
		switch (state.quest(quest))
		{
			case FINISHED:
				return "Completed";
			case IN_PROGRESS:
				return "In Progress";
			default:
				Boolean ready = state.questReady.get(quest);
				return next.contains(quest) ? "Next on Your Route" : ready == null ? "Not Started" : ready ? "You Can Start" : "Not Ready Yet";
		}
	}

	private static boolean following(String quest, PlayerState state)
	{
		return state.questStep != null && quest.equals(state.questStep.getQuest());
	}

	private Page page(String quest, String group, PlayerState state)
	{
		boolean done = state.finished(quest);
		boolean following = following(quest, state);
		Page page = new Page(quest, group, done ? Mark.DONE : following ? Mark.NEXT : Mark.NONE, "quest");
		// The rest is only worked out for the quest that is open
		if (!quest.equals(state.openQuest))
		{
			return page;
		}
		QuestGuide guide = state.questGuide;
		if (guide != null)
		{
			page.text(guide.getDifficulty(), Palette.YELLOW);
		}
		if (done)
		{
			page.text("Done!", Palette.GREEN);
		}
		else if (following)
		{
			content.getReady(page, Planner.QUEST, state.questStep.getQuest(), state);
			page.text("Stop Following This Quest", Palette.ORANGE).icon(Icons.BLANK).action(GuideContent.STOP);
		}
		else if (!quest.equals(RECIPE))
		{
			content.getReady(page, Planner.LATER + quest, quest, state);
		}
		if (!done && !following && guide != null)
		{
			page.text("Follow This Quest", Palette.ORANGE).icon("quest").action("follow:" + quest);
		}
		state.route.steps.stream()
			.filter(topic -> !done && topic.quests.contains(quest)).findFirst()
			.ifPresent(topic -> page.text("See It on Your Route", Palette.ORANGE).icon(Icons.BLANK).action(GuideWindow.TURN + "Route/" + topic.title));
		if (following)
		{
			page.heading("Do This Now");
			content.liveStep(page, state.questStep, state);
		}
		if (quest.equals(RECIPE))
		{
			page.heading("Its Parts");
			state.quests.keySet().stream().filter(part -> part.startsWith(RECIPE + " - ")).sorted().forEach(part -> link(page, part, state));
			return page;
		}
		if (guide == null)
		{
			return page.text("There is no guide for this one yet.", Palette.TEXT);
		}
		if (!done)
		{
			danger(page, quest, guide, state);
		}
		checks(page, "Requirements", guide.getNeeds(), state);
		items(page, "Items to Bring", quest, guide.getItems(), state);
		checks(page, "Recommended", guide.getRecommended(), state);
		items(page, "Useful Items", quest, guide.getUsefulItems(), state);
		story(page, guide, state);
		return page;
	}

	/** What to know, the steps from start to end with the current part in yellow, and the rewards */
	private void story(Page page, QuestGuide guide, PlayerState state)
	{
		String now = following(guide.getQuest(), state) && state.questStep.getPart() != null ? state.questStep.getPart() : "";
		if (!guide.getNotes().isEmpty())
		{
			page.heading("Good to Know");
			guide.getNotes().forEach(note -> page.text(note, Palette.TEXT));
		}
		if (!guide.getParts().isEmpty())
		{
			page.heading("The Whole Quest");
			for (QuestGuide.Part part : guide.getParts())
			{
				Page steps = new Page("", null, Mark.NONE, null);
				part.getSteps().forEach(step -> steps.text("- " + step, Palette.TEXT));
				page.text(part.getName(), now.equals(part.getName()) ? Palette.YELLOW : Palette.ORANGE).details(steps.blocks);
			}
		}
		if (!guide.getRewards().isEmpty())
		{
			page.heading("Rewards");
			guide.getRewards().forEach(reward -> page.text(reward, Palette.TEXT));
		}
	}

	private static void fights(Page page, QuestGuide guide)
	{
		page.heading("Fights");
		guide.getFights().forEach(fight -> page.text(fight, Palette.RED));
	}

	/** Everything about a quest but its items, for the sidebar */
	void about(Page page, String quest, QuestGuide guide, PlayerState state)
	{
		if (following(quest, state))
		{
			page.heading("Do This Now");
			content.liveStep(page, state.questStep, state);
		}
		else if (state.guides.contains(quest))
		{
			page.text("Follow This Quest", Palette.ORANGE).icon("quest").action("follow:" + quest);
		}
		if (guide == null)
		{
			return;
		}
		if (!guide.getFights().isEmpty())
		{
			fights(page, guide);
		}
		checks(page, "Requirements", guide.getNeeds(), state);
		checks(page, "Recommended", guide.getRecommended(), state);
		story(page, guide, state);
	}

	/** A quest is never a safe place to die, so its fights come first */
	private void danger(Page page, String quest, QuestGuide guide, PlayerState state)
	{
		String known = state.route.steps.stream()
			.filter(topic -> topic.quests.contains(quest) && topic.danger != null && !topic.safe).map(topic -> topic.danger).findFirst().orElse(null);
		page.text(known, Palette.RED);
		if (!guide.getFights().isEmpty())
		{
			fights(page, guide);
			page.text(known == null ? state.deathCost() : null, Palette.RED);
		}
	}

	private static void link(Page page, String quest, PlayerState state)
	{
		if (state.finished(quest))
		{
			page.struck(quest, true);
		}
		else
		{
			page.text(quest, Palette.ORANGE);
		}
		page.icon("quest").action(open(quest));
	}

	private static void checks(Page page, String heading, List<Requirement> checks, PlayerState state)
	{
		if (checks.isEmpty())
		{
			return;
		}
		page.heading(heading);
		for (Requirement check : checks)
		{
			if (check.isMet())
			{
				page.struck(check.getText(), check.getStatus() == Requirement.Status.COMPLETED);
			}
			else
			{
				page.text(check.getText(), check.getColor());
			}
			// Another quest opens with a click
			String quest = check.getText().replaceFirst("^Finished ", "");
			if (state.quests.containsKey(quest))
			{
				page.action(open(quest));
			}
		}
	}

	private void items(Page page, String heading, String quest, List<Entry> entries, PlayerState state)
	{
		if (entries.isEmpty())
		{
			return;
		}
		page.heading(heading);
		for (Entry entry : entries)
		{
			if (entry.getOptions().isEmpty() || !state.bankKnown)
			{
				page.text(entry.getText(), Palette.TEXT);
			}
			else if (Loadout.place(entry, state) == Place.MISSING)
			{
				page.text(entry.getText(), Palette.RED);
			}
			else
			{
				page.struck(entry.getText(), false);
			}
			page.icon(data.icon(entry));
			if (!entry.getOptions().isEmpty() && (!state.bankKnown || Loadout.place(entry, state) == Place.MISSING))
			{
				page.howTo(data.howToGet(entry, quest, state));
			}
		}
	}

	/** Which quests a search finds: part of the name, or its initials, like ds2 or rfd */
	static boolean matches(String quest, String search)
	{
		String wanted = plain(search);
		String name = plain(quest);
		String initials = Arrays.stream(name.split(" ")).filter(word -> !word.isEmpty())
			.map(word -> word.equals("iii") ? "3" : word.equals("ii") ? "2" : word.equals("i") ? "1" : word.substring(0, 1)).collect(Collectors.joining());
		return name.contains(wanted) || initials.startsWith(wanted.replace(" ", ""));
	}

	private static String plain(String text)
	{
		return text.toLowerCase(Locale.ROOT).replaceAll("['’!?.,]", "").replaceAll("[^a-z0-9]+", " ").trim();
	}
}
