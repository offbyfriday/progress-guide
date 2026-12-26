package com.progressguide;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;
import net.runelite.api.QuestState;

/**
 * What the guide knows about the player at one moment. Built on the client thread and not changed afterwards.
 */
class PlayerState
{
	Account account = Account.MAIN;
	/** Whether members' content is open to them */
	boolean member = true;
	Setup setup = new Setup();
	/** Where the house is, as the game counts the places. 0 without one. */
	int house;
	/** What the guide picked for this player */
	Route route = new Route();
	/** Finished diaries, as Varrock:Easy */
	final Set<String> diaries = new HashSet<>();
	/** The game's own counters that steps ask about */
	final Map<Integer, Integer> varbits = new HashMap<>();
	/** The step of the quest being followed, or null */
	QuestStepInfo questStep;
	/** What to do now for the diary that is switched on, or null */
	QuestStepInfo diaryStep;
	/** The quest open in the Questing half of the Route tab, and its guide. Null for none. */
	String openQuest;
	QuestGuide questGuide;
	/** The guide to the quest that is the plan, or null */
	QuestGuide planGuide;
	/** Whether the player has the levels and quests to start each quest */
	Map<String, Boolean> questReady = Collections.emptyMap();
	/** What to bring for the quest being followed */
	List<Loadout.Entry> questItems = Collections.emptyList();
	/** What the player is about to do, or null */
	Loadout plan;
	/** What makes sense to get ready for */
	List<Loadout> offers = Collections.emptyList();
	/** Swaps gear for the best the player owns. Null leaves every list as it was written. */
	GearPicker gear;
	/** The loadouts the player made */
	OwnLoadouts own = new OwnLoadouts();
	/** Items the player moved out of, or into, the bank cleanup */
	Set<String> cleanupPicks = Collections.emptySet();
	/** XP per hour of the skills being trained */
	final Map<String, Integer> xpHour = new HashMap<>();
	/** Farming patches with something growing or ready */
	List<Timer> patches = Collections.emptyList();
	/** Daily freebies this character has unlocked, true when today's is still there */
	final Map<String, Boolean> dailies = new LinkedHashMap<>();
	private volatile Map<String, Integer> owned;
	/** The quests that have a guide */
	Set<String> guides = Collections.emptySet();
	private static final Pattern JEWELLERY = Pattern.compile(".*(ring|necklace|amulet|bracelet|pendant|glory|brooch).*\\(\\d\\)");

	final Map<String, Integer> levels = new HashMap<>();
	final Map<String, Integer> xp = new HashMap<>();
	/** Levels gained since Monday */
	final Map<String, Integer> gained = new HashMap<>();
	/** Total level by date */
	final SortedMap<String, Integer> history = new TreeMap<>();
	final Map<String, QuestState> quests = new HashMap<>();
	Map<String, Integer> bank = Collections.emptyMap();
	Map<String, Integer> carried = Collections.emptyMap();
	final Set<Integer> combatTasks = new HashSet<>();
	final Map<String, Integer> kills = new HashMap<>();
	final Map<String, Integer> bossKills = new HashMap<>();
	/** Clue scrolls completed, by kind */
	final Map<String, Integer> clues = new HashMap<>();
	/** The collection log. Null while the game hasn't said what is in it. */
	CollectionLog log;
	int logCount;
	int logSize;
	/** How many items the player has and how many there are, for each tab of the log */
	final List<int[]> logTabs = new ArrayList<>();
	/** The newest items in the log, by id, newest first */
	final Map<Integer, String> logLatest = new LinkedHashMap<>();
	/** The checks of the diary tasks the game says are done */
	final Set<String> diaryTasks = new HashSet<>();
	/** Ids of the places unlocked, whether ticked or read from the game */
	final Set<String> places = new HashSet<>();
	/** How to sort the skill goals: gap, level or gained */
	String skillSort = "gap";
	boolean loggedIn;
	boolean bankKnown;
	int questPoints;
	int kudos;
	int combatPoints;
	int combatLevel;
	String slayerTask;
	int slayerLeft;
	int slayerSize;
	int slayerPoints;
	int slayerStreak;
	final Set<String> slayerUnlocks = new HashSet<>();
	/** When the last bird house is full, in epoch seconds, or 0 when none are out */
	long birdHousesReady;

	int totalLevel()
	{
		return levels.values().stream().mapToInt(Integer::intValue).sum();
	}

	int level(String skill)
	{
		return levels.getOrDefault(skill, 1);
	}

	QuestState quest(String name)
	{
		return quests.getOrDefault(name, QuestState.NOT_STARTED);
	}

	boolean finished(String quest)
	{
		return quest(quest) == QuestState.FINISHED;
	}

	/** The bank and what is worn and carried, added up */
	Map<String, Integer> owned()
	{
		if (owned == null)
		{
			// The sidebar can ask at the same moment as the game, so nobody gets to see half of it
			Map<String, Integer> all = new HashMap<>(bank);
			carried.forEach((item, amount) -> all.merge(item, amount, Integer::sum));
			owned = all;
		}
		return owned;
	}

	int count(String item)
	{
		return countIn(bank, item) + countIn(carried, item);
	}

	static int countIn(Map<String, Integer> items, String item)
	{
		String key = item.toLowerCase(Locale.ROOT);
		int total = items.getOrDefault(key, 0);
		if (total > 0 || !JEWELLERY.matcher(key).matches())
		{
			return total;
		}
		// A half-used ring of dueling is still a ring of dueling
		String base = key.substring(0, key.lastIndexOf('('));
		for (int charges = 1; charges <= 8; charges++)
		{
			total += items.getOrDefault(base + "(" + charges + ")", 0);
		}
		return total;
	}

	/**
	 * Adds up several items. "dose:Prayer potion" counts the doses in Prayer potion(1) to (4).
	 */
	int countAll(Iterable<String> matches)
	{
		int total = 0;
		for (String match : matches)
		{
			if (!match.startsWith("dose:"))
			{
				total += count(match);
				continue;
			}
			for (int dose = 1; dose <= 4; dose++)
			{
				total += dose * count(match.substring(5) + "(" + dose + ")");
			}
		}
		return total;
	}

	/** What a death costs where nothing says it is safe. Null when it costs no status. */
	String deathCost()
	{
		return account.deathCost();
	}
}
