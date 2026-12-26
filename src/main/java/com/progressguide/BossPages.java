package com.progressguide;

import com.progressguide.GuideData.Boss;
import com.progressguide.GuideData.BossGuide;
import com.progressguide.GuideData.GearSet;
import com.progressguide.GuideData.Step;
import com.progressguide.Page.Cell;
import com.progressguide.Page.Mark;
import com.progressguide.Page.Span;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;

/**
 * The big goals to work toward and the boss kills, and behind each of them a guide.
 */
@RequiredArgsConstructor
class BossPages
{
	static final String TAB = "Bosses";
	static final String ALL = "All Bosses";
	static final String TOWARD = "Work Toward";
	private static final String GOALS = "Goals, in Order";
	private static final int[] COLUMNS = {63, 63, 63, 63, 63, 63};

	private final GuideData data;
	private final GuideContent content;

	List<Page> build(PlayerState state)
	{
		List<Page> pages = new ArrayList<>();
		pages.add(toward(state));
		pages.add(kills(state));
		for (Boss boss : data.bosses)
		{
			BossGuide guide = data.bossGuide(boss.name);
			if (guide != null)
			{
				pages.add(guide(boss, guide, state));
			}
		}
		for (String name : data.toward)
		{
			Boss boss = data.bosses.stream().filter(b -> b.name.equals(name)).findFirst().orElse(null);
			BossGuide guide = goal(name);
			Page page = boss == null ? goal(guide, state) : fill(new Page(guide.label, GOALS, Mark.NONE, "boss:" + boss.icon), boss, guide, state);
			page.back = TOWARD;
			pages.add(page);
		}
		return pages;
	}

	/** Not only the name, because a page with the easiest achievements of a boss may have that */
	static String title(Boss boss)
	{
		return boss.name + " Guide";
	}

	private static int kills(Boss boss, PlayerState state)
	{
		return state.bossKills.getOrDefault(boss.name, 0);
	}

	private BossGuide goal(String name)
	{
		BossGuide guide = data.bossGuide(name);
		return guide != null ? guide : data.goalGuides.stream().filter(goal -> goal.bosses.contains(name)).findFirst().orElseThrow();
	}

	/** Every goal with how much of its lowest levels, gear and quests the player has */
	private Page toward(PlayerState state)
	{
		Page page = new Page(TOWARD, null, Mark.NONE, "chart");
		for (String name : data.toward)
		{
			BossGuide guide = goal(name);
			List<Requirement> all = Stream.of(guide.needs, guide.low, guide.have).flatMap(List::stream).map(rule -> Requirement.check(rule, state))
				.filter(found -> found.getStatus() != Requirement.Status.UNSURE).collect(Collectors.toList());
			int met = (int) all.stream().filter(Requirement::isMet).count();
			page.bar(guide.label, met, all.size(), 0, met == all.size() ? "Minimum met" : met + " of " + all.size())
				.icon(guide.item != null ? data.itemIcon(guide.item) : data.bossIcon(name)).action(GuideWindow.OPEN + guide.label);
		}
		return page;
	}

	private Page kills(PlayerState state)
	{
		List<Cell> cells = new ArrayList<>();
		int killed = 0;
		for (Boss boss : data.bosses)
		{
			int kills = kills(boss, state);
			killed += kills > 0 ? 1 : 0;
			cells.add(Cell.builder().icon("boss:" + boss.icon).text(kills > 0 ? String.format("%,d", kills) : "--")
				.color(kills > 0 ? Palette.YELLOW : Palette.MUTED).dim(kills == 0).tip(List.of(boss.name))
				.action(data.bossGuide(boss.name) == null ? null : GuideWindow.OPEN + title(boss)).build());
		}
		return new Page(ALL, null, Mark.NONE, data.itemIcon("Hill giant club"))
			.text(killed + " of " + data.bosses.size() + " bosses killed", Palette.YELLOW)
			.grid(COLUMNS, 25, cells);
	}

	private Page guide(Boss boss, BossGuide guide, PlayerState state)
	{
		Page page = fill(new Page(title(boss), null, Mark.NONE, "boss:" + boss.icon), boss, guide, state);
		page.listed = false;
		page.back = ALL;
		return page;
	}

	/** A goal that isn't a boss */
	private Page goal(BossGuide guide, PlayerState state)
	{
		Page page = new Page(guide.label, GOALS, Mark.NONE, data.itemIcon(guide.item));
		page.aside = overview(null, guide, state);
		if (!state.finished(guide.quest))
		{
			content.getReady(page, Planner.LATER + guide.quest, guide.quest, state);
		}
		way(page, guide, state);
		page.heading("What to Expect");
		guide.notes.forEach(note -> page.text("- " + note, Palette.TEXT));
		return page;
	}

