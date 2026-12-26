package com.progressguide;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The guide's text, read from general.json. Everything that depends on the player is worked out later.
 */
class GuideData
{
	static final String ANY_TASK = "Any Other Task";

	/** Newer weapons that the gear table doesn't have */
	private static final Set<String> TWO_HANDED = Set.of("dual macuahuitl", "noxious halberd", "soulreaper axe", "tumeken's shadow",
		"scorching bow", "venator bow", "purging staff", "twinflame staff", "burning claws");

	/** Where every item comes from */
	transient Sources sources = new Sources();
	List<Tab> tabs = Collections.emptyList();
	/** Item ids to draw, by the names used in the guide, in lower case */
	Map<String, Integer> items = Collections.emptyMap();
	/** Everything to wear that the gear table leaves out, by slot, with its number in the game */
	transient Map<String, Map<String, Integer>> wearables = Collections.emptyMap();
	/** Item ids that stand for Slayer monsters, by name in lower case without the last s */
	Map<String, Integer> monsters = Collections.emptyMap();
	List<Tier> tiers = Collections.emptyList();
	List<Master> masters = Collections.emptyList();
	List<Block> blocks = Collections.emptyList();
	List<Unlock> unlocks = Collections.emptyList();
	List<Region> diaries = Collections.emptyList();
	List<Boss> bosses = Collections.emptyList();
	List<BossGuide> bossGuides = Collections.emptyList();
	/** Big goals that aren't a boss, like Barrows gloves */
	List<BossGuide> goalGuides = Collections.emptyList();
	/** The names of the bosses and goals to work toward, in order */
	List<String> toward = Collections.emptyList();
	List<CombatTask> combatTasks = Collections.emptyList();
	List<Monster> monsterList = Collections.emptyList();
	List<Place> places = Collections.emptyList();
	Gear gear = new Gear();
	List<Junk> junk = Collections.emptyList();
	/** General sets for quests that aren't on the route, with and without fights */
	Topic questFights = new Topic();
	Topic questErrands = new Topic();
	/** What the player usually wears for each combat style, by slot */
	Map<String, Map<String, String>> usualGear = Collections.emptyMap();

	List<ClueTier> clues = Collections.emptyList();

	/** One kind of clue scroll */
	static class ClueTier
	{
		String tier;
		String steps;
		/** Clues to complete for each scroll case, which lets the player keep one more */
		List<Integer> cases = Collections.emptyList();
		String milestone;
		int milestoneAt;
		List<String> notes = Collections.emptyList();
		/** Whether digging can start a fight */
		boolean wizard;
		/** Best first */
		List<ClueMethod> methods = Collections.emptyList();
		List<ClueReward> rewards = Collections.emptyList();
	}

	/** A way to get a kind of clue */
	static class ClueMethod extends Topic
	{
		/** The topic of the Drops tab with the gear for it, or null */
		String like;
	}

	static class ClueReward
	{
		String name;
		String rate;
		String why;
	}

	/** What clues.json holds */
	private static class Clues
	{
		List<ClueTier> tiers = Collections.emptyList();
		Map<String, Integer> items = Collections.emptyMap();
	}

	/** The other ways to train what a topic trains */
	static class Choices
	{
		/** The skills or the page this is about, as Setup keeps it */
		String key;
		/** The one shown now, and the one the guide would show */
		String now;
		String usual;
		/** What to say about each way, by its title, the most fitting first */
		final Map<String, String> ways = new LinkedHashMap<>();
	}

	/** What diarysteps.json holds: steps by the check of their task, and the order and the ending of each diary */
	private static class DiarySteps
	{
		Map<String, List<String>> steps = Collections.emptyMap();
		Map<String, List<String>> order = Collections.emptyMap();
		Map<String, String> finish = Collections.emptyMap();
	}

	/** Something the bank can do without */
	static class Junk
	{
		String item;
		String group;
		String why;
		/** Only junk once this quest is finished, or null */
		String quest;
		/** Left in the bank unless the player says so */
		boolean ask;
	}

	/** The picture of the first of an entry's items that has one */
	String icon(Loadout.Entry entry)
	{
		return entry.names().stream().map(this::itemIcon).filter(icon -> !icon.equals(Icons.BLANK)).findFirst().orElse(Icons.BLANK);
	}

	/** How to get an item of the guide's lists. Null for something that isn't one. */
	HowToGet howToGet(List<String> names, int amount, PlayerState state)
	{
		return HowToGet.of(sources, names, amount, state);
	}

