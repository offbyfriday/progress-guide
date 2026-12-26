package com.progressguide;

import com.progressguide.GuideData.Gear;
import com.progressguide.GuideData.GearItem;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.Value;

/**
 * Swaps the pieces of a hand-written gear list for better ones the player owns and can wear.
 * The list itself is the starting point: a piece only gives way to one that is clearly better, and a piece that is
 * there for a reason, like a mirror shield, never does.
 */
class GearPicker
{
	private static final String MELEE = "melee";
	private static final String RANGED = "ranged";
	private static final String MAGIC = "magic";
	/** Magic from a safe spot, where only accuracy counts */
	private static final String ROBES = "robes";
	private static final String SKILLING = "skilling";
	/** A list is of a style when it has this many of its usual pieces */
	private static final int ENOUGH = 3;
	/** How much better something must be to replace a piece picked by hand */
	private static final double CLEARLY = 3.5;
	private static final double CLEARLY_STRONGER = 1.05;
	/** What the black mask in a Slayer helmet is worth on a task: a sixth more accuracy and damage */
	private static final double ON_TASK = 30;
	/** Below this most spells miss */
	private static final int LOWEST_MAGIC = -15;
	private static final int OPTIONS = 5;
	/** Weapons that do nothing without charges, or only in one fight */
	private static final Pattern UNREADY = Pattern.compile("(?i)uncharged|\\(u\\)|dawnbringer|dramen|lunar");
	/** The strength of middling arrows and bolts, to compare bows with what is thrown */
	private static final int LOADED = 64 + 60;
	private static final int A_STACK = 100;
	private static final String SLAYER_HELMET = "slayer helmet";
	/** Gear against a monster's own attack that a Slayer helmet has built in */
	private static final Set<String> BUILT_IN = Set.of("nose peg", "facemask", "earmuffs", "reinforced goggles", "spiny helmet");

	/** Worn with every set, whatever the job */
	private static final Set<String> COMMON_COMBAT = Set.of("Holy blessing", "Ring of life");
	private static final Set<String> COMMON_SKILLING = Set.of("Explorer's ring 1");

	/** One line of a gear list */
	@Value
	static class Pick
	{
		String token;
		/** What a choice for this piece is saved under, or null when it can't be swapped */
		String slot;
		/** What else could go there, best first */
		List<String> options;
		/** The set this is a usual part of, like Combat Gear - Melee, or null when it is there for this job only */
		String group;
	}

	/** What the pieces are for */
	@Value
	static class Job
	{
		static final Job OTHER = new Job(false, false, false, "");

		boolean praying;
		boolean onTask;
		boolean dragons;
		/** The skills it trains */
		String skills;
	}

	@RequiredArgsConstructor
	private static class Scored
	{
		final GearItem item;
		final double score;
	}

	private final Gear gear;
	private final PlayerState state;
	private final PlayStyle style;
	private final boolean automatic;
	/** What the player picked over the guide, by style and slot */
	private final Map<String, String> choices;
	/** Everything the player has and can wear, by slot */
	private final Map<String, List<GearItem>> usable = new HashMap<>();

	GearPicker(Gear gear, PlayerState state, PlayStyle style, boolean automatic, Map<String, String> choices)
	{
		this.gear = gear;
		this.state = state;
		this.style = style;
		this.automatic = automatic && state.bankKnown;
		this.choices = choices;
		if (!state.bankKnown)
		{
			return;
		}
		state.owned().forEach((name, amount) ->
		{
			GearItem item = gear.find(name);
			if (item != null && amount > 0 && canUse(item))
			{
				usable.computeIfAbsent(item.slot, slot -> new ArrayList<>()).add(item);
			}
		});
		// The same order every time, so that equal pieces don't take turns
		usable.values().forEach(items -> items.sort(Comparator.comparing(item -> item.name)));
	}

	boolean isAutomatic()
	{
		return automatic;
	}

	PlayStyle getStyle()
	{
		return style;
	}

	String choice(String slot)
	{
		return choices.get(slot);
	}

	/** Whether the player has a piece and the levels for it. Without the picker or its stats, having it is all there is to go by. */
	boolean isUsable(String name)
	{
		return automatic && gear.find(name) != null ? usable.values().stream().flatMap(List::stream).anyMatch(item -> item.name.equalsIgnoreCase(name)) : state.count(name) > 0;
	}

	private boolean canUse(GearItem item)
	{
		return item.levels.entrySet().stream().allMatch(need -> state.level(need.getKey()) >= need.getValue())
			&& (item.quest == null || state.finished(item.quest));
	}

