package com.progressguide;

import com.progressguide.GuideData.Place;
import com.progressguide.GuideData.SkillGoal;
import com.progressguide.Page.Cell;
import com.progressguide.Page.Mark;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Experience;

/**
 * The pages that show progress as grids and charts: skills, total level, unlocks and boss kills.
 */
@RequiredArgsConstructor
class ProgressPages
{
	/** The order of the game's own skills tab */
	static final List<String> SKILLS = List.of(
		"Attack", "Hitpoints", "Mining", "Strength", "Agility", "Smithing", "Defence", "Herblore", "Fishing",
		"Ranged", "Thieving", "Cooking", "Prayer", "Crafting", "Firemaking", "Magic", "Fletching", "Woodcutting",
		"Runecraft", "Slayer", "Farming", "Construction", "Hunter", "Sailing");
	private static final int CLOSEST = 5;
	private static final int MAX = Experience.MAX_REAL_LEVEL;
	/** Ways to sort the skill goals, and the next one a click goes to */
	private static final List<String> SORTS = List.of("gap", "level", "gained");
	private static final List<String> SORT_NAMES = List.of("Furthest From Goal First", "Highest Level First", "Most Gained First");

	private static final int BEST_NEXT = 5;

	private final GuideData data;

	Page skills(PlayerState state)
	{
		List<Cell> cells = new ArrayList<>();
		for (String skill : SKILLS)
		{
			int level = state.level(skill);
			int xp = xp(skill, state);
			int gained = state.gained.getOrDefault(skill, 0);
			List<String> tip = new ArrayList<>();
			tip.add(String.format("%s XP:\t%,d", skill, xp));
			if (level < MAX)
			{
				int next = Experience.getXpForLevel(level + 1);
				tip.add(String.format("Next level at:\t%,d", next));
				tip.add(String.format("Remaining XP:\t%,d", next - xp));
			}
			if (gained > 0)
			{
				tip.add("Gained since Monday:\t" + gained);
			}
			cells.add(Cell.builder().icon("skill:" + skill).text(String.valueOf(level)).color(Palette.YELLOW).tip(tip).action(GuideData.training(skill, state)).build());
		}
		Page page = new Page("Skills", null, Mark.NONE, "skill:Overall").grid(new int[]{126, 126, 126}, 26, cells);
		long total = SKILLS.stream().mapToLong(skill -> xp(skill, state)).sum();
		page.grid(new int[]{378}, 26, List.of(Cell.builder().icon("skill:Overall").text(String.format("Total level: %,d", state.totalLevel()))
			.color(Palette.YELLOW).tip(List.of(String.format("Total XP:\t%,d", total))).build()));

		page.heading("Closest Level-Ups");
		SKILLS.stream().filter(skill -> state.level(skill) < MAX)
			.sorted(Comparator.comparingInt(skill -> toNext(skill, state))).limit(CLOSEST)
			.forEach(skill ->
			{
				int level = state.level(skill);
				int from = Experience.getXpForLevel(level);
				page.bar(skill + " to " + (level + 1), xp(skill, state) - from, Experience.getXpForLevel(level + 1) - from, 0,
					String.format("%,d XP left", toNext(skill, state))).icon("skill:" + skill);
			});
		return page;
	}

	private static int xp(String skill, PlayerState state)
	{
		return state.xp.getOrDefault(skill, Experience.getXpForLevel(state.level(skill)));
	}

	private static int toNext(String skill, PlayerState state)
	{
		return Experience.getXpForLevel(state.level(skill) + 1) - xp(skill, state);
	}

