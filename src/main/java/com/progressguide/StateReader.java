package com.progressguide;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import com.progressguide.GuideData.Topic;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.WorldType;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;

/**
 * Reads the player from the client, and from what the Slayer, Loot Tracker and Time Tracking plugins have saved.
 * Everything here must run on the client thread.
 */
@Slf4j
class StateReader
{
	private static final String BANK_KEY = "bank";
	private static final int BIRD_HOUSE_SECONDS = 50 * 60;
	private static final int[] BIRD_HOUSES = {
		VarPlayerID.BIRDHOUSE_TRANSMIT_A, VarPlayerID.BIRDHOUSE_TRANSMIT_B,
		VarPlayerID.BIRDHOUSE_TRANSMIT_C, VarPlayerID.BIRDHOUSE_TRANSMIT_D
	};
	/** Each holds 32 combat achievements, one bit per task id */
	private static final int[] COMBAT_TASKS = {
		VarPlayerID.CA_TASK_COMPLETED_0, VarPlayerID.CA_TASK_COMPLETED_1, VarPlayerID.CA_TASK_COMPLETED_2,
		VarPlayerID.CA_TASK_COMPLETED_3, VarPlayerID.CA_TASK_COMPLETED_4, VarPlayerID.CA_TASK_COMPLETED_5,
		VarPlayerID.CA_TASK_COMPLETED_6, VarPlayerID.CA_TASK_COMPLETED_7, VarPlayerID.CA_TASK_COMPLETED_8,
		VarPlayerID.CA_TASK_COMPLETED_9, VarPlayerID.CA_TASK_COMPLETED_10, VarPlayerID.CA_TASK_COMPLETED_11,
		VarPlayerID.CA_TASK_COMPLETED_12, VarPlayerID.CA_TASK_COMPLETED_13, VarPlayerID.CA_TASK_COMPLETED_14,
		VarPlayerID.CA_TASK_COMPLETED_15, VarPlayerID.CA_TASK_COMPLETED_16, VarPlayerID.CA_TASK_COMPLETED_17,
		VarPlayerID.CA_TASK_COMPLETED_18, VarPlayerID.CA_TASK_COMPLETED_19, VarPlayerID.CA_TASK_COMPLETED_20
	};

	/** Unlock ids in general.json and where the game keeps them */
	private static final Map<String, Integer> SLAYER_UNLOCKS = Map.of(
		"slay-helm", VarbitID.SLAYER_HELM_UNLOCKED,
		"slay-ring", VarbitID.SLAYER_RING_UNLOCKED,
		"slay-broads", VarbitID.SLAYER_AMMO_UNLOCKED,
		"slay-smash", VarbitID.SLAYER_UNLOCK_GROTESQUEKILLS,
		"slay-superior", VarbitID.SLAYER_UNLOCK_SUPERIORMOBS
	);

	/** Clue scrolls completed */
	private static final Map<String, Integer> CLUES = Map.of(
		"Beginner", VarPlayerID.COMPLETED_CLUES5,
		"Easy", VarPlayerID.COMPLETED_CLUES,
		"Medium", VarPlayerID.COMPLETED_CLUES1,
		"Hard", VarPlayerID.COMPLETED_CLUES2,
		"Elite", VarPlayerID.COMPLETED_CLUES3,
		"Master", VarPlayerID.COMPLETED_CLUES4
	);

	/** Items in each tab of the collection log, in the order of the tabs, and how many there are */
	private static final int[][] LOG_TABS = {
		{VarPlayerID.COLLECTION_COUNT_BOSSES, VarPlayerID.COLLECTION_COUNT_BOSSES_MAX},
		{VarPlayerID.COLLECTION_COUNT_RAIDS, VarPlayerID.COLLECTION_COUNT_RAIDS_MAX},
		{VarPlayerID.COLLECTION_COUNT_CLUES, VarPlayerID.COLLECTION_COUNT_CLUES_MAX},
		{VarPlayerID.COLLECTION_COUNT_MINIGAMES, VarPlayerID.COLLECTION_COUNT_MINIGAMES_MAX},
		{VarPlayerID.COLLECTION_COUNT_OTHER, VarPlayerID.COLLECTION_COUNT_OTHER_MAX}
	};
	private static final int[] LOG_LATEST = {
		VarPlayerID.COLLECTION_OVERVIEW_LAST_ITEM0, VarPlayerID.COLLECTION_OVERVIEW_LAST_ITEM1, VarPlayerID.COLLECTION_OVERVIEW_LAST_ITEM2,
		VarPlayerID.COLLECTION_OVERVIEW_LAST_ITEM3, VarPlayerID.COLLECTION_OVERVIEW_LAST_ITEM4, VarPlayerID.COLLECTION_OVERVIEW_LAST_ITEM5
	};
	private static final String LOG_KEY = "log";
	private static final String HISTORY_KEY = "history";
	private static final String TICKS_KEY = "ticks";
	private static final String WEEK_KEY = "week";
	private static final String PLAN_KEY = "plan";
	private static final String GEAR_KEY = "gear";
	private static final String SETUP_KEY = "setup";
	private static final String LOADOUTS_KEY = "loadouts";
	private static final String CLEANUP_KEY = "cleanup";
	private static final String QUEST_KEY = "quest";
	private static final int QUEST_TICKS = 5;
	private static final int HAND_IN_THE_SAND_DONE = 160;

