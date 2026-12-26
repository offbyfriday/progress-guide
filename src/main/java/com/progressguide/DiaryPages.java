package com.progressguide;

import com.progressguide.GuideData.DiaryTask;
import com.progressguide.GuideData.Level;
import com.progressguide.GuideData.Region;
import com.progressguide.Page.Cell;
import com.progressguide.Page.Mark;
import com.progressguide.Page.Span;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;

/**
 * The Diaries tab: every diary with its bar, and a guide for each one behind its bar.
 */
@RequiredArgsConstructor
class DiaryPages
{
	static final String TAB = "Diaries";
	static final String ALL = "All Diaries";
	private static final int CLOSEST = 3;
	private static final int[] COLUMNS = {114, 66, 66, 66, 66};

	private final GuideData data;
	private final GuideContent content;

	List<Page> build(PlayerState state)
	{
		List<Page> pages = new ArrayList<>();
		pages.add(all(state));
		List<String> closest = closest(state);
		List<Page> hidden = new ArrayList<>();
		Map<String, Page> shown = new LinkedHashMap<>();
		closest.forEach(name -> shown.put(name, null));
		for (Region region : data.diaries)
		{
			for (Level level : region.levels)
			{
				Page page = guide(region, level, state);
				if (shown.containsKey(page.title))
				{
					shown.put(page.title, page);
				}
				else
				{
					page.listed = false;
					hidden.add(page);
				}
			}
		}
		pages.addAll(shown.values());
		pages.addAll(hidden);
		return pages;
	}

	static boolean isDone(DiaryTask task, PlayerState state)
	{
		return state.diaryTasks.contains(task.check);
	}

	private static int done(Level level, PlayerState state)
	{
		return (int) level.tasks.stream().filter(task -> isDone(task, state)).count();
	}

	private static int left(Level level, PlayerState state)
	{
		return level.tasks.size() - done(level, state);
	}

	/** The easy and medium diaries with the fewest tasks left */
	private List<String> closest(PlayerState state)
	{
		Map<String, Level> levels = new LinkedHashMap<>();
		data.diaries.forEach(region -> region.levels.forEach(level -> levels.put(region.name + " " + level.tier, level)));
		Stream<String> others = levels.keySet().stream()
			.filter(name -> name.endsWith("Easy") || name.endsWith("Medium"))
			.filter(name -> !name.startsWith("Wilderness"))
			.sorted(Comparator.comparingInt(name -> left(levels.get(name), state)));
		return others.filter(name -> left(levels.get(name), state) > 0)
			.limit(CLOSEST).collect(Collectors.toList());
	}

	private Page all(PlayerState state)
	{
		List<Cell> cells = new ArrayList<>();
		int done = 0;
		int total = 0;
		for (Region region : data.diaries)
		{
			if (cells.isEmpty())
			{
				cells.add(Cell.builder().build());
				region.levels.forEach(level -> cells.add(Cell.builder().text(level.tier).color(Palette.ORANGE).build()));
			}
			cells.add(Cell.builder().text(region.name).build());
			for (Level level : region.levels)
			{
				int have = done(level, state);
				int need = level.tasks.size();
				done += have;
				total += need;
				cells.add(Cell.builder().have(have).need(need).text(have + "/" + need).color(have == need ? Palette.GREEN : Palette.TEXT)
					.action(GuideWindow.OPEN + region.name + " " + level.tier).build());
			}
		}
		return new Page(ALL, null, Mark.NONE, data.itemIcon("Achievement diary cape"))
			.text(String.format("%,d of %,d tasks done", done, total), Palette.YELLOW)
			.grid(COLUMNS, 20, cells);
	}

	private Page guide(Region region, Level level, PlayerState state)
	{
		int done = done(level, state);
		int size = level.tasks.size();
		Page page = new Page(region.name + " " + level.tier, "Closest to Done", done == size ? Mark.DONE : Mark.NONE, level.icon);
		page.back = ALL;
		page.aside = overview(level, state);
		page.text(done == size ? "All " + size + " tasks done" : done + " of " + size + " tasks done", done == size ? Palette.GREEN : Palette.YELLOW);
		if (done < size)
		{
			content.followDiary(page, page.title, state);
		}
		page.heading("Tasks");
		for (int i = 0; i < level.tasks.size(); i++)
		{
			DiaryTask task = level.tasks.get(i);
			if (isDone(task, state))
			{
				page.struck(task.text, true);
				continue;
			}
			page.text(task.text, Palette.TEXT).details(kit(task, Planner.key(page.title, i), state));
			needs(page, task, state);
		}
		return page;
	}

