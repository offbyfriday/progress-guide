package com.progressguide;

import com.progressguide.Loadout.Want;
import com.progressguide.Page.Block;
import com.progressguide.Page.Mark;
import com.progressguide.Sources.Item;
import com.progressguide.Sources.Source;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Value;
import net.runelite.client.util.ColorUtil;
import org.apache.commons.text.WordUtils;

/**
 * The fastest way for this player to get something they don't have. Worked out the first time it is looked at.
 */
class HowToGet
{
	/** Materials of materials are followed this far */
	private static final int DEPTH = 3;
	private static final int OTHER_WAYS = 2;
	private static final int TIP_LETTERS = 55;
	private static final double NEVER = 1e9;
	private static final double HOUR = 3600;
	private static final double UNKNOWN = 5 * HOUR;
	/** Starts a line of a tip that has to stand out */
	static final String WARNING = "!";

	private final Sources sources;
	/** Any one of these will do, and each asks for all of its items */
	private final List<List<Want>> options;
	private final String quest;
	private final PlayerState state;
	private List<Goal> goals;

	/** One item to get, and the ways to it, fastest first */
	@Value
	private static class Goal
	{
		Item item;
		int amount;
		List<Source> ways;
		double time;
	}

	private HowToGet(Sources sources, List<List<Want>> options, String quest, PlayerState state)
	{
		this.sources = sources;
		this.options = options;
		this.quest = quest;
		this.state = state;
	}

	/** Null when none of these is an item the guide knows a way to */
	static HowToGet of(Sources sources, List<List<Want>> options, String quest, PlayerState state)
	{
		boolean known = options.stream().flatMap(List::stream).flatMap(want -> want.getNames().stream())
			.anyMatch(name -> sources.find(name) != null || sources.during(quest, name) != null);
		return known ? new HowToGet(sources, options, quest, state) : null;
	}

	static HowToGet of(Sources sources, List<String> names, int amount, PlayerState state)
	{
		return of(sources, List.of(List.of(new Want(names, amount))), null, state);
	}

	/** What to show while the mouse is over the item */
	List<String> tip()
	{
		List<String> lines = new ArrayList<>();
		String now = during();
		if (now != null)
		{
			lines.add("For this quest: " + now);
		}
		List<Goal> goals = goals();
		for (Goal goal : goals)
		{
			Source best = goal.ways.get(0);
			lines.add((goals.size() > 1 || isChoice() ? goal.item.name + ": " : "") + best.text);
			warnings(best).forEach(line -> lines.add(WARNING + line));
			List<String> missing = missing(best);
			if (!missing.isEmpty())
			{
				lines.add(WARNING + "You still need: " + String.join(", ", missing));
			}
		}
		lines.add("Click for more");
		return lines;
	}

	/** The tip for a box outside the guide, where nothing opens. RuneLite draws it on lines of its own. */
	String tooltip()
	{
		return tip().stream().limit(tip().size() - 1).map(line ->
		{
			boolean warning = line.startsWith(WARNING);
			String words = WordUtils.wrap(warning ? line.substring(1) : line, TIP_LETTERS, "</br>", false);
			return warning ? Arrays.stream(words.split("</br>")).map(part -> ColorUtil.wrapWithColorTag(part, Palette.RED)).collect(Collectors.joining("</br>")) : words;
		}).collect(Collectors.joining("</br>"));
	}