	private final Client client;
	private final ItemManager itemManager;
	private final ConfigManager configManager;
	private final Gson gson;

	/** Null until the bank has been seen on this character */
	private Map<String, Integer> bank;
	private boolean bankChanged;
	/** Null until it is needed */
	private CollectionLog collection;
	/** The game's files don't have the collection log where it used to be */
	private boolean noLog;
	private boolean logChanged;
	private final Map<String, QuestState> quests = new HashMap<>();
	private int questsReadAt;

	@Inject
	private StateReader(Client client, ItemManager itemManager, ConfigManager configManager, Gson gson)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.configManager = configManager;
		this.gson = gson;
	}

	/** The name of the character, or null while the game is still loading it */
	String character()
	{
		String name = client.getLocalPlayer() == null ? null : client.getLocalPlayer().getName();
		return name == null || name.isEmpty() ? null : name;
	}

	void loadBank()
	{
		bank = null;
		bankChanged = false;
		quests.clear();
		String json = configManager.getRSProfileConfiguration(ProgressGuideConfig.GROUP, BANK_KEY);
		if (json == null)
		{
			return;
		}
		try
		{
			bank = gson.fromJson(json, new TypeToken<Map<String, Integer>>()
			{
			}.getType());
		}
		catch (JsonSyntaxException e)
		{
			log.warn("Saved bank could not be read", e);
		}
	}

	/** The items in the collection log, as they are saved */
	private static class Found
	{
		Set<Integer> items = new HashSet<>();
	}

	/** Forgets the items of the character before, which are read again when needed */
	void loadLog()
	{
		collection = null;
		noLog = false;
		logChanged = false;
	}

	void saveLog()
	{
		if (logChanged)
		{
			Found found = new Found();
			found.items = collection.getFound();
			save(LOG_KEY, found);
			logChanged = false;
		}
	}

	/** Null when the game doesn't have it. The pages do without then. */
	private CollectionLog log()
	{
		if (collection == null && !noLog)
		{
			try
			{
				collection = CollectionLog.read(client, this::itemName);
			}
			catch (RuntimeException e)
			{
				log.warn("The collection log could not be read", e);
			}
			noLog = collection == null;
			if (collection != null)
			{
				collection.setFound(saved(LOG_KEY, new TypeToken<Found>()
				{
				}).items);
			}
		}
		return collection;
	}

	/** The player is looking at their log and the game says they have this item */
	void logSeen(int item)
	{
		// The log in a player-owned house can be somebody else's
		if (client.getVarbitValue(VarbitID.COLLECTION_POH_HOST_BOOK_OPEN) == 0 && log() != null)
		{
			logChanged |= collection.add(item);
		}
	}

	/** The game says in the chat that this item is new in the log */
	void logGained(String item)
	{
		if (log() != null)
		{
			logChanged |= collection.add(item);
		}
	}

	private void readLog(PlayerState state)
	{
		CLUES.forEach((tier, varp) -> state.clues.put(tier, client.getVarpValue(varp)));
		state.logCount = client.getVarpValue(VarPlayerID.COLLECTION_COUNT);
		state.logSize = client.getVarpValue(VarPlayerID.COLLECTION_COUNT_MAX);
		for (int[] tab : LOG_TABS)
		{
			state.logTabs.add(new int[]{client.getVarpValue(tab[0]), client.getVarpValue(tab[1])});
		}
		state.log = log();
		for (int varp : LOG_LATEST)
		{
			int item = client.getVarpValue(varp);
			if (collection != null && collection.knows(item))
			{
				state.logLatest.put(item, itemName(item));
			}
		}
	}

	void bankSeen(ItemContainer container)
	{
		Map<String, Integer> items = new HashMap<>();
		addItems(items, container);
		bank = items;
		bankChanged = true;
	}

	void saveBank()
	{
		if (bankChanged)
		{
			configManager.setRSProfileConfiguration(ProgressGuideConfig.GROUP, BANK_KEY, gson.toJson(bank));
			bankChanged = false;
		}
	}

	PlayerState read(GuideData data, StepLibrary library)
	{
		PlayerState state = new PlayerState();
		state.loggedIn = client.getGameState() == GameState.LOGGED_IN;
		if (!state.loggedIn)
		{
			return state;
		}
		for (Skill skill : Skill.values())
		{
			state.levels.put(skill.getName(), client.getRealSkillLevel(skill));
			state.xp.put(skill.getName(), client.getSkillExperience(skill));
		}
		// Each quest runs one of the game's scripts, too much for every tick at the bank
		int tick = client.getTickCount();
		if (quests.isEmpty() || tick < questsReadAt || tick - questsReadAt >= QUEST_TICKS)
		{
			questsReadAt = tick;
			for (Quest quest : Quest.values())
			{
				quests.put(quest.getName(), quest.getState(client));
			}
		}
		state.account = Account.of(client.getVarbitValue(VarbitID.IRONMAN));
		state.member = client.getWorldType().contains(WorldType.MEMBERS) || client.getVarpValue(VarPlayerID.ACCOUNT_CREDIT) > 0;
		library.steps.stream().flatMap(step -> step.doneWhen.stream()).filter(rule -> rule.startsWith("varbit:"))
			.map(rule -> Integer.parseInt(rule.split(":")[1])).forEach(id -> state.varbits.put(id, client.getVarbitValue(id)));
		state.house = client.getVarbitValue(VarbitID.POH_HOUSE_LOCATION);
		state.quests.putAll(quests);
		state.combatLevel = client.getLocalPlayer() == null ? 0 : client.getLocalPlayer().getCombatLevel();
		state.questPoints = client.getVarpValue(VarPlayerID.QP);
		state.combatPoints = client.getVarbitValue(VarbitID.CA_POINTS);
		for (int i = 0; i < COMBAT_TASKS.length; i++)
		{
			int bits = client.getVarpValue(COMBAT_TASKS[i]);
			for (int bit = 0; bit < 32; bit++)
			{
				if ((bits >>> bit & 1) == 1)
				{
					state.combatTasks.add(i * 32 + bit);
				}
			}
		}

		// An Ultimate Ironman has no bank, so what they carry is all there is
		state.bankKnown = bank != null || Account.of(client.getVarbitValue(VarbitID.IRONMAN)) == Account.ULTIMATE;
		if (bank != null)
		{
			state.bank = bank;
		}
		state.carried = new HashMap<>();
		addItems(state.carried, client.getItemContainer(InventoryID.INV));
		addItems(state.carried, client.getItemContainer(InventoryID.WORN));

		readSlayer(state);
		readKills(state, data);
		readBirdHouses(state);
		readDailies(state);
		readDiaries(state, data);
		readBosses(state, data);
		readPlaces(state, data);
		readLog(state);
		state.history.putAll(saved(HISTORY_KEY, new TypeToken<Map<String, Integer>>()
		{
		}));
		Week week = saved(WEEK_KEY, new TypeToken<Week>()
		{
		});
		week.levels.forEach((skill, level) -> state.gained.put(skill, Math.max(0, state.level(skill) - level)));
		return state;
	}

	/** Something this plugin saved for this character, or a new empty one */
	private <T> T saved(String key, TypeToken<T> type)
	{
		String json = configManager.getRSProfileConfiguration(ProgressGuideConfig.GROUP, key);
		try
		{
			T value = json == null ? null : gson.fromJson(json, type.getType());
			return value == null ? gson.fromJson("{}", type.getType()) : value;
		}
		catch (JsonSyntaxException e)
		{
			log.warn("Saved {} could not be read", key, e);
			return gson.fromJson("{}", type.getType());
		}
	}

	private void save(String key, Object value)
	{
		configManager.setRSProfileConfiguration(ProgressGuideConfig.GROUP, key, gson.toJson(value));
	}

	/** The levels at the start of the week, to show what was gained since */
	private static class Week
	{
		String monday = "";
		Map<String, Integer> levels = new HashMap<>();
	}

	/** Keeps today's total level, and the levels each week starts with. */
	void record(LocalDate today)
	{
		Map<String, Integer> levels = new HashMap<>();
		for (Skill skill : Skill.values())
		{
			// Right after logging in the levels may not be there yet
			if (client.getSkillExperience(Skill.HITPOINTS) == 0)
			{
				return;
			}
			levels.put(skill.getName(), client.getRealSkillLevel(skill));
		}
		int total = levels.values().stream().mapToInt(Integer::intValue).sum();
		Map<String, Integer> history = saved(HISTORY_KEY, new TypeToken<Map<String, Integer>>()
		{
		});
		if (history.getOrDefault(today.toString(), 0) < total)
		{
			history.put(today.toString(), total);
			save(HISTORY_KEY, history);
		}
		Week week = saved(WEEK_KEY, new TypeToken<Week>()
		{
		});
		String monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
		if (!week.monday.equals(monday))
		{
			week.monday = monday;
			week.levels = levels;
			save(WEEK_KEY, week);
		}
	}

	/** Ticks or clears one of the unlocks nothing in the game can tell */
	void toggle(String id)
	{
		Map<String, Boolean> ticks = saved(TICKS_KEY, new TypeToken<Map<String, Boolean>>()
		{
		});
		ticks.put(id, !ticks.getOrDefault(id, false));
		save(TICKS_KEY, ticks);
	}

	/** The daily freebies this character has unlocked. The same checks as RuneLite's Daily Task Indicator. */
	private void readDailies(PlayerState state)
	{
		daily(state, "Battlestaves from Zaff in Varrock", VarbitID.VARROCK_DIARY_EASY_COMPLETE, VarbitID.ZAFF_LAST_CLAIMED);
		daily(state, "Pure essence from Wizard Cromperty in Ardougne", VarbitID.ARDOUGNE_DIARY_MEDIUM_COMPLETE, VarbitID.ARDOUGNE_FREE_ESSENCE);
		daily(state, "Bowstrings from the Flax Keeper in Seers' Village", VarbitID.KANDARIN_DIARY_EASY_COMPLETE, VarbitID.SEERS_FREE_FLAX);
		daily(state, "Ogre arrows from Rantz", VarbitID.WESTERN_DIARY_EASY_COMPLETE, VarbitID.WESTERN_RANTZ_ARROWS);
		daily(state, "Dynamite from Thirus", VarbitID.KOUREND_DIARY_MEDIUM_COMPLETE, VarbitID.KOUREND_FREE_DYNAMITE);
		daily(state, "Bonemeal and slime from Robin in Port Phasmatys", VarbitID.MORYTANIA_DIARY_MEDIUM_COMPLETE, VarbitID.MORYTANIA_SLIME_CLAIMED);
		if (client.getVarbitValue(VarbitID.HANDSAND_QUEST) >= HAND_IN_THE_SAND_DONE)
		{
			state.dailies.put("Sand from Bert in Yanille", client.getVarbitValue(VarbitID.YANILLE_SAND_CLAIMED) == 0);
		}
	}

	private void daily(PlayerState state, String name, int unlocked, int claimed)
	{
		if (client.getVarbitValue(unlocked) == 1)
		{
			state.dailies.put(name, client.getVarbitValue(claimed) == 0);
		}
	}

	String itemName(int id)
	{
		return itemManager.getItemComposition(id).getMembersName();
	}

	/** The quest being followed, or null */
	String loadFollowed()
	{
		return configManager.getRSProfileConfiguration(ProgressGuideConfig.GROUP, QUEST_KEY);
	}

	void saveFollowed(String quest)
	{
		if (quest == null)
		{
			configManager.unsetRSProfileConfiguration(ProgressGuideConfig.GROUP, QUEST_KEY);
		}
		else
		{
			configManager.setRSProfileConfiguration(ProgressGuideConfig.GROUP, QUEST_KEY, quest);
		}
	}

	/** What was picked to get ready for, kept for this character */
	String loadPlan()
	{
		return configManager.getRSProfileConfiguration(ProgressGuideConfig.GROUP, PLAN_KEY);
	}

	/** The gear the player picked over the guide's, by style and slot */
	Map<String, String> loadGear()
	{
		return saved(GEAR_KEY, new TypeToken<HashMap<String, String>>()
		{
		});
	}

	void saveGear(Map<String, String> choices)
	{
		save(GEAR_KEY, choices);
	}

	OwnLoadouts loadLoadouts()
	{
		return saved(LOADOUTS_KEY, new TypeToken<OwnLoadouts>()
		{
		});
	}

	void saveLoadouts(OwnLoadouts own)
	{
		save(LOADOUTS_KEY, own);
	}

	/** What is worn now, by slot, and what is carried */
	OwnLoadout worn()
	{
		OwnLoadout now = new OwnLoadout();
		ItemContainer worn = client.getItemContainer(InventoryID.WORN);
		OwnLoadout.SLOTS.forEach((slot, place) ->
		{
			Item item = worn == null ? null : worn.getItem(place);
			if (item != null && item.getId() >= 0 && item.getQuantity() > 0)
			{
				now.gear.put(slot, new OwnLoadout.Piece(itemName(item.getId()), item.getId(), slot.equals("ammo") ? item.getQuantity() : 1));
			}
		});
		ItemContainer carried = client.getItemContainer(InventoryID.INV);
		for (Item item : carried == null ? new Item[0] : carried.getItems())
		{
			if (item.getId() >= 0 && item.getQuantity() > 0)
			{
				now.take(itemName(item.getId()), item.getId(), item.getQuantity());
			}
		}
		return now;
	}

	Setup loadSetup()
	{
		Setup setup = saved(SETUP_KEY, new TypeToken<Setup>()
		{
		});
		if (setup.skipped == null)
		{
			setup.skipped = new LinkedHashSet<>();
		}
		if (setup.training == null)
		{
			setup.training = new LinkedHashMap<>();
		}
		if (setup.travel == null)
		{
			setup.travel = new LinkedHashMap<>();
		}
		return setup;
	}

	void saveSetup(Setup setup)
	{
		save(SETUP_KEY, setup);
	}

	Set<String> loadCleanup()
	{
		return new HashSet<>(saved(CLEANUP_KEY, new TypeToken<HashMap<String, Boolean>>()
		{
		}).keySet());
	}

	/** The items the player moved out of, or into, the bank cleanup */
	void saveCleanup(Set<String> items)
	{
		save(CLEANUP_KEY, items.stream().collect(Collectors.toMap(item -> item, item -> true)));
	}

	void savePlan(String plan)
	{
		configManager.setRSProfileConfiguration(ProgressGuideConfig.GROUP, PLAN_KEY, plan);
	}

	private void readPlaces(PlayerState state, GuideData data)
	{
		Map<String, Boolean> ticks = saved(TICKS_KEY, new TypeToken<Map<String, Boolean>>()
		{
		});
		for (GuideData.Place place : data.places)
		{
			boolean owned = !place.doneWhen.isEmpty() && place.doneWhen.stream().allMatch(rule -> Requirement.isDone(rule, state));
			if (owned || state.slayerUnlocks.contains(place.id) || ticks.getOrDefault(place.id, false))
			{
				state.places.add(place.id);
			}
		}
		if (client.getVarbitValue(VarbitID.MOTHERLODE_BIGGERSACK) > 0)
		{
			state.places.add("mlm-sack");
		}
	}

	private void readDiaries(PlayerState state, GuideData data)
	{
		state.kudos = client.getVarbitValue(VarbitID.VM_KUDOS);
		for (GuideData.Region region : data.diaries)
		{
			for (GuideData.Level level : region.levels)
			{
				for (GuideData.DiaryTask task : level.tasks)
				{
					String[] part = task.check.split(":");
					int id = Integer.parseInt(part[1]);
					int want = Integer.parseInt(part[2]);
					if (part[0].equals("varp") ? (client.getVarpValue(id) >>> want & 1) == 1 : client.getVarbitValue(id) >= want)
					{
						state.diaryTasks.add(task.check);
					}
				}
				if (level.tasks.stream().allMatch(task -> state.diaryTasks.contains(task.check)))
				{
					state.diaries.add(region.name + ":" + level.tier);
				}
			}
		}
	}

	private void readBosses(PlayerState state, GuideData data)
	{
		for (GuideData.Boss boss : data.bosses)
		{
			int kills = boss.varp < 0 ? 0 : client.getVarpValue(boss.varp);
			for (String name : killCountNames(boss.name))
			{
				Integer counted = configManager.getRSProfileConfiguration("killcount", name, int.class);
				kills = Math.max(kills, counted == null ? 0 : counted);
			}
			state.bossKills.put(boss.name, kills);
		}
	}

	/** RuneLite saves kill counts under the name in the chat message, which can differ a little from the hiscores. */
	static Set<String> killCountNames(String boss)
	{
		String name = boss.toLowerCase(Locale.ROOT).replace(":", "");
		return new HashSet<>(List.of(name, name.replaceAll("^the ", ""), name.replaceAll("s$", "")));
	}

	private void addItems(Map<String, Integer> items, ItemContainer container)
	{
		if (container == null)
		{
			return;
		}
		for (Item item : container.getItems())
		{
			if (item.getId() < 0 || item.getQuantity() <= 0)
			{
				continue;
			}
			ItemComposition composition = itemManager.getItemComposition(item.getId());
			if (composition.getPlaceholderTemplateId() == -1)
			{
				items.merge(composition.getMembersName().toLowerCase(Locale.ROOT), item.getQuantity(), Integer::sum);
			}
		}
	}

	static Set<String> questNames(GuideData data)
	{
		Set<String> names = new HashSet<>();
		for (GuideData.Tab tab : data.tabs)
		{
			for (Topic topic : tab.topics)
			{
				names.addAll(topic.quests);
				topic.doneWhen.forEach(rule -> addQuests(names, rule));
				topic.rules.forEach(rule -> addQuests(names, rule));
				topic.tasks.forEach(task -> task.rules.forEach(rule -> addQuests(names, rule)));
			}
		}
		data.diaries.forEach(region -> region.levels.forEach(level -> level.tasks.forEach(task -> task.rules.forEach(rule -> addQuests(names, rule)))));
		data.monsterList.forEach(monster -> monster.rules.forEach(rule -> addQuests(names, rule)));
		data.masters.forEach(master -> master.rules.forEach(rule -> addQuests(names, rule)));
		data.gear.items.stream().filter(item -> item.quest != null).forEach(item -> names.add(item.quest));
		data.junk.stream().filter(junk -> junk.quest != null).forEach(junk -> names.add(junk.quest));
		data.places.forEach(place -> place.doneWhen.forEach(rule -> addQuests(names, rule)));
		return names;
	}

	private static void addQuests(Set<String> names, String rule)
	{
		String[] part = rule.split(":");
		if (List.of("quest", "started", "begun", "part").contains(part[0]))
		{
			names.add(part[1]);
		}
		else if (part[0].equals("nq"))
		{
			names.addAll(List.of(part[2].split("/")));
		}
	}

	private void readSlayer(PlayerState state)
	{
		String task = configManager.getRSProfileConfiguration("slayer", "taskName");
		Integer left = configManager.getRSProfileConfiguration("slayer", "amount", int.class);
		if (task != null && !task.isEmpty() && left != null)
		{
			state.slayerTask = task;
			state.slayerLeft = left;
			state.slayerSize = Math.max(left, client.getVarpValue(VarPlayerID.SLAYER_COUNT_ORIGINAL));
		}
		state.slayerPoints = client.getVarbitValue(VarbitID.SLAYER_POINTS);
		state.slayerStreak = client.getVarbitValue(VarbitID.SLAYER_TASKS_COMPLETED);
		SLAYER_UNLOCKS.forEach((id, varbit) ->
		{
			if (client.getVarbitValue(varbit) > 0)
			{
				state.slayerUnlocks.add(id);
			}
		});
	}

	private void readKills(PlayerState state, GuideData data)
	{
		for (GuideData.Tab tab : data.tabs)
		{
			for (Topic topic : tab.topics)
			{
				for (String name : topic.loot)
				{
					String json = configManager.getRSProfileConfiguration("loottracker", "drops_" + name);
					if (json == null)
					{
						continue;
					}
					try
					{
						state.kills.put(name, gson.fromJson(json, Loot.class).kills);
					}
					catch (JsonSyntaxException e)
					{
						log.debug("Loot Tracker entry {} could not be read", name, e);
					}
				}
			}
		}
	}

	private static class Loot
	{
		int kills;
	}

	private void readBirdHouses(PlayerState state)
	{
		for (int varp : BIRD_HOUSES)
		{
			String saved = configManager.getRSProfileConfiguration("timetracking", "birdhouse." + varp);
			if (saved != null)
			{
				state.birdHousesReady = Math.max(state.birdHousesReady, birdHouseReady(saved));
			}
		}
	}

	/** Saved as "state:when", where a state that divides by three is a house with seeds in it. */
	static long birdHouseReady(String saved)
	{
		String[] part = saved.split(":");
		try
		{
			int house = Integer.parseInt(part[0]);
			return part.length == 2 && house > 0 && house % 3 == 0 ? Long.parseLong(part[1]) + BIRD_HOUSE_SECONDS : 0;
		}
		catch (NumberFormatException e)
		{
			return 0;
		}
	}
}