	List<Pick> wear(List<String> tokens, Job job)
	{
		List<Pick> picks = new ArrayList<>();
		List<String> section = new ArrayList<>();
		for (String token : tokens)
		{
			// Each heading starts another set
			if (token.startsWith("#"))
			{
				picks.addAll(set(section, job));
				section.clear();
			}
			section.add(token);
		}
		picks.addAll(set(section, job));
		return picks;
	}

	/** Swaps tools for better ones, for lists of things to bring */
	List<String> tools(List<String> tokens)
	{
		return automatic ? tokens.stream().map(this::tool).collect(Collectors.toList()) : tokens;
	}

	/** The standard set of each style, to look at and change */
	Map<String, List<Pick>> sets()
	{
		Map<String, List<Pick>> sets = new TreeMap<>(Comparator.comparingInt(List.of(MELEE, RANGED, MAGIC)::indexOf));
		for (String style : List.of(MELEE, RANGED, MAGIC))
		{
			Set<String> slots = new HashSet<>();
			// Ranged has two pairs of boots, and the first is the usual one
			List<String> usual = gear.defaults.get(style).stream().filter(name -> slots.add(gear.find(name).slot)).collect(Collectors.toList());
			sets.put(style, wear(usual, Job.OTHER));
		}
		return sets;
	}

	private static Pick asWritten(String token)
	{
		return asWritten(token, null);
	}

	private static Pick asWritten(String token, String group)
	{
		return new Pick(token, null, Collections.emptyList(), group);
	}

	private static String name(String token)
	{
		return "+-?~#".indexOf(token.charAt(0)) >= 0 ? token.substring(1) : PackItem.itemName(token);
	}

	private List<Pick> set(List<String> tokens, Job job)
	{
		String set = setOf(tokens);
		String group = set == null ? null : set.equals(SKILLING) ? "Skilling Gear" : "Combat Gear - " + (set.equals(ROBES) ? "Magic" : set.substring(0, 1).toUpperCase(Locale.ROOT) + set.substring(1));
		List<Pick> picks = new ArrayList<>();
		for (String token : tokens)
		{
			if (missing(token, set))
			{
				continue;
			}
			GearItem written = token.startsWith("?") ? null : gear.find(name(token));
			boolean usual = written != null && set != null && gear.defaults.get(set).contains(written.name);
			boolean fixed = job.dragons && written != null && written.slot.equals("shield");
			boolean common = set != null && (usual && !fixed || (set.equals(SKILLING) ? COMMON_SKILLING : COMMON_COMBAT).contains(name(token)));
			if (!automatic)
			{
				picks.add(asWritten(token, common ? group : null));
			}
			else if (BUILT_IN.contains(name(token).split(",")[0].toLowerCase(Locale.ROOT)) && slayerHelmet() != null)
			{
				picks.add(asWritten(slayerHelmet().name, group));
			}
			else if (!usual || fixed)
			{
				picks.add(asWritten(tool(token), common ? group : null));
			}
			else if (set.equals(SKILLING))
			{
				GearItem better = outfit(written.slot, job.skills);
				picks.add(asWritten(better == null || better == written ? token : better.name, group));
			}
			else
			{
				picks.add(pick(token, written, set, job, group));
			}
		}
		if (automatic && SKILLING.equals(set))
		{
			addOutfit(picks, job.skills, group);
		}
		return picks;
	}

	/** Usual pieces are only for players who have them. A ring of life is worth getting, so it stays on the list. */
	private boolean missing(String token, String set)
	{
		if (!automatic || set == null || token.startsWith("?") || state.count(name(token)) > 0)
		{
			return false;
		}
		GearItem written = gear.find(name(token));
		if (written == null || !gear.defaults.get(set).contains(written.name))
		{
			return !name(token).equals("Ring of life") && (set.equals(SKILLING) ? COMMON_SKILLING : COMMON_COMBAT).contains(name(token));
		}
		return usable.getOrDefault(written.slot, List.of()).stream().noneMatch(item -> set.equals(SKILLING) || fits(item, set));
	}

	private String setOf(List<String> tokens)
	{
		Map<String, Long> matches = new HashMap<>();
		gear.defaults.forEach((set, names) -> matches.put(set, tokens.stream().filter(token -> names.contains(name(token))).count()));
		if (matches.getOrDefault(SKILLING, 0L) > 0)
		{
			return SKILLING;
		}
		return Stream.of(MELEE, RANGED, MAGIC, ROBES).filter(set -> matches.getOrDefault(set, 0L) >= ENOUGH)
			.max(Comparator.comparing(matches::get)).orElse(null);
	}