	Page skillGoals(PlayerState state)
	{
		Map<String, SkillGoal> goals = state.route.skillGoals.stream().collect(Collectors.toMap(goal -> goal.skill, goal -> goal));
		Comparator<String> byLevel = Comparator.comparingInt(state::level).reversed();
		Comparator<String> order = byLevel;
		if (state.skillSort.equals("gap"))
		{
			order = Comparator.<String>comparingInt(skill -> goals.containsKey(skill) ? state.level(skill) - goals.get(skill).level : 0)
				.thenComparing(skill -> !goals.containsKey(skill)).thenComparing(byLevel);
		}
		else if (state.skillSort.equals("gained"))
		{
			order = Comparator.<String>comparingInt(skill -> -state.gained.getOrDefault(skill, 0)).thenComparing(byLevel);
		}
		int sort = SORTS.indexOf(state.skillSort);
		Page page = new Page("Skill Goals", null, Mark.NONE, data.itemIcon("Max cape"));
		page.text(SORT_NAMES.get(sort), Palette.YELLOW).icon("sort").action("sort:" + SORTS.get((sort + 1) % SORTS.size()));
		SKILLS.stream().sorted(order).forEach(skill ->
		{
			SkillGoal goal = goals.get(skill);
			int level = state.level(skill);
			int gained = state.gained.getOrDefault(skill, 0);
			String right = goal == null ? String.valueOf(level) : level + " / " + goal.level;
			page.bar(gained > 0 ? skill + " (+" + gained + " since Monday)" : skill, level, MAX, goal == null ? 0 : goal.level, right).icon("skill:" + skill).action(GuideData.training(skill, state));
			if (goal != null)
			{
				int left = Experience.getXpForLevel(goal.level) - xp(skill, state);
				page.text(goal.why + (left > 0 ? String.format(", %,d XP left", left) : ", goal reached")
					+ (state.xpHour.containsKey(skill) && left > 0 ? ", " + timeLeft(skill, goal.level, state) : ""), Palette.MUTED).icon(Icons.BLANK);
			}
		});
		return page;
	}

	/** What the player is training now, and how long it takes at this pace */
	void training(Page page, PlayerState state)
	{
		if (state.xpHour.isEmpty())
		{
			return;
		}
		page.heading("Training Now");
		state.xpHour.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(3).forEach(entry ->
		{
			String skill = entry.getKey();
			int level = state.level(skill);
			int target = state.route.skillGoals.stream().filter(goal -> goal.skill.equals(skill) && goal.level > level).map(goal -> goal.level)
				.findFirst().orElse(Math.min(MAX, level + 1));
			int from = Experience.getXpForLevel(level);
			page.bar(skill + " to " + target, level < MAX ? xp(skill, state) - from : 1, level < MAX ? Experience.getXpForLevel(target) - from : 1, 0,
				timeLeft(skill, target, state)).icon("skill:" + skill)
				.text(String.format("%,d XP an hour", entry.getValue()), Palette.MUTED).icon(Icons.BLANK);
		});
	}

	/** Such as 3 h 20 min left, or empty when the skill isn't being trained */
	private static String timeLeft(String skill, int target, PlayerState state)
	{
		int hour = state.xpHour.getOrDefault(skill, 0);
		int left = Experience.getXpForLevel(target) - xp(skill, state);
		return hour <= 0 || left <= 0 ? "" : Timer.left(left * 3600L / hour) + " left";
	}

	Page totalLevel(PlayerState state)
	{
		Page page = new Page("Total Level Over Time", null, Mark.NONE, "chart").chart(state.history);
		if (state.history.size() > 1)
		{
			String first = state.history.firstKey();
			page.text(String.format("Up %,d levels since %s", state.totalLevel() - state.history.get(first), PagePainter.day(first)), Palette.TEXT);
		}
		return page;
	}

	Page places(PlayerState state)
	{
		Page page = new Page("Your Unlocks", null, Mark.NONE, data.itemIcon("Casket"));
		page.text("Click one when you unlock it.", Palette.MUTED);
		List<Place> next = data.places.stream().filter(place -> place.rank > 0 && !state.places.contains(place.id))
			.sorted(Comparator.comparingInt(place -> place.rank)).limit(BEST_NEXT).collect(Collectors.toList());
		if (!next.isEmpty())
		{
			page.heading("Best Ones Next");
			next.forEach(place -> page.text(place.name, Palette.YELLOW).icon("tick:off").action("unlock:" + place.id)
				.text(place.note, Palette.MUTED));
		}
		String group = null;
		for (Place place : data.places)
		{
			if (!place.place.equals(group))
			{
				page.heading(place.place);
				group = place.place;
			}
			if (state.places.contains(place.id))
			{
				page.struck(place.name, true).icon("tick:on");
			}
			else
			{
				page.text(place.name, Palette.TEXT).icon("tick:off");
			}
			page.action("unlock:" + place.id);
			if (!state.places.contains(place.id) && !next.contains(place))
			{
				page.text(place.note, Palette.MUTED);
			}
		}
		return page;
	}

	}