	/** What a click shows */
	List<Block> details()
	{
		Page page = new Page("", null, Mark.NONE, null);
		String now = during();
		if (now != null)
		{
			page.text("For this quest: " + now, Palette.YELLOW);
		}
		for (Goal goal : goals())
		{
			if (goals.size() > 1 || isChoice())
			{
				page.heading(goal.item.name);
			}
			Source best = goal.ways.get(0);
			page.text(best.text, Palette.YELLOW);
			warnings(best).forEach(line -> page.text(line, Palette.RED));
			for (Requirement need : needs(best))
			{
				if (need.isMet())
				{
					page.struck(need.getText(), need.getStatus() == Requirement.Status.COMPLETED);
				}
				else
				{
					page.text(need.getText(), need.getColor());
				}
			}
			best.tools.forEach(tool -> part(page, tool, 1));
			best.mats.forEach(mat -> part(page, (String) mat.get(0), needed(mat, goal.amount)));
			List<Source> others = goal.ways.stream().skip(1).filter(way -> isWorthNaming(way, best)).limit(OTHER_WAYS).collect(Collectors.toList());
			if (!others.isEmpty())
			{
				page.text("Other Ways", Palette.ORANGE);
			}
			for (Source way : others)
			{
				List<String> missing = missing(way);
				page.text("- " + way.text + (way.wild == 1 ? " Wilderness!" : "") + (missing.isEmpty() ? "" : " Needs " + String.join(", ", missing) + "."), way.wild == 1 ? Palette.RED : Palette.TEXT);
			}
			page.text("Read More on the Wiki", Palette.ORANGE).action(GuideWindow.WIKI + goal.item.page());
		}
		return page.blocks;
	}

	/** A tool or a material, crossed out when the player has it and with its own way to get it when not */
	private void part(Page page, String name, int amount)
	{
		String text = amount > 1 ? String.format("%s x%,d", name, amount) : name;
		if (state.count(name) >= amount)
		{
			page.struck(text, false);
			return;
		}
		page.text(text, state.bankKnown ? Palette.RED : Palette.TEXT).howTo(of(sources, List.of(name), amount, state));
	}

	private String during()
	{
		return options.stream().flatMap(List::stream).flatMap(want -> want.getNames().stream())
			.map(name -> sources.during(quest, name)).filter(text -> text != null).findFirst().orElse(null);
	}

	/** Whether any of several items will do, so that the easiest one has to be named */
	private boolean isChoice()
	{
		return options.stream().flatMap(List::stream).anyMatch(want -> want.getNames().size() > 1);
	}

	private List<Goal> goals()
	{
		if (goals == null)
		{
			goals = options.stream().map(this::goals).filter(found -> !found.isEmpty())
				.min(Comparator.comparingDouble(found -> found.stream().mapToDouble(Goal::getTime).sum())).orElse(Collections.emptyList());
		}
		return goals;
	}

	/** The items of one option that are still missing. Empty when there is one that nothing is known about. */
	private List<Goal> goals(List<Want> wants)
	{
		List<Goal> found = new ArrayList<>();
		for (Want want : wants)
		{
			if (state.bankKnown && want.in(state.owned()))
			{
				continue;
			}
			Goal best = want.getNames().stream().map(name -> goal(name, want.getAmount())).filter(goal -> goal != null)
				.min(Comparator.comparingDouble(Goal::getTime)).orElse(null);
			if (best == null)
			{
				return Collections.emptyList();
			}
			found.add(best);
		}
		return found;
	}

	private Goal goal(String name, int amount)
	{
		Item item = sources.find(name);
		if (item == null)
		{
			return null;
		}
		int missing = Math.max(1, amount - state.count(name));
		List<Source> ways = ways(item).stream().sorted(Comparator.comparingDouble(way -> time(way, missing, DEPTH, new HashSet<>(Set.of(item.name)))))
			.collect(Collectors.toList());
		return ways.isEmpty() ? null : new Goal(item, missing, ways, time(ways.get(0), missing, DEPTH, new HashSet<>(Set.of(item.name))));
	}

	private List<Source> ways(Item item)
	{
		List<Source> ways = new ArrayList<>(item.from);
		if (!state.account.isIron() && item.trade == 1 && (state.member || item.m == 0))
		{
			Source market = new Source();
			market.kind = "market";
			market.text = "Buy it on the Grand Exchange.";
			market.time = 60;
			ways.add(market);
		}
		return ways;
	}

