package com.progressguide;

import com.progressguide.GuideData.BossGuide;
import com.progressguide.GuideData.DiaryTask;
import com.progressguide.GuideData.GearSet;
import com.progressguide.GuideData.GearSlot;
import com.progressguide.GuideData.Topic;
import com.progressguide.GearPicker.Job;
import com.progressguide.GearPicker.Pick;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.Value;

/**
 * Everything to take for one activity, and what of it is still in the bank.
 */
class Loadout
{
	private static final List<String> GENERAL = List.of("Combat gear", "A full boss setup", "Plenty of food");
	/** Any of these will do where a guide asks for the best food */
	private static final List<String> FOOD = List.of("Anglerfish", "Dark crab", "Manta ray", "Shark", "Monkfish", "Swordfish", "Lobster");
	private static final Pattern DOSES = Pattern.compile(" ?\\(\\d+\\)$");
	/** This many pieces of a set are named one by one */
	private static final int FEW = 2;

	enum Place
	{
		CARRIED, BANKED, MISSING
	}

	/** A number of one item, or of anything that does the same job */
	@Value
	static class Want
	{
		List<String> names;
		int amount;

		boolean in(Map<String, Integer> items)
		{
			return names.stream().anyMatch(name -> PlayerState.countIn(items, name) >= amount);
		}
	}

	@Value
	static class Entry
	{
		String text;
		/** Any one of these will do, and each asks for all of its items. Empty for a note. */
		List<List<Want>> options;
		/** Where this came from in a gear list, or null for anything else */
		Pick pick;

		Entry(String text, List<List<Want>> options)
		{
			this(text, options, null);
		}

		private Entry(String text, List<List<Want>> options, Pick pick)
		{
			this.text = text;
			this.options = options;
			this.pick = pick;
		}

		boolean in(Map<String, Integer> items)
		{
			return options.stream().anyMatch(option -> option.stream().allMatch(want -> want.in(items)));
		}

		String group()
		{
			return pick == null ? null : pick.getGroup();
		}

		List<String> names()
		{
			return options.stream().flatMap(List::stream).flatMap(want -> want.names.stream()).collect(Collectors.toList());
		}

		static Entry item(String text, List<String> names, int amount)
		{
			return new Entry(text, List.of(List.of(new Want(names, amount))));
		}
	}

	String title;
	String icon;
	/** What dying there means, and whether it is safe. Null when nothing is known. */
	String danger;
	boolean safe;
	final List<Entry> entries = new ArrayList<>();
	/** The trips this is made of when it takes more than one, and the one being packed for */
	List<String> parts = Collections.emptyList();
	String part;
	/** What switches this on in the planner */
	String pick;
	/** Why the guide offers this, like Your Slayer Task */
	String offer;
	/** What the other trips take, in the guide's own notation */
	private final List<String> otherTrips = new ArrayList<>();
	/** The names in here without doses, and how many entries they were taken from. The bank asks about every item it draws. */
	private final Set<String> bases = new HashSet<>();
	private int basesFrom;

	Loadout(String title, String icon)
	{
		this.title = title;
		this.icon = icon;
	}

	/** One of the guide's topics. The followed quest picks its own trips, and finished quests drop theirs. */
	static Loadout of(Topic topic, boolean slayer, String followed, String wantedPart, PlayerState state)
	{
		Loadout loadout = new Loadout(topic.title, topic.icon);
		loadout.danger = danger(topic, state);
		loadout.safe = topic.safe;

		List<String> parts = topic.bring.stream().filter(token -> token.startsWith("#")).map(token -> token.substring(1))
			.filter(part -> topic.quests.stream().noneMatch(quest -> state.finished(quest) && part.contains(quest)))
			.collect(Collectors.toList());
		if (followed != null && parts.stream().anyMatch(part -> part.contains(followed)))
		{
			parts.removeIf(part -> !part.contains(followed));
		}
		if (!parts.isEmpty())
		{
			loadout.parts = parts;
			loadout.part = parts.contains(wantedPart) ? wantedPart : parts.get(0);
		}
		String section = null;
		for (String token : tools(topic.bring, state))
		{
			section = token.startsWith("#") ? token.substring(1) : section;
			if (section == null || section.equals(loadout.part))
			{
				loadout.add(token, state);
			}
			else
			{
				loadout.otherTrips.add(token);
			}
		}
		loadout.wear(gear(topic, slayer, state), state);
		return loadout;
	}

	/** What to know before going, with what a death costs this kind of account. Picked steps have that in them already. */
	static String danger(Topic topic, PlayerState state)
	{
		return topic.id != null || topic.safe ? topic.danger : join(topic.danger, state.deathCost());
	}

	private static String join(String danger, String cost)
	{
		return danger == null ? cost : cost == null ? danger : danger + ". " + cost;
	}