	/** How to get an entry of a pack list. The quest it is for may have its own way. */
	HowToGet howToGet(Loadout.Entry entry, String quest, PlayerState state)
	{
		return HowToGet.of(sources, entry.getOptions(), quest, state);
	}

	/** How to get the item a rule asks for, or null for another kind of rule and for one the player has */
	HowToGet howToGet(String rule, PlayerState state)
	{
		String[] part = rule.split(":");
		if (!List.of("coins", "item", "owned").contains(part[0]) || Requirement.check(rule, state).isMet())
		{
			return null;
		}
		return part[0].equals("coins") ? howToGet(List.of("Coins"), Integer.parseInt(part[1]), state)
			: howToGet(List.of(part[1].split("/")), Integer.parseInt(part[2]), state);
	}

	/** Leaves no hand for a shield */
	boolean isTwoHanded(String weapon)
	{
		GearItem item = gear.find(weapon);
		return item != null && item.twoHanded || TWO_HANDED.contains(weapon.toLowerCase(Locale.ROOT));
	}

	/** Null for a boss without a guide */
	List<Topic> topics(String tab)
	{
		return tabs.stream().filter(t -> t.name.equals(tab)).findFirst().map(t -> t.topics).orElse(List.of());
	}

	BossGuide bossGuide(String name)
	{
		return bossGuides.stream().filter(guide -> guide.bosses.contains(name)).findFirst().orElse(null);
	}

	static class Gear
	{
		List<GearItem> items = Collections.emptyList();
		/** The usual pieces of each style, which may give way to better ones */
		Map<String, List<String>> defaults = Collections.emptyMap();
		/** Clothes that give extra XP, by skill */
		Map<String, List<String>> outfits = Collections.emptyMap();
		/** Tools that do the same job, each better than the one before */
		List<List<String>> upgrades = Collections.emptyList();
		private Map<String, GearItem> byName;

		GearItem find(String name)
		{
			if (byName == null)
			{
				byName = items.stream().collect(Collectors.toMap(item -> item.name.toLowerCase(Locale.ROOT), item -> item));
			}
			return byName.get(name.toLowerCase(Locale.ROOT));
		}
	}

	/** Something to wear, with what it gives. Defence is the average against all five kinds of attack. */
	static class GearItem
	{
		String name;
		int id;
		String slot;
		int melee;
		int ranged;
		int magic;
		int strength;
		int rangedStrength;
		double magicDamage;
		int prayer;
		double defence;
		int speed;
		boolean twoHanded;
		Map<String, Integer> levels = Collections.emptyMap();
		String quest;
	}

	static class Tab
	{
		String name;
		String icon;
		List<Topic> topics = Collections.emptyList();
	}

	static class Topic
	{
		/** The step of the library this shows, or null */
		transient String id;
		String title;
		String icon;
		/** Heading this topic sits under in the side menu, or null */
		String group;
		String subtitle;
		List<String> body = Collections.emptyList();
		String where;
		/** The way to each place it takes you, like "Falador: cast Falador Teleport." */
		transient List<String> travel = Collections.emptyList();
		/** The pack lists without what the ways take. Null when there are no ways. */
		transient List<String> plainBring;
		transient List<String> plainWear;
		String rate;
		String danger;
		boolean safe;
		String tip;
		List<String> rules = Collections.emptyList();
		List<String> bring = Collections.emptyList();
		List<String> wear = Collections.emptyList();
		List<Task> tasks = Collections.emptyList();
		/** What finishes this topic, all of it: quest:Name, got:Item/Other item, any:Item:unlock or tell:what */
		List<String> doneWhen = Collections.emptyList();
		/** Quests to do for this topic, in order */
		List<String> quests = Collections.emptyList();
		/** Used when nothing in the game can tell */
		boolean done;
		/** Loot Tracker names whose kills belong here */
		List<String> loot = Collections.emptyList();
		/** What to do in place of this training, or null */
		transient Choices choices;
		/** The way to train this shows, when it goes by another title */
		transient String way;
	}

	static class Task
	{
		String text;
		boolean done;
		/** Combat achievement id, or -1 */
		int combatId = -1;
		List<String> rules = Collections.emptyList();
	}

	static class Region
	{
		String name;
		List<Level> levels = Collections.emptyList();
	}

	/** One diary, like Varrock Easy */
	static class Level
	{
		String tier;
		String icon;
		String reward;
		String warning;
		/** Who gives the reward once every task is done */
		transient String finish;
		List<DiaryTask> tasks = Collections.emptyList();
	}