	private Pick pick(String token, GearItem written, String set, Job job, String group)
	{
		String slot = set + "/" + written.slot;
		if (written.slot.equals("cape") && set.equals(RANGED))
		{
			// Picking up arrows is worth more than any bonus
			return asWritten(tool(token), group);
		}
		List<Scored> scored = usable.getOrDefault(written.slot, List.of()).stream()
			.filter(item -> fits(item, set)).map(item -> new Scored(item, score(item, set, job)))
			.sorted(Comparator.comparingDouble((Scored s) -> s.score).reversed()).collect(Collectors.toList());
		boolean owned = state.count(written.name) > 0;
		GearItem best = written;
		if (!scored.isEmpty())
		{
			double own = score(written, set, job);
			double clearly = written.slot.equals("weapon") ? own * CLEARLY_STRONGER : own + CLEARLY;
			if (!owned || scored.get(0).score > clearly)
			{
				best = scored.get(0).item;
			}
		}
		List<String> options = Stream.concat(Stream.of(best), Stream.concat(owned ? Stream.of(written) : Stream.empty(),
			scored.stream().filter(s -> s.score > 0).map(s -> s.item))).map(item -> item.name).distinct().limit(OPTIONS).collect(Collectors.toList());
		String choice = choices.get(slot);
		if (choice != null && scored.stream().anyMatch(s -> s.item.name.equals(choice)))
		{
			if (!options.contains(choice))
			{
				options.add(choice);
			}
			best = gear.find(choice);
		}
		return new Pick(best == written ? token : best.name, slot, options.size() > 1 ? options : Collections.emptyList(), group);
	}

	/** The player's best gear of a style, weapon first, for guides that ask for combat gear and don't say which. Empty when that can't be told. */
	List<Pick> combat(String set, Job job)
	{
		if (!automatic)
		{
			return Collections.emptyList();
		}
		List<Pick> picks = set.equals(MELEE) ? new ArrayList<>() : weapon(set);
		boolean twoHanded = !picks.isEmpty() && gear.find(name(picks.get(0).token)).twoHanded;
		Set<String> slots = new HashSet<>();
		List<String> usual = gear.defaults.get(set).stream().filter(name -> slots.add(gear.find(name).slot))
			.filter(name -> !twoHanded || !gear.find(name).slot.equals("shield")).collect(Collectors.toList());
		wear(usual, job).stream().filter(pick ->
		{
			GearItem item = gear.find(name(pick.token));
			return item != null && state.count(item.name) > 0 && score(item, set, job) > 0;
		}).forEach(picks::add);
		return picks;
	}

	/** The player's best ranged weapon with ammunition for it, or their best staff */
	List<Pick> weapon(String set)
	{
		List<Pick> picks = new ArrayList<>();
		String group = "Combat Gear - " + set.substring(0, 1).toUpperCase(Locale.ROOT) + set.substring(1);
		usable.getOrDefault("weapon", List.of()).stream().filter(item -> !UNREADY.matcher(item.name).find())
			.filter(item -> set.equals(MAGIC) ? item.magic > 0 : item.ranged > 0 && (loads(item) || isThrown(item)))
			.max(Comparator.comparingDouble(item -> set.equals(MAGIC) ? item.magic + item.magicDamage * 5 : (item.ranged + 64.0) * (loads(item) ? LOADED : item.rangedStrength + 64) / Math.max(1, item.speed)))
			.ifPresent(item ->
			{
				picks.add(asWritten(item.name, group));
				List<String> ammunition = set.equals(MAGIC) ? null : Remark.ammunition(item.name, state);
				if (ammunition != null)
				{
					picks.add(asWritten(String.join("/", ammunition), group));
				}
			});
		return picks;
	}

	private boolean loads(GearItem weapon)
	{
		List<String> ammunition = Remark.ammunition(weapon.name, state);
		return ammunition == null ? weapon.name.matches("(?i)crystal bow.*|bow of faerdhinen.*|toxic blowpipe.*") : !ammunition.isEmpty();
	}

	/** Knives, darts and axes, when there are enough of them */
	private boolean isThrown(GearItem weapon)
	{
		return weapon.name.matches("(?i).*(knife|dart|thrownaxe)") && state.count(weapon.name) >= A_STACK;
	}