	/** One diary task: its hand-picked pack when it has one, or else the items it asks for */
	static Loadout of(DiaryTask task, String icon, PlayerState state)
	{
		Loadout loadout = new Loadout(task.text, icon);
		if (task.note != null && task.note.startsWith("!"))
		{
			loadout.danger = task.note.substring(1);
		}
		else if (state.account == Account.HARDCORE && task.note != null && task.note.startsWith("\u2713"))
		{
			loadout.danger = task.note.substring(1).trim();
			loadout.safe = true;
		}
		if (!loadout.safe)
		{
			loadout.danger = join(loadout.danger, state.deathCost());
		}
		boolean own = task.bring.isEmpty() && task.wear.isEmpty() || task.kit;
		if (own)
		{
			for (String rule : task.rules)
			{
				String[] part = rule.split(":");
				switch (part[0])
				{
					case "owned":
						loadout.entries.add(Entry.item(part[3], List.of(part[1].split("/")), Integer.parseInt(part[2])));
						break;
					case "coins":
						loadout.entries.add(Entry.item(String.format("%,d coins", Integer.parseInt(part[1])), List.of("Coins"), Integer.parseInt(part[1])));
						break;
					case "ask":
						// A general pack already has gear and food in it
						if (!task.kit || !GENERAL.contains(part[1]))
						{
							loadout.entries.add(new Entry(part[1], Collections.emptyList()));
						}
						break;
				}
			}
		}
		tools(task.bring, state).forEach(token -> loadout.add(token, state));
		loadout.wear(gear(task, state), state);
		return loadout;
	}

	/** A boss, with the best of its guide's gear that the player has, and their usual gear for the rest */
	static Loadout of(BossGuide guide, String title, String icon, String wantedPart, GuideData data, PlayerState state)
	{
		Loadout loadout = new Loadout(title, icon);
		loadout.danger = guide.danger(state.account);
		loadout.safe = guide.isSafe(state.account);
		for (String token : guide.pack)
		{
			if (token.startsWith("~"))
			{
				loadout.entries.add(new Entry(token.substring(1).trim(), Collections.emptyList()));
				continue;
			}
			List<String> names = new ArrayList<>(List.of(token.split("/")));
			if (names.stream().anyMatch(FOOD::contains))
			{
				FOOD.stream().filter(food -> !names.contains(food)).forEach(names::add);
			}
			String have = PackItem.pick(names, state);
			loadout.entries.add(Entry.item(have, names, 1));
		}
		if (guide.gear.isEmpty())
		{
			return loadout;
		}
		if (guide.gear.size() > 1)
		{
			loadout.parts = guide.gear.stream().map(set -> set.name).collect(Collectors.toList());
			loadout.part = loadout.parts.contains(wantedPart) ? wantedPart : loadout.parts.get(0);
		}
		GearSet set = guide.gear.stream().filter(gear -> gear.name.equals(loadout.part)).findFirst().orElse(guide.gear.get(0));
		Map<String, String> best = new HashMap<>();
		for (GearSlot slot : set.slots)
		{
			slot.items.stream().filter(name -> state.gear == null ? state.count(name) > 0 : state.gear.isUsable(name)).findFirst()
				.ifPresent(name -> best.put(slot.slot, name));
		}
		String weapon = best.get("Weapon");
		if (weapon == null || !fires(weapon, best.getOrDefault("Ammo", "")))
		{
			// Ammunition only goes with the weapon it is for
			best.remove("Ammo");
		}
		Map<String, String> usual = data.usualGear.get(set.name.split("[ ,]")[0]);
		if (usual != null)
		{
			usual.forEach((slot, token) ->
			{
				if (best.containsKey(slot))
				{
					loadout.add(best.get(slot), state);
				}
				else if (slot.equals("Ammo") && weapon != null && set.name.startsWith("Ranged"))
				{
					loadout.entries.add(new Entry("Ammunition for the " + weapon, Collections.emptyList()));
				}
				else if (!slot.equals("Shield") || weapon == null || !data.isTwoHanded(weapon))
				{
					loadout.add(token, state);
				}
			});
			return loadout;
		}
		String style = set.name.split("[ ,]")[0].toLowerCase(Locale.ROOT);
		boolean rest = false;
		for (GearSlot slot : set.slots)
		{
			if (slot.slot.equals("Shield") && weapon != null && data.isTwoHanded(weapon))
			{
				continue;
			}
			if (best.containsKey(slot.slot))
			{
				loadout.add(best.get(slot.slot), state);
			}
			else if (slot.slot.equals("Ammo") && weapon != null && style.equals("ranged"))
			{
				loadout.entries.add(new Entry("Ammunition for the " + weapon, Collections.emptyList()));
			}
			else
			{
				rest = true;
			}
		}
		if (rest)
		{
			loadout.entries.add(new Entry(best.isEmpty() ? "Your best " + style + " gear" : "Your best " + style + " gear in the other slots", Collections.emptyList()));
		}
		return loadout;
	}