	/** About how many seconds it takes this player. What they can't do yet, and what could kill them, counts as much longer. */
	private double time(Source way, int amount, int depth, Set<String> above)
	{
		double time = way.time + way.token * HOUR / 2;
		if (way.m == 1 && !state.member)
		{
			return NEVER;
		}
		if (way.hp > 0)
		{
			double damage = 0.5 + combatLevel() / 22.0;
			time += Math.ceil(amount / way.chance) * (8 + way.hp / damage);
		}
		else
		{
			time += way.each * (way.chance > 0 ? Math.ceil(amount / way.chance) : amount);
		}
		// Something much stronger is no quick way, and least of all for a hardcore
		time += Math.max(0, way.level - combatLevel() * (state.account.isHardcore() ? 0.8 : 1.2)) * 150;
		if (way.cost > 0)
		{
			long price = (long) way.cost * amount;
			time += price / (state.count("Coins") >= price ? 300.0 : 25.0);
		}
		if (way.stock > 0)
		{
			time += (amount - 1) / way.stock * 20.0;
		}
		if (way.wild == 1)
		{
			time += state.account.isHardcore() ? 100 * HOUR : HOUR / 2;
		}
		for (String rule : way.needs)
		{
			time += wait(rule);
		}
		for (String tool : way.tools)
		{
			time += Math.min(HOUR / 6, part(tool, 1, depth, above));
		}
		for (List<Object> mat : way.mats)
		{
			time += part((String) mat.get(0), needed(mat, amount), depth, above);
		}
		return time;
	}

	private double part(String name, int amount, int depth, Set<String> above)
	{
		int missing = amount - state.count(name);
		if (missing <= 0)
		{
			return 0;
		}
		Item item = sources.find(name);
		if (item == null || depth == 0 || !above.add(item.name))
		{
			// Nothing tells how long this takes, so it is no reason to call it fast
			return UNKNOWN;
		}
		double best = ways(item).stream().mapToDouble(way -> time(way, missing, depth - 1, above)).min().orElse(UNKNOWN);
		above.remove(item.name);
		return best;
	}

	private static int needed(List<Object> mat, int amount)
	{
		return (int) Math.ceil(((Number) mat.get(1)).doubleValue() * amount - 1e-6);
	}

	/** How long it takes to meet a rule, very roughly */
	private double wait(String rule)
	{
		Requirement need = Requirement.check(rule, state);
		if (need.isMet())
		{
			return 0;
		}
		String[] part = rule.split(":");
		switch (part[0])
		{
			case "ask":
				// Most are small things, but these are not
				return part[1].toLowerCase(Locale.ROOT).contains("fire cape") || part[1].startsWith("Gear strong") ? 20 * HOUR : part[1].startsWith("A way to get to") ? HOUR : 300;
			case "skill":
				return HOUR / 2 + HOUR / 4 * (Integer.parseInt(part[2]) - state.level(part[1]));
			case "begun":
				return HOUR;
			default:
				return 3 * HOUR;
		}
	}

	private int combatLevel()
	{
		return Math.max(3, state.combatLevel);
	}

	private List<Requirement> needs(Source way)
	{
		return way.needs.stream().map(rule -> Requirement.check(rule, state)).collect(Collectors.toList());
	}

	private List<String> missing(Source way)
	{
		return needs(way).stream().filter(need -> !need.isMet()).map(Requirement::getText).collect(Collectors.toList());
	}

	/** Not another shop when there is one already that is easier to reach */
	private boolean isWorthNaming(Source way, Source best)
	{
		return !(way.m == 1 && !state.member) && !(way.wild == 1 && state.account.isHardcore())
			&& (!way.kind.equals(best.kind) || !way.kind.equals("shop") || missing(way).isEmpty());
	}

	private List<String> warnings(Source way)
	{
		List<String> warnings = new ArrayList<>();
		boolean safe = way.safe == 1 && state.account == Account.HARDCORE;
		String cost = safe ? null : state.deathCost();
		String end = safe ? " Death is safe there." : cost == null ? "" : " " + cost + ".";
		if (way.wild == 1)
		{
			warnings.add("This is in the Wilderness, where other players can kill you." + end);
		}
		if (way.level > combatLevel())
		{
			warnings.add((way.hp > 0 ? "Level " + way.level + " is above your own combat level." : "This is dangerous at your combat level.") + end);
		}
		else if (safe)
		{
			warnings.add("Bring food." + end);
		}
		else if (way.level > Math.max(20, combatLevel() / 2) && cost != null)
		{
			warnings.add("Bring food." + end);
		}
		if (way.m == 1 && !state.member)
		{
			warnings.add("This is for members only.");
		}
		return warnings;
	}
}