	static class DiaryTask
	{
		String text;
		/** Starts with ! for a danger and with a check mark for something safe */
		String note;
		/** Where the game keeps it: varp:id:bit or varbit:id:lowest value that means done */
		String check;
		/** How to do it, one line for each step */
		transient List<String> steps = Collections.emptyList();
		/** Its place in a handy order for the whole diary */
		transient int order;
		List<String> rules = Collections.emptyList();
		List<String> bring = Collections.emptyList();
		List<String> wear = Collections.emptyList();
		String tip;
		/** The pack above is a general one, so the items in the rules come on top of it */
		boolean kit;
	}

	static class Boss
	{
		String name;
		/** Place in bosses.png */
		int icon;
		/** The game's own counter, or -1 */
		int varp;
	}

	/** How to beat a boss, for one or more names on the hiscores */
	static class BossGuide
	{
		List<String> bosses = Collections.emptyList();
		String danger;
		boolean safe;
		String style;
		List<String> needs = Collections.emptyList();
		List<String> levels = Collections.emptyList();
		List<GearSet> gear = Collections.emptyList();
		/** Item names, with a slash between ones that do the same job */
		List<String> pack = Collections.emptyList();
		List<String> notes = Collections.emptyList();
		/** What the first win gives, for the ones on the Work Toward list */
		String label;
		/** The lowest levels to try it with, beside the ones to get in */
		List<String> low = Collections.emptyList();
		/** Whether those come from the wiki. They are an estimate otherwise. */
		boolean sure;
		/** The least to have with you, as rules */
		List<String> have = Collections.emptyList();
		/** The way there, in order */
		List<Step> steps = Collections.emptyList();
		/** Only for goals that aren't a boss: what stands for it, and the quest it is about */
		String item;
		String quest;
		/** The page with a pack made for this boss, as Drops/Obor, or null */
		String page;

		/** The list is for someone alone. Groups lose a life in all of these, and only hardcores have a status to lose. */
		boolean isSafe(Account account)
		{
			return safe && account == Account.HARDCORE;
		}

		/** What to know before going, or null when a death costs this kind of account no status */
		String danger(Account account)
		{
			if (account.isHardcore())
			{
				return !safe || account == Account.HARDCORE ? danger.substring(1).trim() : account.deathCost();
			}
			return !danger.contains("Wilderness") ? null
				: danger.substring(1).trim().replace("Not safe, and it is", "It is").replace("Not safe, and the way", "The way");
		}
	}

	static class Step
	{
		String text;
		/** Crossed out once all of these are met. Empty when nothing can tell. */
		List<String> rules = Collections.emptyList();
	}

	/** The best gear in the game for one style, whether the player has it or not */
	static class GearSet
	{
		String name;
		List<GearSlot> slots = Collections.emptyList();
	}

	static class GearSlot
	{
		String slot;
		/** Best first */
		List<String> items = Collections.emptyList();
	}

	static class SkillGoal
	{
		String skill;
		int level;
		String why;
	}

	/** An unlock the player ticks, unless the game or the bank can tell */
	static class Place
	{
		String id;
		String place;
		String name;
		/** How to get it, or null */
		String note;
		/** Its place among the best ones to get next, or 0 */
		int rank;
		List<String> doneWhen = Collections.emptyList();
	}

	static class CombatTask
	{
		int id;
		String tier;
		String monster;
		String name;
		String text;
	}

	/** A boss or monster with combat achievements */
	static class Monster
	{
		String name;
		String icon;
		/** Starts with a check mark when a death there is safe, null when it isn't */
		String danger;
		List<String> rules = Collections.emptyList();

		boolean isSafe()
		{
			return danger != null && !isWilderness();
		}

		boolean isWilderness()
		{
			return danger != null && danger.contains("Wilderness");
		}
	}

	static class Tier
	{
		String name;
		String icon;
		int need;
		List<String> rewards = Collections.emptyList();
	}

	static class Master
	{
		String name;
		/** main (best first), tenth for the master worth a trip every 10th task */
		String role;
		String where;
		int points;
		String note;
		List<String> rules = Collections.emptyList();
	}

	static class Block
	{
		String master;
		String task;
		String why;
	}

	static class Unlock
	{
		String id;
		String name;
		String icon;
		int cost;
		String why;
		List<String> rules = Collections.emptyList();
	}

	/** The slot something is worn in, or null */
	String slot(String name)
	{
		GearItem piece = gear.find(name);
		return piece != null && OwnLoadout.SLOTS.containsKey(piece.slot) ? piece.slot
			: wearables.entrySet().stream().filter(slot -> slot.getValue().containsKey(name)).map(Map.Entry::getKey).findFirst().orElse(null);
	}

