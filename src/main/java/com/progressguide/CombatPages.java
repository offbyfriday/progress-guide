package com.progressguide;

import com.progressguide.GuideData.CombatTask;
import com.progressguide.GuideData.Monster;
import com.progressguide.GuideData.Tier;
import com.progressguide.Page.Mark;
import com.progressguide.Page.Span;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * The combat achievements: the reward tiers, and behind each one a page with all of its achievements by boss.
 */
@RequiredArgsConstructor
class CombatPages
{
	/** Safe for a hardcore group as well. The others are safe only alone. */
	private static final List<String> SAFE_FOR_GROUPS = List.of("Galvek", "Glough");

	static final String ALL = "Reward Tiers";

	/** The achievements of one boss in one tier */
	@RequiredArgsConstructor
	private static class Group
	{
		final Monster monster;
		final List<CombatTask> tasks;
		final int done;
		/** Nothing is known to be in the way, and it isn't in the Wilderness */
		final boolean open;

		boolean isDone()
		{
			return done == tasks.size();
		}
	}

	private final GuideData data;

	List<Page> build(PlayerState state)
	{
		List<Page> pages = new ArrayList<>();
		pages.add(tiers(state));
		data.tiers.forEach(tier -> pages.add(tier(tier, state)));
		return pages;
	}

	static String title(Tier tier)
	{
		return tier.name + " Achievements";
	}

	private Page tiers(PlayerState state)
	{
		Page page = new Page(ALL, "Rewards", Mark.NONE, data.itemIcon("Ghommal's hilt 1"));
		for (Tier tier : data.tiers)
		{
			page.bar(tier.name, Math.min(state.combatPoints, tier.need), tier.need).icon(tier.icon).action(GuideWindow.OPEN + title(tier));
			tier.rewards.forEach(reward -> page.text(reward, Palette.MUTED));
		}
		return page;
	}

	private Page tier(Tier tier, PlayerState state)
	{
		List<Group> groups = groups(tier, state);
		int size = groups.stream().mapToInt(group -> group.tasks.size()).sum();
		int done = groups.stream().mapToInt(group -> group.done).sum();
		Page page = new Page(title(tier), "Rewards", done == size ? Mark.DONE : Mark.NONE, tier.icon);
		page.listed = false;
		page.back = ALL;
		page.aside = overview(tier, groups, state);
		page.text(done == size ? "All " + size + " achievements done" : done + " of " + size + " achievements done",
			done == size ? Palette.GREEN : Palette.YELLOW);
		for (Group group : groups)
		{
			page.heading(group.monster.name).icon(group.monster.icon);
			if (!group.isDone())
			{
				boolean safe = group.monster.isSafe() && (state.account == Account.HARDCORE || SAFE_FOR_GROUPS.contains(group.monster.name));
				if (group.monster.isWilderness() || safe && state.account.isHardcore())
				{
					page.text(group.monster.danger, safe ? Palette.GREEN : Palette.RED);
				}
				page.spans(group.monster.rules.stream().map(rule -> Requirement.check(rule, state))
					.map(need -> new Span(need.getText(), need.getColor(), need.isMet())).collect(Collectors.toList()));
			}
			group.tasks.stream().sorted(Comparator.comparing(task -> isDone(task, state))).forEach(task ->
			{
				if (isDone(task, state))
				{
					page.struck(task.name, true);
					return;
				}
				page.text(task.name, Palette.YELLOW).text(task.text, Palette.TEXT);
			});
		}
		return page;
	}

	private Page overview(Tier tier, List<Group> groups, PlayerState state)
	{
		Page page = new Page("", null, Mark.NONE, null);
		if (state.account.isHardcore())
		{
			page.text("Death is not safe unless it says so", Palette.RED);
		}
		page.heading("Reward").text(state.combatPoints >= tier.need ? "Ready to claim"
			: String.format("%,d points to go", tier.need - state.combatPoints), Palette.YELLOW);
		tier.rewards.forEach(reward -> page.text(reward, Palette.TEXT));
		list(page, "Unlocked", groups.stream().filter(group -> !group.isDone() && group.open).collect(Collectors.toList()));
		list(page, "Not Yet", groups.stream().filter(group -> !group.isDone() && !group.open).collect(Collectors.toList()));
		list(page, "Finished", groups.stream().filter(Group::isDone).collect(Collectors.toList()));
		return page;
	}

	private static void list(Page page, String heading, List<Group> groups)
	{
		if (groups.isEmpty())
		{
			return;
		}
		page.heading(heading);
		for (Group group : groups)
		{
			String line = group.monster.name + " " + group.done + "/" + group.tasks.size();
			if (group.isDone())
			{
				page.struck(line, true);
			}
			else
			{
				page.text(line, Palette.TEXT);
			}
			page.icon(group.monster.icon);
		}
	}

	/** What can be fought now first, then what is still locked, then what is finished */
	private List<Group> groups(Tier tier, PlayerState state)
	{
		Map<String, List<CombatTask>> tasks = data.combatTasks.stream().filter(task -> task.tier.equals(tier.name))
			.collect(Collectors.groupingBy(task -> task.monster, LinkedHashMap::new, Collectors.toList()));
		return data.monsterList.stream().filter(monster -> tasks.containsKey(monster.name))
			.map(monster ->
			{
				List<CombatTask> mine = tasks.get(monster.name);
				boolean open = !monster.isWilderness() && monster.rules.stream().map(rule -> Requirement.check(rule, state))
					.allMatch(need -> need.isMet() || need.getStatus() == Requirement.Status.UNSURE);
				return new Group(monster, mine, (int) mine.stream().filter(task -> isDone(task, state)).count(), open);
			})
			.sorted(Comparator.comparing(Group::isDone).thenComparing(group -> !group.open).thenComparing(group -> group.monster.name))
			.collect(Collectors.toList());
	}

	private static boolean isDone(CombatTask task, PlayerState state)
	{
		return state.combatTasks.contains(task.id);
	}
}
