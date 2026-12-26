package com.progressguide;

import com.progressguide.GuideData.DiaryTask;
import com.progressguide.GuideData.Level;
import com.progressguide.GuideData.Region;
import com.progressguide.GuideData.Topic;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Knows what the player is about to do: what they switched on in the guide, or a quest or Slayer task they just got.
 * What they switched on by hand stays until they switch it off or finish it.
 */
class Planner
{
	static final String OFF = "off";
	static final String QUEST = "quest";
	static final String SLAYER = "slayer";
	/** A quest that isn't followed, by its name in the game */
	static final String LATER = "later:";
	static final String BOSS = "boss:";
	/** One of the player's own loadouts, by its number */
	static final String OWN = "own:";
	static final String TOPIC = "topic:";
	static final String TASK = "task:";
	/** A whole diary, by its name, like Varrock Easy */
	static final String DIARY = "diary:";

	private final GuideData data;
	private final DiaryTracker diaries;
	private String pick = OFF;
	private boolean byHand;
	private boolean finished;
	/** Switched off last, to offer it again */
	private String last = OFF;
	private String part;
	/** The newest quest and Slayer task seen, so that logging in again doesn't make them look new */
	private String quest = "";
	private String task = "";
	private int left = -1;

	Planner(GuideData data)
	{
		this.data = data;
		diaries = new DiaryTracker(data);
	}

	static String key(String tab, Topic topic)
	{
		return TOPIC + tab + "/" + topic.title;
	}

	static String key(String diary, int task)
	{
		return TASK + diary + "/" + task;
	}

	/** Goes back to how this character left it. Older versions saved only the pick, or "auto". */
	void load(String saved)
	{
		String[] lines = (saved == null ? OFF : saved).split("\n", -1);
		boolean full = lines.length == 4;
		pick = lines[0].equals("auto") ? OFF : lines[0];
		byHand = full ? Boolean.parseBoolean(lines[1]) : pick.startsWith(TOPIC) || pick.startsWith(TASK);
		quest = full ? lines[2] : "";
		task = full ? lines[3] : "";
		last = OFF;
		part = null;
		left = -1;
	}

	String save()
	{
		return String.join("\n", pick, String.valueOf(byHand), quest, task);
	}

	/** A switch in the guide. Off is a choice too. */
	void choose(String key)
	{
		if (key.equals(OFF))
		{
			last = pick;
		}
		turnTo(key, true);
	}

	/** The page this was switched on from shows another way to train now, so that one is on instead */
	void swap(String before, String now)
	{
		if (pick.equals(before))
		{
			turnTo(now, true);
		}
	}

	/** The quest was let go of by hand, so nothing is left to get ready for and picking it again counts as new */
	void stopQuest()
	{
		quest = "";
		if (pick.equals(QUEST))
		{
			turnTo(OFF, true);
		}
	}

	private void turnTo(String key, boolean byHand)
	{
		pick = key;
		this.byHand = byHand;
		part = null;
	}

	void choosePart(String part)
	{
		this.part = part;
	}

	/** A new quest or Slayer task switches itself on, unless something switched on by hand is still going. */
	void observe(PlayerState state)
	{
		String nowQuest = state.questStep == null ? null : state.questStep.getQuest();
		String nowTask = state.slayerLeft > 0 ? state.slayerTask : null;
		if (pick.startsWith(TASK) && guide(pick, state) == null && diaries.diary(pick) != null)
		{
			// One task is done, so the rest of the diary comes next
			turnTo(DIARY + diaries.diary(pick), true);
		}
		boolean free = pick.equals(OFF) || !byHand || current(state) == null;
		if (nowTask != null)
		{
			boolean again = left >= 0 && state.slayerLeft > left;
			if (free && (again || !nowTask.equals(task)) && slayer(state) != null)
			{
				turnTo(SLAYER, false);
			}
			task = nowTask;
			left = state.slayerLeft;
		}
		if (nowQuest != null)
		{
			if (free && !nowQuest.equals(quest))
			{
				turnTo(QUEST, false);
			}
			quest = nowQuest;
		}
	}

	String pick()
	{
		return pick;
	}

	/** Whether something is switched on that has nothing left to do */
	boolean isFinished()
	{
		return finished;
	}

	/** Null when nothing is switched on, or when it is finished */
	Loadout current(PlayerState state)
	{
		Loadout now = find(pick, state);
		finished = now == null && !pick.equals(OFF);
		return now;
	}

	/** What makes sense to switch on: the quest, the Slayer task, the next step of the route and the last thing switched off */
	List<Loadout> offers(PlayerState state)
	{
		Map<String, Loadout> offers = new LinkedHashMap<>();
		Loadout next = GuideContent.topics(data, "Route", state).stream()
			.filter(topic -> !GuideContent.isDone(topic, state) && Loadout.has(topic)).findFirst()
			.map(topic -> find(key("Route", topic), state)).orElse(null);
		offer(offers, "Your Quest", quest(state));
		offer(offers, "Your Slayer Task", slayer(state));
		offer(offers, "Next on Your Route", next);
		offer(offers, "Last Time", find(last, state));
		return new ArrayList<>(offers.values());
	}

	private static void offer(Map<String, Loadout> offers, String why, Loadout loadout)
	{
		if (loadout != null && offers.putIfAbsent(loadout.title, loadout) == null)
		{
			loadout.offer = why;
		}
	}