	/** The steps toward a first win. What the game or the bank shows as done is crossed out. */
	private void way(Page page, BossGuide guide, PlayerState state)
	{
		if (guide.steps.isEmpty())
		{
			return;
		}
		page.heading("The Way There");
		int number = 1;
		for (Step step : guide.steps)
		{
			String text = number++ + ". " + step.text;
			List<Requirement> rules = step.rules.stream().map(rule -> Requirement.check(rule, state)).collect(Collectors.toList());
			if (!rules.isEmpty() && rules.stream().allMatch(Requirement::isMet))
			{
				page.struck(text, rules.stream().allMatch(rule -> rule.getStatus() == Requirement.Status.COMPLETED));
			}
			else
			{
				page.text(text, Palette.TEXT);
			}
		}
	}

	private Page fill(Page page, Boss boss, BossGuide guide, PlayerState state)
	{
		page.aside = overview(boss, guide, state);
		boolean own = guide.page == null;
		content.getReady(page, own ? Planner.BOSS + boss.name : "topic:" + guide.page, own ? boss.name : guide.page.substring(guide.page.indexOf('/') + 1), state);
		way(page, guide, state);
		page.heading("Good to Know");
		guide.notes.forEach(note -> page.text("- " + note, Palette.TEXT));
		page.text("Read About the Fight on the Wiki", Palette.ORANGE).icon(Icons.BLANK).action(GuideWindow.WIKI + guide.bosses.get(0));
		for (GearSet set : guide.gear)
		{
			page.heading("Best Gear: " + set.name);
			for (GuideData.GearSlot slot : set.slots)
			{
				page.text(slot.slot, Palette.YELLOW).spans(owned(slot.items, state));
			}
		}
		if (!guide.pack.isEmpty())
		{
			page.heading("Inventory");
			for (String token : guide.pack)
			{
				if (token.startsWith("~"))
				{
					page.text(token.substring(1).trim(), Palette.TEXT);
					continue;
				}
				page.spans(owned(List.of(token.split("/")), state));
			}
		}
		return page;
	}

	/** Best first. What the player has is crossed out in a plain color, as everywhere. */
	private List<Span> owned(List<String> items, PlayerState state)
	{
		List<Span> spans = new ArrayList<>();
		for (String item : items)
		{
			boolean have = state.count(item) > 0;
			spans.add(new Span(item, have ? Palette.MUTED : Palette.TEXT, have, have ? null : data.howToGet(List.of(item), 1, state)));
		}
		return spans;
	}

	private Page overview(Boss boss, BossGuide guide, PlayerState state)
	{
		Page page = new Page("", null, Mark.NONE, null);
		String danger = guide.danger(state.account);
		if (danger != null)
		{
			page.text(danger, guide.isSafe(state.account) ? Palette.GREEN : Palette.RED);
		}
		if (boss != null)
		{
			int kills = kills(boss, state);
			page.text(kills == 0 ? "No kills yet" : String.format(kills == 1 ? "%,d kill" : "%,d kills", kills), Palette.YELLOW);
		}
		page.heading(boss == null ? "What It Is" : "Combat Style").text(guide.style, Palette.TEXT);
		rules(page, "To Get In", guide.needs, state);
		rules(page, guide.sure ? "Lowest Levels" : "Lowest Levels (Estimate)", guide.low, state);
		rules(page, "Lowest Gear (Estimate)", guide.have, state);
		rules(page, "Recommended Levels", guide.levels, state);
		return page;
	}

	/** The whole fight but its gear, for the sidebar */
	void about(Page page, String name, PlayerState state)
	{
		BossGuide guide = data.bossGuide(name);
		page.blocks.addAll(overview(data.bosses.stream().filter(boss -> boss.name.equals(name)).findFirst().orElse(null), guide, state).blocks);
		way(page, guide, state);
		page.heading("Good to Know");
		guide.notes.forEach(note -> page.text("- " + note, Palette.TEXT));
		page.text("Read About the Fight on the Wiki", Palette.ORANGE).icon(Icons.BLANK).action(GuideWindow.WIKI + guide.bosses.get(0));
	}

	private void rules(Page page, String heading, List<String> rules, PlayerState state)
	{
		if (rules.isEmpty())
		{
			return;
		}
		page.heading(heading);
		rules.forEach(rule -> content.requirement(page, rule, state));
	}
}
