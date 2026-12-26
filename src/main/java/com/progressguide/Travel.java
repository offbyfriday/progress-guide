package com.progressguide;

import com.progressguide.GuideData.Topic;
import com.progressguide.Page.Mark;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * How to get to the places an activity takes you. It follows the teleports the player has, where their house is, and what
 * they switched on or off themselves.
 */
class Travel
{
	/** A kind of teleport to switch on or off */
	static class Means
	{
		String id;
		String name;
		String icon;
		/** On by itself when every rule in one of these lists is met */
		List<List<String>> auto = Collections.emptyList();
		String needs;

		private boolean found(PlayerState state)
		{
			return auto.stream().anyMatch(rules -> met(rules, state));
		}
	}

	/** One way to a place. The first one of a place that the player can use counts. */
	static class Way
	{
		String to;
		String how;
		List<String> means = Collections.emptyList();
		List<String> rules = Collections.emptyList();
		/** Where the house has to be, or null */
		String house;
		/** What it takes, written like the lists in the guide */
		List<String> bring = Collections.emptyList();
		List<String> wear = Collections.emptyList();
	}

	List<Means> means = Collections.emptyList();
	/** The places a house can stand, by the number the game has for them */
	Map<Integer, String> houses = Collections.emptyMap();
	/** By the title of the activity */
	Map<String, List<Way>> ways = Collections.emptyMap();

	private static boolean met(List<String> rules, PlayerState state)
	{
		return rules.stream().allMatch(rule -> Requirement.check(rule, state).isMet());
	}

	private boolean isOn(Means means, PlayerState state)
	{
		return state.setup.travel.getOrDefault(means.id, means.found(state));
	}

	private String house(PlayerState state)
	{
		return state.setup.house == null ? houses.get(state.house) : state.setup.house;
	}

	private List<Way> ways(Topic topic)
	{
		return ways.getOrDefault(topic.way == null ? topic.title : topic.way, List.of());
	}

	/** Every item some way takes */
	Collection<String> items()
	{
		return ways.values().stream().flatMap(List::stream).flatMap(way -> Stream.concat(way.bring.stream(), way.wear.stream())).collect(Collectors.toSet());
	}

	/** Adds the ways this player can use to the pack lists. Topics are kept between looks, so it starts from the plain lists each time. */
	void apply(Collection<Topic> topics, PlayerState state)
	{
		Map<String, Means> byId = means.stream().collect(Collectors.toMap(means -> means.id, means -> means));
		for (Topic topic : topics)
		{
			List<Way> all = ways(topic);
			if (all.isEmpty())
			{
				continue;
			}
			if (topic.plainBring == null)
			{
				topic.plainBring = topic.bring;
				topic.plainWear = topic.wear;
			}
			Map<String, Way> best = new LinkedHashMap<>();
			all.stream().filter(way -> way.means.stream().allMatch(id -> isOn(byId.get(id), state)) && met(way.rules, state) && (way.house == null || way.house.equals(house(state))))
				.forEach(way -> best.putIfAbsent(way.to, way));
			List<String> wear = best.values().stream().flatMap(way -> way.wear.stream()).distinct().collect(Collectors.toList());
			boolean cloak = wear.stream().anyMatch(token -> token.contains("cloak"));
			topic.travel = best.values().stream().map(way -> way.to + ": " + way.how).collect(Collectors.toList());
			topic.bring = Stream.concat(topic.plainBring.stream(), best.values().stream().flatMap(way -> way.bring.stream())).distinct().collect(Collectors.toList());
			topic.wear = Stream.concat(topic.plainWear.stream().filter(token -> !cloak || !token.contains("cape")), wear.stream()).collect(Collectors.toList());
		}
	}

	/** The ways, and the switches for them */
	void show(Page page, Topic topic, PlayerState state)
	{
		List<Way> all = ways(topic);
		if (all.isEmpty())
		{
			return;
		}
		page.heading("Getting There");
		topic.travel.forEach(way -> page.text(way, Palette.TEXT));
		List<String> used = all.stream().flatMap(way -> way.means.stream()).collect(Collectors.toList());
		Page list = new Page("", null, Mark.NONE, null);
		for (Means one : means)
		{
			if (!used.contains(one.id))
			{
				continue;
			}
			boolean found = one.found(state);
			boolean on = isOn(one, state);
			list.text(one.name, on ? Palette.YELLOW : Palette.TEXT).icon(on ? "pick:on" : "pick:off").action("setup:travel=" + one.id + "=" + (on == found ? String.valueOf(!on) : ""));
			if (!found)
			{
				list.text("Needs: " + one.needs, Palette.MUTED).icon(Icons.BLANK);
			}
		}
		if (all.stream().anyMatch(way -> way.house != null))
		{
			String game = houses.get(state.house);
			list.text("Your House", Palette.ORANGE);
			List<String> places = new ArrayList<>(houses.values());
			for (String place : places)
			{
				boolean on = place.equals(house(state));
				list.text(place, on ? Palette.YELLOW : Palette.TEXT).icon(on ? "pick:on" : "pick:off").action("setup:house=" + (Objects.equals(place, game) ? "" : place));
			}
		}
		page.text("Change How You Travel", Palette.ORANGE).icon(Icons.BLANK).details(list.blocks);
	}
}