	private static boolean fires(String weapon, String ammo)
	{
		String name = weapon.toLowerCase(Locale.ROOT);
		return name.contains("crossbow") ? ammo.contains("bolt") : !name.contains("bow") || ammo.contains("arrow");
	}

	Loadout pickedBy(String pick)
	{
		this.pick = pick;
		return this;
	}

	/** What to wear for a topic, in the guide's own notation, with the player's better gear in it */
	static List<Pick> gear(Topic topic, boolean slayer, PlayerState state)
	{
		String what = topic.title + " " + topic.subtitle;
		return pick(topic.wear, state, new Job(topic.bring.stream().anyMatch(token -> token.startsWith("Prayer potion")),
			slayer, what.toLowerCase(Locale.ROOT).contains("dragons"), what));
	}

	static List<Pick> gear(DiaryTask task, PlayerState state)
	{
		return pick(task.wear, state, Job.OTHER);
	}

	private static List<Pick> pick(List<String> wear, PlayerState state, Job job)
	{
		return state.gear == null ? wear.stream().map(token -> new Pick(token, null, List.of(), null)).collect(Collectors.toList()) : state.gear.wear(wear, job);
	}

	static List<String> tools(List<String> bring, PlayerState state)
	{
		return state.gear == null ? bring : state.gear.tools(bring);
	}

	private void wear(List<Pick> picks, PlayerState state)
	{
		for (Pick pick : picks)
		{
			int before = entries.size();
			add(pick.getToken(), state);
			if (entries.size() > before)
			{
				Entry added = entries.remove(before);
				entries.add(new Entry(added.text, added.options, pick));
			}
		}
	}

	private void add(String token, PlayerState state)
	{
		String rest = token.substring(1);
		switch (token.charAt(0))
		{
			case '#':
			case '?':
				break;
			case '~':
				entries.add(new Entry(rest, Collections.emptyList()));
				break;
			case '+':
			case '-':
				entries.add(Entry.item(rest, List.of(PackItem.plain(rest)), 1));
				break;
			default:
				entries.add(Entry.item(PackItem.label(token, state), PackItem.names(token), PackItem.amount(token)));
		}
	}

	/** Adds what another source lists, leaving out what is in here already. */
	void addMissing(List<Entry> others)
	{
		for (Entry other : others)
		{
			if (other.names().stream().noneMatch(name -> contains(name) || onOtherTrip(name)))
			{
				entries.add(other);
			}
		}
	}

	private boolean onOtherTrip(String name)
	{
		return otherTrips.stream().filter(PackItem::isItem).anyMatch(token -> base(PackItem.itemName(token)).equals(base(name)));
	}

	static Place place(Entry entry, PlayerState state)
	{
		if (entry.in(state.carried))
		{
			return Place.CARRIED;
		}
		// Part may be carried already, so count both together
		return !state.bankKnown || entry.in(state.owned()) ? Place.BANKED : Place.MISSING;
	}

	List<Entry> at(Place place, PlayerState state)
	{
		return entries.stream().filter(entry -> !entry.options.isEmpty() && place(entry, state) == place).collect(Collectors.toList());
	}

	/** Lines for a small box: usual gear goes under one name, unless only a piece or two of it is left. */
	static List<String> summary(List<Entry> entries)
	{
		Map<String, Long> groups = entries.stream().filter(entry -> entry.group() != null).collect(Collectors.groupingBy(Entry::group, Collectors.counting()));
		return entries.stream().map(entry -> groups.getOrDefault(entry.group(), 0L) > FEW ? entry.group() : entry.text)
			.distinct().collect(Collectors.toList());
	}

	List<Entry> notes()
	{
		return entries.stream().filter(entry -> entry.options.isEmpty()).collect(Collectors.toList());
	}

	/** Whether an item belongs to this loadout. A potion or a ring counts with any number of doses or charges. */
	boolean contains(String name)
	{
		if (basesFrom != entries.size())
		{
			bases.clear();
			entries.forEach(entry -> entry.names().forEach(other -> bases.add(base(other))));
			basesFrom = entries.size();
		}
		return bases.contains(base(name));
	}

	private static String base(String name)
	{
		return DOSES.matcher(name.toLowerCase(Locale.ROOT)).replaceFirst("");
	}

	static boolean has(DiaryTask task)
	{
		return !task.bring.isEmpty() || !task.wear.isEmpty()
			|| task.rules.stream().map(rule -> rule.split(":")[0]).anyMatch(List.of("owned", "coins")::contains);
	}

	static boolean has(Topic topic)
	{
		return !topic.bring.isEmpty() || !topic.wear.isEmpty();
	}
}
