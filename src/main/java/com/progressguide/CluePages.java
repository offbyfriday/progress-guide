package com.progressguide;

import com.progressguide.GuideData.ClueMethod;
import com.progressguide.GuideData.ClueReward;
import com.progressguide.GuideData.ClueTier;
import com.progressguide.GuideData.Topic;
import com.progressguide.Page.Mark;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * Clue scrolls on the Drops tab: how many of each kind are done, where to get more and what is worth having from them.
 */
@RequiredArgsConstructor
class CluePages
{
	static final String GROUP = "Clue Scrolls";
	static final String ALL = "Your Clues";
	static final String TAB = "Drops";
	/** Lets players keep more than one clue of a kind */
	private static final String STACKS = "X Marks the Spot";
	/** The reward caskets, by kind */
	private static final Map<String, String> ICONS = Map.of("Beginner", "item:23245", "Easy", "item:20546", "Medium", "item:20545",
		"Hard", "item:20544", "Elite", "item:20543", "Master", "item:19836");

	private final GuideData data;
	private final GuideContent content;

	static String title(ClueTier tier)
	{
		return tier.tier + " Clues";
	}

	/** The best way to each kind for this player, in the shape of the guide's other activities */
	static List<Topic> topics(GuideData data, PlayerState state)
	{
		return data.clues.stream().map(tier ->
		{
			ClueMethod method = best(tier, state);
			Topic like = method.like == null ? method : data.topics(TAB).stream().filter(topic -> topic.title.equals(method.like)).findFirst().orElse(method);
			Topic topic = new Topic();
			// Without danger there is nothing to say about what a death costs
			topic.id = method.danger == null ? title(tier) : null;
			topic.title = title(tier);
			topic.group = GROUP;
			topic.icon = ICONS.get(tier.tier);
			topic.subtitle = method.title;
			topic.body = List.of(method.rate + ".", method.body.get(0));
			topic.where = method.where;
			topic.danger = method.danger;
			topic.rules = method.rules;
			topic.bring = like.bring;
			topic.wear = like.wear;
			topic.tip = like == method ? null : like.tip;
			return topic;
		}).collect(Collectors.toList());
	}

	/** The first one the player can do. Hardcores go for the ones without danger first. */
	static ClueMethod best(ClueTier tier, PlayerState state)
	{
		List<ClueMethod> open = tier.methods.stream().filter(method -> meets(method, state)).collect(Collectors.toList());
		boolean careful = state.account.deathCost() != null;
		return open.stream().filter(method -> !careful || method.danger == null).findFirst()
			.orElse(open.isEmpty() ? tier.methods.get(tier.methods.size() - 1) : open.get(0));
	}

	private static boolean meets(ClueMethod method, PlayerState state)
	{
		return method.rules.stream().allMatch(rule -> Requirement.check(rule, state).isMet());
	}

	List<Page> build(PlayerState state)
	{
		List<Page> pages = new ArrayList<>();
		if (data.clues.isEmpty())
		{
			return pages;
		}
		pages.add(all(state));
		List<Topic> topics = topics(data, state);
		for (int i = 0; i < topics.size(); i++)
		{
			pages.add(page(data.clues.get(i), topics.get(i), state));
		}
		return pages;
	}

	private Page all(PlayerState state)
	{
		Page page = new Page(ALL, GROUP, Mark.NONE, ICONS.get("Hard"));
		int total = state.clues.values().stream().mapToInt(Integer::intValue).sum();
		page.text(String.format("%,d clues completed", total), Palette.YELLOW);
		for (ClueTier tier : data.clues)
		{
			int done = done(tier, state);
			int next = next(tier, done);
			page.bar(tier.tier, Math.min(done, next), next, 0, String.format("%,d / %,d", done, next)).icon(ICONS.get(tier.tier)).action(GuideWindow.OPEN + title(tier));
			held(page, tier, state);
		}
		page.heading("Good to Know");
		if (!state.finished(STACKS))
		{
			page.text("Finish " + STACKS + " to keep two clues of each kind at once.", Palette.TEXT).icon("quest").action(QuestPages.open(STACKS));
		}
		page.text("RuneLite's own Clue Scroll plugin shows where each step takes you.", Palette.TEXT);
		return page;
	}

