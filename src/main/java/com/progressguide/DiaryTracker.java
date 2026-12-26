package com.progressguide;

import com.progressguide.GuideData.DiaryTask;
import com.progressguide.GuideData.Level;
import com.progressguide.GuideData.Region;
import com.progressguide.GuideData.Topic;
import com.progressguide.QuestStepInfo.Held;
import com.progressguide.QuestStepInfo.Need;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * Leads through a diary the way a quest is followed: the task to do now with its steps, and what comes after it.
 */
@RequiredArgsConstructor
class DiaryTracker
{
	/** What a diary is called on the route and while it is followed */
	private static final String DIARY = " Diary";
	private static final String STEP = "diary:";
	/** What a task takes along, unlike the levels and quests, which can't be fetched from the bank */
	private static final List<String> THINGS = List.of("owned", "coins", "ask", "item");
	static final int AHEAD = 3;

	private final GuideData data;

	static String title(String name)
	{
		return name + DIARY;
	}

	private Level level(String name)
	{
		for (Region region : data.diaries)
		{
			for (Level level : region.levels)
			{
				if (name.equals(region.name + " " + level.tier))
				{
					return level;
				}
			}
		}
		return null;
	}

	/** The diary that something switched on belongs to, like Varrock Easy, or null */
	String diary(String pick)
	{
		if (pick == null)
		{
			return null;
		}
		String route = Planner.TOPIC + "Route/";
		String name = pick.startsWith(Planner.DIARY) ? pick.substring(Planner.DIARY.length())
			: pick.startsWith(Planner.TASK) ? pick.substring(Planner.TASK.length(), pick.indexOf('/'))
			: pick.startsWith(route) && pick.endsWith(DIARY) ? pick.substring(route.length(), pick.length() - DIARY.length()) : null;
		return name == null || level(name) == null ? null : name;
	}

	private static DiaryTask task(String pick, Level level)
	{
		int number = pick.startsWith(Planner.TASK) ? Integer.parseInt(pick.substring(pick.indexOf('/') + 1)) : -1;
		return number >= 0 && number < level.tasks.size() ? level.tasks.get(number) : null;
	}

	private static List<Requirement> lacking(DiaryTask task, boolean things, PlayerState state)
	{
		return task.rules.stream().filter(rule -> THINGS.contains(rule.split(":")[0]) == things)
			.map(rule -> Requirement.check(rule, state)).filter(need -> !need.isMet()).collect(Collectors.toList());
	}

	/** The unfinished tasks the player has the levels and quests for. The ones they have everything for come first, and dangerous ones last. */
	private List<DiaryTask> ready(Level level, PlayerState state)
	{
		return level.tasks.stream().filter(task -> !DiaryPages.isDone(task, state) && lacking(task, false, state).isEmpty())
			.sorted(Comparator.comparing(DiaryTracker::isDangerous).thenComparing((DiaryTask task) -> task.rules.stream()
				.anyMatch(rule -> Requirement.check(rule, state).getStatus() == Requirement.Status.UNMET))
				.thenComparingInt(task -> task.order)).collect(Collectors.toList());
	}

	private static boolean isDangerous(DiaryTask task)
	{
		return task.note != null && task.note.startsWith("!");
	}

	/** What to do now for the diary that is switched on. Null when that isn't one. */
	QuestStepInfo step(String pick, PlayerState state)
	{
		String name = diary(pick);
		if (name == null)
		{
			return null;
		}
		Level level = level(name);
		int done = (int) level.tasks.stream().filter(task -> DiaryPages.isDone(task, state)).count();
		String part = done + " of " + level.tasks.size() + " tasks done";
		List<DiaryTask> open = ready(level, state);
		DiaryTask picked = task(pick, level);
		DiaryTask now = picked != null && !DiaryPages.isDone(picked, state) ? picked : open.isEmpty() ? null : open.get(0);
		List<String> steps = new ArrayList<>();
		List<Need> needs = new ArrayList<>();
		if (now != null)
		{
			steps.add(now.text);
			// Many steps only say the task again
			now.steps.stream().filter(step -> !plain(step).equals(plain(now.text))).forEach(steps::add);
			if (now.tip != null)
			{
				steps.add(now.tip);
			}
			if (isDangerous(now))
			{
				steps.add(now.note.substring(1).trim());
			}
			for (String rule : now.rules)
			{
				Requirement need = Requirement.check(rule, state);
				needs.add(new Need(need.getText(), need.isMet() ? Held.YES : need.getStatus() == Requirement.Status.UNMET ? Held.NO : Held.UNKNOWN));
			}
		}
		else if (done == level.tasks.size())
		{
			steps.add(level.finish);
		}
		else
		{
			steps.add("The tasks that are left need more levels or quests.");
			level.tasks.stream().filter(task -> !DiaryPages.isDone(task, state)).flatMap(task -> lacking(task, false, state).stream()).map(Requirement::getText).distinct()
				.forEach(text -> needs.add(new Need(text, Held.NO)));
		}
		return info(title(name), part, steps, needs, open.stream().filter(task -> task != now).map(task -> task.text).limit(AHEAD).collect(Collectors.toList()));
	}