	private void needs(Page page, DiaryTask task, PlayerState state)
	{
		List<Span> needs = new ArrayList<>();
		for (String rule : task.rules)
		{
			Requirement need = Requirement.check(rule, state);
			needs.add(new Span(need.getText(), need.getColor(), need.isMet(), content.howToGet(rule, state)));
		}
		page.spans(needs);
		note(page, task.note, state);
	}

	/** What a task takes, for the sidebar */
	void about(Page page, DiaryTask task, PlayerState state)
	{
		page.heading("Requirements");
		needs(page, task, state);
		if (task.tip != null)
		{
			page.heading("Tip").text(task.tip, Palette.TEXT);
		}
	}

	private static void note(Page page, String note, PlayerState state)
	{
		// The safe deaths are those of a hardcore on their own
		if (note == null || note.startsWith("\u2713") && state.account != Account.HARDCORE)
		{
			return;
		}
		char kind = note.charAt(0);
		boolean marked = kind == '!' || kind == '\u2713';
		page.text(marked ? note.substring(1).trim() : note, kind == '!' ? Palette.RED : marked ? Palette.GREEN : Palette.MUTED);
	}

	private List<Page.Block> kit(DiaryTask task, String key, PlayerState state)
	{
		Page kit = new Page("", null, Mark.NONE, null);
		content.getReady(kit, key, task.text, state);
		if (!task.steps.isEmpty())
		{
			kit.heading("Steps");
			task.steps.forEach(step -> kit.text(step, Palette.TEXT));
		}
		content.pack(kit, "Inventory", Loadout.tools(task.bring, state), state);
		content.gear(kit, Loadout.gear(task, state), state);
		if (task.tip != null)
		{
			kit.heading("Tip").text(task.tip, Palette.TEXT);
		}
		return kit.blocks;
	}

	/** What the whole level takes: the highest of each skill, every quest, and the items its unfinished tasks use */
	private Page overview(Level level, PlayerState state)
	{
		Map<String, String> skills = new LinkedHashMap<>();
		Map<String, String> quests = new LinkedHashMap<>();
		Map<String, String> items = new LinkedHashMap<>();
		for (DiaryTask task : level.tasks)
		{
			for (String rule : task.rules)
			{
				switch (rule.split(":")[0])
				{
					case "skill":
					case "sum":
					case "combat":
					case "qp":
					case "kudos":
						keepHigher(skills, rule);
						break;
					case "quest":
					case "begun":
					case "part":
						String quest = rule.split(":")[1];
						// Finishing a quest covers having started it
						if (!quests.containsKey(quest) || rule.startsWith("quest:"))
						{
							quests.put(quest, rule);
						}
						break;
					default:
						if (!isDone(task, state))
						{
							keepHigher(items, rule);
						}
				}
			}
		}
		Page page = new Page("", null, Mark.NONE, null).text(level.warning, Palette.RED);
		list(page, "Skills", skills.values(), Comparator.comparing(DiaryPages::amount).reversed(), state);
		list(page, "Quests", quests.values(), (a, b) -> 0, state);
		list(page, "Items", items.values(), (a, b) -> 0, state);
		return page.heading("Reward").text(level.reward + ".", Palette.TEXT);
	}

	private void list(Page page, String heading, Collection<String> rules, Comparator<String> order, PlayerState state)
	{
		if (rules.isEmpty())
		{
			return;
		}
		page.heading(heading);
		rules.stream()
			.sorted(Comparator.comparing((String rule) -> Requirement.check(rule, state).isMet()).thenComparing(order))
			.forEach(rule -> content.requirement(page, rule, state));
	}

	private static void keepHigher(Map<String, String> rules, String rule)
	{
		String[] part = rule.split(":");
		boolean amountOnly = part.length == 2 && !part[0].equals("ask");
		rules.merge(amountOnly ? part[0] : part[0] + ":" + part[1], rule, (a, b) -> amount(a) >= amount(b) ? a : b);
	}

	private static int amount(String rule)
	{
		String[] part = rule.split(":");
		return part[0].equals("ask") ? 0 : Integer.parseInt(part[Math.min(2, part.length - 1)]);
	}
}