	private Page page(ClueTier tier, Topic topic, PlayerState state)
	{
		Page page = new Page(topic.title, GROUP, Mark.NONE, topic.icon);
		int done = done(tier, state);
		int next = next(tier, done);
		page.bar("Completed", Math.min(done, next), next, 0, String.format("%,d / %,d", done, next));
		int small = tier.cases.get(0);
		int large = tier.cases.get(1);
		page.text(done < large ? "At " + (done < small ? small : large) + " you can keep one more of these at once." : done < tier.milestoneAt ? "At " + tier.milestoneAt + " you get the " + tier.milestone + "." : null, Palette.MUTED);
		held(page, tier, state);
		tier.notes.forEach(note -> page.text(note, isWarning(note) ? Palette.RED : Palette.TEXT));
		if (tier.wizard)
		{
			page.text("Read About the Dig Spots on the Wiki", Palette.ORANGE).icon(Icons.BLANK).action(GuideWindow.WIKI + "Treasure Trails/Guide/Coordinates");
		}

		page.heading("Where to Get Them");
		page.text(topic.subtitle, Palette.YELLOW);
		page.text(Loadout.danger(topic, state), Palette.RED);
		content.getReady(page, Planner.key(TAB, topic), topic.title, state);
		topic.body.forEach(line -> page.text(line, Palette.TEXT));
		content.place(page, topic, state);
		content.pack(page, "Inventory", Loadout.tools(topic.bring, state), state);
		content.gear(page, Loadout.gear(topic, false, state), state);

		List<ClueMethod> others = tier.methods.stream().filter(method -> !method.title.equals(topic.subtitle)).collect(Collectors.toList());
		if (!others.isEmpty())
		{
			page.heading("Other Ways");
			for (ClueMethod method : others)
			{
				Page more = new Page("", null, Mark.NONE, null);
				more.text(method.rate + ".", Palette.TEXT).text(method.danger, Palette.RED).text(method.where, Palette.TEXT);
				method.rules.forEach(rule -> content.requirement(more, rule, state));
				page.text(method.title, Palette.TEXT).details(more.blocks);
			}
		}
		page.heading("Worth Having");
		for (ClueReward reward : tier.rewards)
		{
			String line = reward.name + ", " + reward.rate;
			if (state.count(reward.name) > 0)
			{
				page.struck(line, false);
			}
			else
			{
				page.text(line, Palette.TEXT);
			}
			page.icon(data.itemIcon(reward.name)).details(new Page("", null, Mark.NONE, null).text(reward.why + ".", Palette.TEXT).blocks);
		}
		return page;
	}

	/** Some notes put the mind at ease instead */
	private static boolean isWarning(String note)
	{
		return !note.startsWith("No step");
	}

	private static int done(ClueTier tier, PlayerState state)
	{
		return state.clues.getOrDefault(tier.tier, 0);
	}

	/** What the count is on its way to */
	private static int next(ClueTier tier, int done)
	{
		List<Integer> goals = new ArrayList<>(tier.cases);
		goals.add(tier.milestoneAt);
		Collections.sort(goals);
		return goals.stream().filter(goal -> goal > done).findFirst().orElse(Math.max(done, tier.milestoneAt));
	}

	/** Clues and caskets the player has lying around */
	private void held(Page page, ClueTier tier, PlayerState state)
	{
		String kind = " (" + tier.tier.toLowerCase(Locale.ROOT) + ")";
		int clues = state.count("Clue scroll" + kind) + state.count("Scroll box" + kind);
		int caskets = state.count("Reward casket" + kind);
		if (clues > 0)
		{
			page.text(clues == 1 ? "You have a clue to do" : "You have " + clues + " clues to do", Palette.ORANGE).icon("item:23182");
		}
		if (caskets > 0)
		{
			page.text(caskets == 1 ? "You have a casket to open" : "You have " + caskets + " caskets to open", Palette.ORANGE).icon(ICONS.get(tier.tier));
		}
	}
}