	private static String plain(String text)
	{
		return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
	}

	/** The diary as something to get ready for. Null when it has no tasks left. */
	Topic topic(String name, PlayerState state)
	{
		Level level = level(name);
		if (level == null || level.tasks.stream().allMatch(task -> DiaryPages.isDone(task, state)))
		{
			return null;
		}
		Topic topic = new Topic();
		topic.title = title(name);
		topic.subtitle = "";
		topic.icon = level.icon;
		topic.danger = level.warning;
		pack(topic, level, state);
		return topic;
	}

	/** Leaves only what the unfinished tasks take in the packs of the diaries on the route */
	List<Topic> route(List<Topic> steps, PlayerState state)
	{
		for (Topic step : steps)
		{
			Level level = step.id == null || !step.id.startsWith(STEP) || !step.title.endsWith(DIARY) ? null : level(step.title.substring(0, step.title.length() - DIARY.length()));
			if (level != null)
			{
				pack(step, level, state);
			}
		}
		return steps;
	}

	private void pack(Topic topic, Level level, PlayerState state)
	{
		List<DiaryTask> open = ready(level, state);
		// Before anything can be done, everything that is left shows what to collect
		List<DiaryTask> tasks = open.isEmpty() ? level.tasks.stream().filter(task -> !DiaryPages.isDone(task, state)).collect(Collectors.toList()) : open;
		int coins = 0;
		Map<String, String> tokens = new LinkedHashMap<>();
		for (DiaryTask task : tasks)
		{
			boolean own = task.kit || task.bring.isEmpty() && task.wear.isEmpty();
			for (String rule : own ? task.rules : List.<String>of())
			{
				String[] part = rule.split(":");
				if (part[0].equals("owned"))
				{
					String label = part[3].replaceFirst("^[\\d,]+ ", "").replaceFirst(" x[\\d,]+$", "");
					keepMost(tokens, part[1], Integer.parseInt(part[2]), label);
				}
				else if (part[0].equals("coins"))
				{
					coins += Integer.parseInt(part[1]);
				}
				else if (part[0].equals("ask"))
				{
					tokens.putIfAbsent(part[1], "~" + part[1]);
				}
			}
			for (String token : task.bring)
			{
				String item = token.split("[*=]")[0];
				if (item.equals("Coins"))
				{
					coins += amount(token);
				}
				else if (!task.kit && !token.startsWith("#") && (!tokens.containsKey(item) || amount(tokens.get(item)) < amount(token)))
				{
					tokens.put(item, token);
				}
			}
		}
		if (coins > 0)
		{
			tokens.put("Coins", "Coins*" + coins + "=coins");
		}
		if (tokens.keySet().stream().noneMatch(item -> item.toLowerCase(Locale.ROOT).contains("food")))
		{
			tokens.put("Some food", "~Some food");
		}
		topic.bring = new ArrayList<>(tokens.values());
		topic.wear = tasks.stream().filter(task -> !task.kit && !task.wear.isEmpty()).findFirst().map(task -> task.wear).orElse(List.of());
	}

	private static void keepMost(Map<String, String> tokens, String names, int amount, String label)
	{
		if (!tokens.containsKey(names) || amount(tokens.get(names)) < amount)
		{
			tokens.put(names, names + "*" + amount + "=" + label);
		}
	}

	/** How many a line of a pack list asks for */
	private static int amount(String token)
	{
		String item = token.split("=")[0];
		int star = item.lastIndexOf('*');
		return star < 0 ? 1 : Integer.parseInt(item.substring(star + 1));
	}

	/** The task to do now and the ones after it, on a page */
	void show(Page page, QuestStepInfo step)
	{
		page.heading("Do This Now");
		step.getSteps().forEach(line -> page.text(line, Palette.YELLOW));
		List<Need> missing = step.getNeeds().stream().filter(need -> need.getHeld() != Held.YES).collect(Collectors.toList());
		if (!missing.isEmpty())
		{
			page.heading("Needed for This Step");
			missing.forEach(need -> page.text(need.getText(), need.getHeld() == Held.NO ? Palette.RED : Palette.TEXT));
		}
		if (!step.getNext().isEmpty())
		{
			page.heading("Coming Up");
			step.getNext().forEach(line -> page.text(line, Palette.MUTED));
		}
	}

	private static QuestStepInfo info(String title, String part, List<String> steps, List<Need> needs, List<String> next)
	{
		return new QuestStepInfo(title, part, steps, List.of(), needs, next);
	}
}