	/** Everything the player can put in a slot, the best first for the style of what goes with it */
	List<GearItem> wearable(String slot, List<String> with)
	{
		String set = setOf(with);
		List<String> styles = set != null && !set.equals(SKILLING) ? List.of(set.equals(ROBES) ? MAGIC : set) : List.of(MELEE, RANGED, MAGIC);
		return usable.getOrDefault(slot, List.of()).stream()
			.sorted(Comparator.comparingDouble((GearItem item) -> -styles.stream().mapToDouble(style -> worth(item, style)).max().orElse(0)))
			.collect(Collectors.toList());
	}

	private double worth(GearItem item, String set)
	{
		if (!item.slot.equals("weapon"))
		{
			return score(item, set, Job.OTHER);
		}
		return set.equals(RANGED) ? item.ranged : set.equals(MAGIC) ? item.magic : item.speed == 0 ? 0 : score(item, set, Job.OTHER) / 100;
	}

	/** The usual pieces of a style that the player has */
	List<GearItem> usual(String set)
	{
		return Stream.concat(sets().getOrDefault(set, List.of()).stream(), set.equals(SKILLING) ? wear(gear.defaults.get(SKILLING), Job.OTHER).stream() : Stream.empty())
			.map(pick -> gear.find(name(pick.token))).filter(item -> item != null && state.count(item.name) > 0).collect(Collectors.toList());
	}

	private static boolean fits(GearItem item, String set)
	{
		boolean armour = item.slot.equals("body") || item.slot.equals("legs");
		switch (set)
		{
			case RANGED:
				return item.ranged >= 0;
			case MAGIC:
			case ROBES:
				return item.magic >= (armour ? LOWEST_MAGIC : 0);
			default:
				// A two-handed weapon would take the shield's place
				return !item.slot.equals("weapon") || !item.twoHanded && item.speed > 0;
		}
	}

	/** How good something is for a style, in points of defence */
	private double score(GearItem item, String set, Job job)
	{
		if (item.slot.equals("weapon"))
		{
			return (item.melee + 64.0) * (item.strength + 64) / item.speed;
		}
		double defence = item.defence * style.defence;
		double shared = defence + item.prayer * (job.praying ? 3 : 1.5);
		switch (set)
		{
			case RANGED:
				return shared + item.ranged * 2 + item.rangedStrength * 3;
			case MAGIC:
				return defence + item.prayer + item.magic * 0.6 + item.magicDamage * 5;
			case ROBES:
				return item.defence * 0.1 + item.magic * 3 + item.magicDamage * 5;
			default:
				String name = item.name.toLowerCase(Locale.ROOT);
				boolean boosted = job.onTask && (name.contains(SLAYER_HELMET) || name.startsWith("black mask ("));
				return shared + item.strength * 5 + item.melee * 0.5 + (boosted ? ON_TASK : 0);
		}
	}

	private GearItem slayerHelmet()
	{
		return usable.getOrDefault("head", List.of()).stream().filter(item -> item.name.toLowerCase(Locale.ROOT).contains(SLAYER_HELMET))
			.max(Comparator.comparingDouble(item -> item.defence)).orElse(null);
	}

	/** The best tool that does the same job, or the one asked for */
	private String tool(String token)
	{
		String name = name(token);
		boolean owned = state.count(name) > 0;
		for (List<String> line : gear.upgrades)
		{
			// Without the one asked for, a simpler one still does the job
			for (int i = line.size() - 1; line.contains(name) && i >= 0 && (i > line.indexOf(name) || !owned); i--)
			{
				GearItem better = gear.find(line.get(i));
				if (usable.getOrDefault(better.slot, List.of()).contains(better))
				{
					return better.name;
				}
			}
		}
		return token;
	}

	/** The piece that gives extra XP in a skill, or else the graceful one. Null when the player has neither. */
	private GearItem outfit(String slot, String skills)
	{
		return Stream.concat(gear.outfits.entrySet().stream().filter(outfit -> skills.contains(outfit.getKey())).flatMap(outfit -> outfit.getValue().stream()),
			gear.defaults.get(SKILLING).stream()).map(gear::find)
			.filter(item -> item.slot.equals(slot) && usable.getOrDefault(slot, List.of()).contains(item)).findFirst().orElse(null);
	}

	private void addOutfit(List<Pick> picks, String skills, String group)
	{
		Set<String> taken = picks.stream().map(pick -> gear.find(name(pick.token))).filter(item -> item != null).map(item -> item.slot).collect(Collectors.toSet());
		for (String slot : List.of("body", "legs", "feet"))
		{
			GearItem piece = taken.contains(slot) ? null : outfit(slot, skills);
			if (piece != null)
			{
				picks.add(asWritten(piece.name, group));
			}
		}
	}
}