	/** What a key stands for, with the player's own loadout in it when they gave it one */
	private Loadout find(String key, PlayerState state)
	{
		if (key.startsWith(OWN))
		{
			OwnLoadout own = state.own.find(key.substring(OWN.length()));
			return own == null ? null : own.pack(state).pickedBy(key);
		}
		return state.own.apply(guide(key, state), data, state);
	}

	/** What the guide itself says to take */
	Loadout guide(String key, PlayerState state)
	{
		if (key.equals(QUEST))
		{
			return quest(state);
		}
		if (key.equals(SLAYER))
		{
			return slayer(state);
		}
		int slash = key.indexOf('/');
		if (key.startsWith(TOPIC))
		{
			Topic found = topics(key.substring(TOPIC.length(), slash), state).stream()
				.filter(topic -> topic.title.equals(key.substring(slash + 1)) && !GuideContent.isDone(topic, state)).findFirst().orElse(null);
			if (found == null)
			{
				return null;
			}
			// With the live quest comes what it asks for
			return state.questStep != null && GuideContent.covers(found, state.questStep) ? quest(state)
				: Loadout.of(found, key.startsWith(TOPIC + "Slayer/"), null, part, state).pickedBy(key);
		}
		if (key.startsWith(BOSS))
		{
			String name = key.substring(BOSS.length());
			GuideData.BossGuide guide = data.bossGuide(name);
			if (guide == null)
			{
				return null;
			}
			return guide.page != null ? guide(TOPIC + guide.page, state)
				: Loadout.of(guide, name, data.bossIcon(name), part, data, state).pickedBy(key);
		}
		if (key.startsWith(LATER))
		{
			String quest = key.substring(LATER.length());
			return state.finished(quest) ? null
				: state.questStep != null && quest.equals(state.questStep.getQuest()) ? quest(state)
				: quest(quest, state).pickedBy(key);
		}
		if (key.startsWith(DIARY))
		{
			Topic diary = diaries.topic(key.substring(DIARY.length()), state);
			if (diary == null)
			{
				return null;
			}
			Loadout loadout = Loadout.of(diary, false, null, part, state).pickedBy(key);
			loadout.strict = true;
			return loadout;
		}
		if (key.startsWith(TASK))
		{
			Loadout found = diaryTask(key.substring(TASK.length(), slash), Integer.parseInt(key.substring(slash + 1)), state);
			return found == null ? null : found.pickedBy(key);
		}
		return null;
	}

	private List<Topic> topics(String tab, PlayerState state)
	{
		return topics(data, tab, state);
	}

	static List<Topic> topics(GuideData data, String tab, PlayerState state)
	{
		return tab.equals("Skilling") ? state.route.packed : tab.equals(QuestPages.TAB) ? state.route.quests : GuideContent.topics(data, tab, state);
	}

	private Loadout diaryTask(String diary, int number, PlayerState state)
	{
		for (Region region : data.diaries)
		{
			for (Level level : region.levels)
			{
				if (diary.equals(region.name + " " + level.tier) && number < level.tasks.size())
				{
					DiaryTask found = level.tasks.get(number);
					return DiaryPages.isDone(found, state) ? null : Loadout.of(found, level.icon, state);
				}
			}
		}
		return null;
	}

	/** The guide's own loadout when the quest is on the route, and always what the quest itself asks for */
	private Loadout quest(PlayerState state)
	{
		if (state.questStep == null)
		{
			return null;
		}
		return quest(state.questStep.getQuest(), state).pickedBy(QUEST);
	}

	/** The quest that is switched on, by its name in the game, or null */
	String planned(PlayerState state)
	{
		if (pick.startsWith(LATER))
		{
			return pick.substring(LATER.length());
		}
		return !pick.equals(QUEST) || state.questStep == null ? null : state.questStep.getQuest();
	}

	private Loadout quest(String name, PlayerState state)
	{
		Topic route = Stream.concat(topics("Route", state).stream(), state.route.quests.stream())
			.filter(topic -> !GuideContent.isDone(topic, state) && topic.quests.stream().anyMatch(quest -> quest.equals(name)))
			.findFirst().orElse(null);
		QuestGuide guide = state.planGuide != null && state.planGuide.getQuest().equals(name) ? state.planGuide : null;
		List<Loadout.Entry> items = new ArrayList<>(state.questStep != null && state.questStep.getQuest().equals(name) ? state.questItems : List.of());
		if (guide != null)
		{
			items.addAll(guide.getItems());
			items.addAll(guide.getUsefulItems());
		}
		if (route != null)
		{
			Loadout loadout = Loadout.of(route, false, name, part, state);
			loadout.danger = loadout.danger == null ? state.deathCost() : loadout.danger;
			loadout.addMissing(items, state);
			return loadout;
		}
		Loadout loadout = new Loadout(name, "quest");
		loadout.strict = true;
		loadout.danger = state.deathCost();
		loadout.addMissing(items, state);
		loadout.addMissing(Loadout.of(guide != null && !guide.getFights().isEmpty() ? data.questFights : data.questErrands, false, null, null, state).entries, state);
		return loadout;
	}

	private Loadout slayer(PlayerState state)
	{
		if (state.slayerTask == null || state.slayerLeft <= 0)
		{
			return null;
		}
		Topic topic = data.slayerTopic(state.slayerTask);
		if (topic == null || !Loadout.has(topic))
		{
			return null;
		}
		Loadout loadout = Loadout.of(topic, true, null, part, state).pickedBy(SLAYER);
		if (topic.title.equals(GuideData.ANY_TASK))
		{
			loadout.title = state.slayerTask;
			loadout.icon = data.monsterIcon(state.slayerTask);
		}
		return loadout;
	}
}