	/** The number of an item in the game, or 0 when the guide doesn't know it */
	int itemId(String name)
	{
		String icon = itemIcon(name);
		return !icon.isEmpty() ? Integer.parseInt(icon.substring(icon.indexOf(':') + 1))
			: wearables.values().stream().map(items -> items.get(name)).filter(id -> id != null).findFirst().orElse(0);
	}

	String itemIcon(String name)
	{
		String key = name.toLowerCase(Locale.ROOT);
		Integer id = items.getOrDefault(key, items.get(PackItem.plain(key)));
		GearItem piece = id == null ? gear.find(name) : null;
		if (piece != null)
		{
			return "item:" + piece.id;
		}
		return id == null ? Icons.BLANK : "item:" + id;
	}

	String monsterIcon(String name)
	{
		Integer id = monsters.get(singular(name));
		return id == null ? "skill:Slayer" : "item:" + id;
	}

	String bossIcon(String name)
	{
		return bosses.stream().filter(boss -> boss.name.equals(name)).findFirst().map(boss -> "boss:" + boss.icon).orElse(null);
	}

	/** The page for a Slayer task, or the one for tasks without a page of their own */
	Topic slayerTopic(String task)
	{
		List<Topic> topics = tabs.stream().filter(tab -> tab.name.equals("Slayer")).flatMap(tab -> tab.topics.stream()).collect(Collectors.toList());
		return topics.stream().filter(topic -> singular(topic.title).equals(singular(task))).findFirst()
			.orElseGet(() -> topics.stream().filter(topic -> topic.title.equals(ANY_TASK)).findFirst().orElse(null));
	}

	/** The page that has the best way to train a skill, for a click, or null */
	static String training(String skill, PlayerState state)
	{
		if (skill.equals("Slayer"))
		{
			return GuideWindow.TURN + "Slayer/Right Now";
		}
		return state.route.training.stream().filter(topic -> Arrays.asList(topic.subtitle.split(", | and ")).contains(skill)).findFirst()
			.map(topic -> GuideWindow.TURN + "Skilling/" + topic.title).orElse(null);
	}

	static String singular(String name)
	{
		return name.toLowerCase(Locale.ROOT).replaceAll("s$", "");
	}

	/** The picture beside a requirement, going by what kind of rule it is */
	String ruleIcon(String rule)
	{
		String[] part = rule.split(":");
		switch (part[0])
		{
			case "skill":
				return "skill:" + part[1];
			case "sum":
				return "skill:" + part[1].split("\\+")[0];
			case "combat":
				return "skill:Attack";
			case "quest":
			case "started":
			case "nq":
			case "begun":
			case "part":
			case "qp":
			case "diary":
				return "quest";
			case "coins":
				return itemIcon("Coins");
			case "item":
				return itemIcon(part[1]);
			case "owned":
				return itemIcon(part[1].split("/")[0]);
			default:
				return Icons.BLANK;
		}
	}

	static GuideData load(Gson gson) throws IOException
	{
		try (InputStream in = GuideData.class.getResourceAsStream("general.json"))
		{
			if (in == null)
			{
				throw new IOException("general.json is missing");
			}
			try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				GuideData data = gson.fromJson(reader, GuideData.class);
				data.sources = Sources.load(gson);
				data.wearables = readWearables(gson);
				Clues clues = read(gson, "clues.json", new TypeToken<Clues>()
				{
				});
				data.clues = clues.tiers;
				data.addDiarySteps(read(gson, "diarysteps.json", new TypeToken<DiarySteps>()
				{
				}));
				clues.items.forEach(data.items::putIfAbsent);
				return data;
			}
		}
	}

	private static Map<String, Map<String, Integer>> readWearables(Gson gson) throws IOException
	{
		return read(gson, "wearables.json", new TypeToken<Map<String, Map<String, Integer>>>()
		{
		});
	}

	private void addDiarySteps(DiarySteps from)
	{
		for (Region region : diaries)
		{
			for (Level level : region.levels)
			{
				String name = region.name + " " + level.tier;
				level.finish = from.finish.get(name);
				for (DiaryTask task : level.tasks)
				{
					task.steps = from.steps.getOrDefault(task.check, Collections.emptyList());
					task.order = from.order.getOrDefault(name, Collections.emptyList()).indexOf(task.check);
				}
			}
		}
	}

	private static <T> T read(Gson gson, String file, TypeToken<T> type) throws IOException
	{
		try (InputStream in = GuideData.class.getResourceAsStream(file))
		{
			if (in == null)
			{
				throw new IOException(file + " is missing");
			}
			try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				return gson.fromJson(reader, type.getType());
			}
		}
	}
}
