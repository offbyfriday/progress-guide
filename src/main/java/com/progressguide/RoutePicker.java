package com.progressguide;

import com.progressguide.GuideData.Choices;
import com.progressguide.GuideData.SkillGoal;
import com.progressguide.GuideData.Topic;
import com.progressguide.StepLibrary.Goal;
import com.progressguide.StepLibrary.Method;
import com.progressguide.StepLibrary.Session;
import com.progressguide.StepLibrary.Step;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Experience;
import net.runelite.api.QuestState;

/**
 * Picks the next steps for one player. It starts at what the goal takes, adds everything those steps need first, and
 * then plays the route through on paper: do the best step that is ready, add its XP, and train when nothing is ready.
 */
class RoutePicker
{
	static final int SHOWN = 10;
	private static final int QUICK_JOB = 2;
	/** No fight needs more than this, by the guide's rule of thumb */
	private static final int MOST_COMBAT = 100;
	/** Below this a fight is no reason to wait */
	private static final int EASY_FIGHT = 20;
	private static final int MAX = Experience.MAX_REAL_LEVEL;
	private static final List<String> MELEE = List.of("Attack", "Strength", "Defence");
	/** XP an hour around level 70, in thousands. Only used to compare one way with another. */
	private static final Map<String, Integer> PACE = new HashMap<>();
	private static final int USUAL_PACE = 40;

	static
	{
		PACE.put("Cooking", 100);
		PACE.put("Firemaking", 120);
		PACE.put("Fletching", 80);
		PACE.put("Crafting", 60);
		PACE.put("Construction", 60);
		PACE.put("Thieving", 60);
		PACE.put("Hunter", 50);
		PACE.put("Mining", 30);
		PACE.put("Agility", 30);
		PACE.put("Prayer", 20);
		PACE.put("Runecraft", 20);
		PACE.put("Slayer", 15);
	}

	private final StepLibrary library;
	private final Sessions sessions;
	/** Steps that are done as soon as a quest is started, by quest */
	private final Map<String, String> starts = new HashMap<>();
	private String lastKey;
	private Route last;

	RoutePicker(StepLibrary library)
	{
		this.library = library;
		sessions = new Sessions(library);
		library.steps.stream().filter(step -> step.doneWhen.size() == 1 && step.doneWhen.get(0).startsWith("begun:"))
			.forEach(step -> starts.put(step.doneWhen.get(0).substring(6), step.id));
	}

	/** Picking takes a moment, so the last route is kept until something it depends on changes. */
	Route pick(PlayerState state, Setup setup)
	{
		Set<String> done = library.steps.stream().filter(step -> isDone(step, state)).map(step -> step.id).collect(Collectors.toSet());
		Account account = setup.as == null ? state.account : setup.as;
		String key = List.of(String.valueOf(setup.goal), String.valueOf(setup.care), String.valueOf(setup.attention), setup.skipped, setup.training, sessions.ready(state), state.bankKnown, account,
			state.account, state.member, state.levels, state.questPoints, state.kudos, state.quests, new java.util.TreeSet<>(done)).toString();
		if (!key.equals(lastKey))
		{
			last = setup.isComplete() ? new Run(state, setup, account, done).route() : new Route();
			lastKey = key;
		}
		library.travel.apply(last.packed, state);
		library.travel.apply(last.training, state);
		library.travel.apply(last.steps, state);
		return last;
	}

	static boolean isDone(Step step, PlayerState state)
	{
		return step.doneWhen.stream().allMatch(rule -> Requirement.isDone(rule, state));
	}

	private static boolean isQuest(String rule)
	{
		return rule.startsWith("quest:") || rule.startsWith("begun:") || rule.startsWith("part:") || rule.startsWith("started:");
	}

	private static String after(String rule)
	{
		return rule.substring(rule.indexOf(':') + 1);
	}

	/** A skill to train, and what for */
	@RequiredArgsConstructor
	private static class Training
	{
		final String skill;
		final int level;
		final String why;
	}

	private class Run
	{
		final PlayerState state;
		final Setup setup;
		final Account account;
		final Goal goal;
		private final Map<String, List<String>> rules = new HashMap<>();
		private final Map<String, List<String>> before = new HashMap<>();
		/** Everything the goal takes, done or not */
		final Set<String> all = new LinkedHashSet<>();
		/** Quests that are only there for their quest points */
		private final List<String> extra = new ArrayList<>();
		/** What of it is left */
		final Set<String> needed = new LinkedHashSet<>();
		/** How many steps wait for each step */
		final Map<String, Integer> waiting = new HashMap<>();
		/** The highest level needed of each skill, and what needs it */
		final Map<String, SkillGoal> levels = new LinkedHashMap<>();
		/** Where the player would be by now */
		final Set<String> done;
		final Map<String, Integer> xp = new HashMap<>();
		int questPoints;

		Run(PlayerState state, Setup setup, Account account, Set<String> done)
		{
			this.state = state;
			this.setup = setup;
			this.account = account;
			this.done = new HashSet<>(done);
			goal = library.goal(setup.goal);
			questPoints = state.questPoints;
			ProgressPages.SKILLS.forEach(skill -> xp.put(skill, Math.max(state.xp.getOrDefault(skill, 0), Experience.getXpForLevel(state.level(skill)))));
		}

		Route route()
		{
			Route route = new Route();
			if (goal == null)
			{
				return route;
			}
			goal.steps.stream().filter(id -> suits(library.step(id))).forEach(this::need);
			fillQuestPoints();
			// What a finished step once needed no longer matters
			goal.steps.stream().filter(all::contains).forEach(this::stillNeed);
			extra.forEach(this::stillNeed);
			needed.forEach(id -> before(id, new HashSet<>()).forEach(first -> waiting.merge(first, 1, Integer::sum)));
			levels();

			route.left = needed;
			route.total = all.size();
			route.done = all.size() - needed.size();
			route.skillGoals = new ArrayList<>(levels.values());
			route.training = training();
			route.packed = library.methods.stream().filter(method -> !method.wear.isEmpty() || !method.bring.isEmpty()).map(this::topic).collect(Collectors.toList());
			route.gear = gear();
			route.quests = library.steps.stream().filter(step -> step.kind.equals("quest") && step.quest != null).map(this::packed).collect(Collectors.toList());
			route.steps = steps();
			return route;
		}

		// What the goal takes

		private boolean suits(Step step)
		{
			// Nobody has to risk their status for a Wilderness diary
			return (state.member || step.free) && !(step.wilderness && step.kind.equals("diary") && hardcore());
		}

		/** True as well when the player really is a hardcore but plans as something else */
		private boolean hardcore()
		{
			return account.isHardcore() || state.account.isHardcore();
		}

		private void stillNeed(String id)
		{
			if (!done.contains(id) && needed.add(id))
			{
				before(library.step(id)).forEach(this::stillNeed);
			}
		}

		private void need(String id)
		{
			if (all.add(id))
			{
				before(library.step(id)).forEach(this::need);
			}
		}

		/** The rules that hold for this kind of account */
		private List<String> rules(Step step)
		{
			return rules.computeIfAbsent(step.id, id -> rulesFor(step));
		}

		private List<String> rulesFor(Step step)
		{
			if (buys(step))
			{
				return step.buyRules;
			}
			return step.rules.stream().filter(rule -> !rule.startsWith("iron:") || account.isIron())
				.map(rule -> rule.startsWith("iron:") ? after(rule) : rule).collect(Collectors.toList());
		}

		private boolean buys(Step step)
		{
			return step.buyRules != null && !account.isIron();
		}

		/** The steps right before this one */
		private List<String> before(Step step)
		{
			return before.computeIfAbsent(step.id, id -> rules(step).stream().map(this::stepFor).filter(first -> first != null).collect(Collectors.toList()));
		}

		private Set<String> before(String id, Set<String> seen)
		{
			for (String first : before(library.step(id)))
			{
				if (!done.contains(first) && seen.add(first))
				{
					before(first, seen);
				}
			}
			return seen;
		}

		/** The step that meets a rule, or null when no step does or when the rule is met */
		private String stepFor(String rule)
		{
			if (rule.startsWith("step:"))
			{
				return after(rule);
			}
			if (rule.startsWith("diary:"))
			{
				return rule;
			}
			if (rule.startsWith("kudos:"))
			{
				return state.kudos >= Integer.parseInt(after(rule)) || Integer.parseInt(after(rule)) > 100 ? null : "kudos-100";
			}
			if (!isQuest(rule))
			{
				return null;
			}
			String quest = after(rule);
			if (rule.startsWith("quest:"))
			{
				return rule;
			}
			return state.quest(quest) != QuestState.NOT_STARTED ? null : starts.getOrDefault(quest, "quest:" + quest);
		}

		/** Adds the easiest quests until there are enough quest points for everything */
		private void fillQuestPoints()
		{
			int most = all.stream().map(library::step).filter(step -> !done.contains(step.id)).flatMap(step -> rules(step).stream())
				.filter(rule -> rule.startsWith("qp:")).mapToInt(rule -> Integer.parseInt(after(rule))).max().orElse(0);
			if (coming(most) >= most)
			{
				return;
			}
			Map<String, Double> cost = new HashMap<>();
			library.steps.stream().filter(step -> step.qp > 0).forEach(step -> cost.put(step.id, (step.hours + danger(step) + trainingHours(step)) / step.qp));
			List<Step> others = library.steps.stream().filter(step -> step.qp > 0 && !done.contains(step.id) && suits(step) && !step.partner && !step.wilderness)
				.sorted(Comparator.comparingDouble(step -> cost.get(step.id))).collect(Collectors.toList());
			for (Step step : others)
			{
				if (coming(most) >= most)
				{
					return;
				}
				if (!all.contains(step.id))
				{
					extra.add(step.id);
				}
				need(step.id);
			}
		}

		/** The quest points the player will have before the first step that asks for this many */
		private int coming(int most)
		{
			Set<String> later = all.stream().filter(id -> rules(library.step(id)).contains("qp:" + most)).collect(Collectors.toSet());
			return state.questPoints + all.stream().filter(id -> !done.contains(id) && !later.contains(id) && before(id, new HashSet<>()).stream().noneMatch(later::contains))
				.mapToInt(id -> library.step(id).qp).sum();
		}

		private void levels()
		{
			goal.skills.forEach((skill, level) -> level(skill, level, goal.name));
			for (String id : needed)
			{
				Step step = library.step(id);
				rules(step).stream().filter(rule -> rule.startsWith("skill:")).map(rule -> rule.split(":"))
					.forEach(part -> level(part[1], Integer.parseInt(part[2]), step.title));
			}
			if (goal.all > 0)
			{
				ProgressPages.SKILLS.stream().filter(skill -> state.member || MEMBERS.stream().noneMatch(skill::equals)).forEach(skill -> level(skill, goal.all, goal.name));
			}
		}

		private void level(String skill, int level, String why)
		{
			SkillGoal now = levels.get(skill);
			if (now == null || now.level < level)
			{
				SkillGoal next = new SkillGoal();
				next.skill = skill;
				next.level = level;
				next.why = why;
				levels.put(skill, next);
			}
		}

		// Where the player would be

		private int level(String skill)
		{
			return Math.min(MAX, Experience.getLevelForXp(xp.getOrDefault(skill, 0)));
		}

		private int combat()
		{
			return Experience.getCombatLevel(level("Attack"), level("Strength"), level("Defence"), level("Hitpoints"), level("Magic"), level("Ranged"), level("Prayer"));
		}

		private boolean meets(String rule)
		{
			String[] part = rule.split(":");
			switch (part[0])
			{
				case "skill":
					return level(part[1]) >= Integer.parseInt(part[2]);
				case "sum":
					return Stream.of(part[1].split("\\+")).mapToInt(this::level).sum() >= Integer.parseInt(part[2]);
				case "combat":
					return combat() >= Integer.parseInt(part[1]);
				case "qp":
					return questPoints >= Integer.parseInt(part[1]);
				case "nq":
					return Stream.of(part[2].split("/")).filter(quest -> done.contains("quest:" + quest)).count() >= Integer.parseInt(part[1]);
				default:
					String id = stepFor(rule);
					return id == null || done.contains(id);
			}
		}

		private double hours(String skill, int to)
		{
			double hours = 0;
			for (int level = level(skill); level < to; level++)
			{
				double pace = PACE.getOrDefault(skill, USUAL_PACE) * 1000 * Math.min(1, 0.15 + level / 80.0);
				hours += (Experience.getXpForLevel(level + 1) - Math.max(Experience.getXpForLevel(level), Math.min(xp.get(skill), Experience.getXpForLevel(level + 1)))) / pace;
			}
			return hours;
		}

		// Choosing

		/** The combat level to wait for, by the guide's own rule of thumb */
		private int gate(int strength)
		{
			double share = hardcore() ? setup.care.hardcore : setup.care.others;
			return strength <= EASY_FIGHT ? 0 : (int) Math.min(MOST_COMBAT, Math.round(strength * share));
		}

		private int gate(Step step)
		{
			boolean safe = "solo".equals(step.safeFor) && state.account == Account.HARDCORE;
			return buys(step) || safe && hardcore() ? 0 : gate(step.strength);
		}

		private double danger(Step step)
		{
			if (buys(step))
			{
				return 0;
			}
			double danger = step.strength <= EASY_FIGHT ? 0 : Math.min(3, step.strength / (double) Math.max(30, combat()));
			return (danger + (step.wilderness ? 3 : 0)) * setup.care.danger * (hardcore() ? 1 : 0.4);
		}

		private double score(Step step)
		{
			double saved = 0;
			for (Map.Entry<String, Integer> reward : step.xp.entrySet())
			{
				SkillGoal wanted = levels.get(reward.getKey());
				if (wanted != null && level(reward.getKey()) < wanted.level)
				{
					int to = Math.min(wanted.level, Experience.getLevelForXp(xp.get(reward.getKey()) + reward.getValue()));
					saved += hours(reward.getKey(), to);
				}
			}
			boolean started = step.quest != null && state.quest(step.quest) == QuestState.IN_PROGRESS;
			double worth = 1 + 0.25 * waiting.getOrDefault(step.id, 0) + 2 * saved + (started ? 5 : 0);
			return worth / (step.hours + danger(step) + (step.partner ? 1.5 : 0));
		}

		private List<Topic> steps()
		{
			List<Topic> steps = new ArrayList<>();
			while (steps.size() < SHOWN)
			{
				List<Step> open = needed.stream().filter(id -> !done.contains(id) && !setup.skipped.contains(id)).map(library::step)
					.filter(step -> before(step).stream().allMatch(done::contains)).collect(Collectors.toList());
				Step best = open.stream().filter(step -> rules(step).stream().allMatch(this::meets) && combat() >= gate(step))
					.max(Comparator.comparingDouble(this::score)).orElse(null);
				if (best != null)
				{
					steps.add(topic(best));
					finish(best);
					continue;
				}
				List<Training> training = open.stream().filter(step -> rules(step).stream().filter(rule -> rule.startsWith("qp:")).allMatch(this::meets))
					.min(Comparator.comparingDouble(step -> trainingHours(step) / (1 + 0.25 * waiting.getOrDefault(step.id, 0))))
					.map(this::missing).orElseGet(this::ownLevels);
				if (training.isEmpty())
				{
					break;
				}
				for (Training next : training)
				{
					if (steps.size() < SHOWN)
					{
						steps.add(topic(next));
					}
					train(next);
				}
			}
			return steps;
		}

		private void finish(Step step)
		{
			done.add(step.id);
			questPoints += step.qp;
			step.xp.forEach((skill, gained) -> xp.merge(skill, gained, Integer::sum));
		}

		private void train(Training training)
		{
			if (!training.skill.equals("Combat"))
			{
				xp.merge(training.skill, Experience.getXpForLevel(training.level), Math::max);
				return;
			}
			while (combat() < training.level && MELEE.stream().anyMatch(skill -> level(skill) < MAX))
			{
				String lowest = MELEE.stream().min(Comparator.comparingInt(this::level)).orElseThrow();
				int to = Experience.getXpForLevel(level(lowest) + 1);
				xp.merge("Hitpoints", (to - xp.get(lowest)) / 3, Integer::sum);
				xp.put(lowest, to);
			}
		}

		/** What to train before a step can be done */
		private List<Training> missing(Step step)
		{
			List<Training> missing = new ArrayList<>();
			int combat = gate(step);
			for (String rule : rules(step))
			{
				if (meets(rule))
				{
					continue;
				}
				String[] part = rule.split(":");
				if (part[0].equals("skill"))
				{
					missing.add(new Training(part[1], Integer.parseInt(part[2]), step.title));
				}
				else if (part[0].equals("combat"))
				{
					combat = Math.max(combat, Integer.parseInt(part[1]));
				}
				else if (part[0].equals("sum"))
				{
					// The higher one stays when it does at least half, and otherwise both go to half
					String[] skills = part[1].split("\\+");
					int sum = Integer.parseInt(part[2]);
					int low = level(skills[0]) <= level(skills[1]) ? 0 : 1;
					int high = Math.max(level(skills[1 - low]), sum / 2);
					missing.add(new Training(skills[low], sum - high, step.title));
					if (level(skills[1 - low]) < high)
					{
						missing.add(new Training(skills[1 - low], high, step.title));
					}
				}
			}
			if (combat() < combat)
			{
				missing.add(new Training("Combat", combat, step.title));
			}
			missing.sort(Comparator.comparingDouble(this::hours));
			return missing;
		}

		private double hours(Training training)
		{
			return training.skill.equals("Combat") ? Math.max(0, training.level - combat()) * 1.5 : hours(training.skill, training.level);
		}

		private double trainingHours(Step step)
		{
			return missing(step).stream().mapToDouble(this::hours).sum();
		}

		/** The levels the goal itself asks for, the quickest first */
		private List<Training> ownLevels()
		{
			if (goal.all > 0)
			{
				return levels.keySet().stream().filter(skill -> level(skill) < goal.all && !setup.skipped.contains("train:" + skill))
					.min(Comparator.comparingInt(this::level)).map(skill -> List.of(new Training(skill, Math.min(goal.all, level(skill) / 10 * 10 + 10), goal.name))).orElse(List.of());
			}
			return goal.skills.entrySet().stream().filter(want -> level(want.getKey()) < want.getValue() && !setup.skipped.contains("train:" + want.getKey()))
				.map(want -> new Training(want.getKey(), want.getValue(), goal.name)).min(Comparator.comparingDouble(this::hours)).map(List::of).orElse(List.of());
		}

		// Putting it into words

		private Topic topic(Step step)
		{
			Topic topic = new Topic();
			topic.id = step.id;
			topic.title = step.title;
			topic.icon = step.icon;
			topic.subtitle = "You get: " + step.gives;
			topic.doneWhen = step.doneWhen;
			topic.rules = rules(step).stream().map(this::shown).collect(Collectors.toList());
			topic.wear = buys(step) ? List.of() : step.wear;
			topic.bring = buys(step) ? List.of("~Coins for the Grand Exchange") : step.bring;
			topic.quests = step.quest == null ? List.of() : List.of(step.quest);
			List<String> body = new ArrayList<>();
			String why = why(step);
			if (why != null)
			{
				body.add(why);
			}
			body.add(buys(step) ? step.buy : step.how);
			if (step.buy != null && step.buyRules == null && !account.isIron())
			{
				body.add(step.buy);
			}
			if (step.partner)
			{
				body.add(account == Account.GROUP || account == Account.HARDCORE_GROUP
					? "It takes two players, so do it with someone from your group." : "It takes a second player, so ask a friend or your clan to help.");
			}
			if (step.enemyLevel > 0 && !buys(step))
			{
				body.add("Strongest fight: " + step.enemy + ", level " + step.enemyLevel + "." + (step.kind.equals("quest") && step.strength < step.enemyLevel / 1.5 ? " You can keep your distance or run past." : ""));
			}
			boolean risky = step.enemyLevel > 0 || step.watch != null || step.wilderness || step.safeFor != null || step.kind.equals("diary");
			if (!risky && account.isHardcore())
			{
				body.add("No fight to win here, but keep food on you.");
			}
			body.add(buys(step) ? null : step.watch);
			topic.body = body.stream().filter(line -> line != null).collect(Collectors.toList());
			if (!buys(step) && risky)
			{
				danger(topic, step.safeFor, step.wilderness);
			}
			return topic;
		}

		/** Only what it takes to get ready for a quest */
		private Topic packed(Step step)
		{
			Topic topic = new Topic();
			topic.id = step.id;
			topic.title = step.quest;
			topic.icon = step.icon;
			topic.doneWhen = step.doneWhen;
			topic.quests = List.of(step.quest);
			topic.wear = step.wear;
			topic.bring = step.bring;
			danger(topic, step.safeFor, step.wilderness);
			return topic;
		}

		/** What a death costs here, for accounts that lose something by it */
		private void danger(Topic topic, String safeFor, boolean wilderness)
		{
			// Always goes by the real account, whatever it plans as
			Account real = state.account.isHardcore() ? state.account : account;
			if (real == Account.HARDCORE && "solo".equals(safeFor))
			{
				topic.danger = "Safe death: you keep your hardcore status";
				topic.safe = true;
			}
			else
			{
				topic.danger = Stream.of(wilderness ? "In the Wilderness, where players can attack you" : null, real.deathCost())
					.filter(line -> line != null).reduce((one, other) -> one + ". " + other).orElse(null);
			}
		}

		private String why(Step step)
		{
			if (step.quest != null && state.quest(step.quest) == QuestState.IN_PROGRESS)
			{
				return "You've already started this one.";
			}
			if (goal.steps.contains(step.id))
			{
				return "Part of your goal: " + goal.name + ".";
			}
			List<String> next = needed.stream().map(library::step).filter(other -> before(other).contains(step.id)).map(other -> other.title).collect(Collectors.toList());
			if (next.isEmpty())
			{
				return step.qp > 0 ? "It gives quest points you need for your goal." : null;
			}
			return "You need it for " + next.get(0) + (next.size() > 2 ? " and " + (next.size() - 1) + " more steps." : next.size() == 2 ? " and " + next.get(1) + "." : ".")
				.replace("....", "...");
		}

		/** A rule in words the page knows */
		private String shown(String rule)
		{
			if (!rule.startsWith("step:"))
			{
				return rule;
			}
			return (RoutePicker.isDone(library.step(after(rule)), state) ? "yes:" : "no:") + library.step(after(rule)).title;
		}

		private Topic topic(Training training)
		{
			boolean combat = training.skill.equals("Combat");
			List<String> skills = combat ? MELEE : List.of(training.skill);
			List<Method> methods = methods(combat ? "Strength" : training.skill);
			Topic topic = methods.isEmpty() ? new Topic() : topic(methods.get(0));
			topic.id = "train:" + training.skill;
			topic.title = training.skill + " to " + training.level;
			topic.icon = "skill:" + (combat ? "Attack" : training.skill);
			topic.subtitle = combat ? "Attack, Strength and Defence" : training.skill;
			topic.doneWhen = List.of(combat ? "combat:" + training.level : "level:" + training.skill + ":" + training.level);
			List<String> body = new ArrayList<>();
			body.add("For " + training.why + "." + (combat ? " About " + training.level + " combat is this guide's rule of thumb for that fight." : ""));
			if (methods.isEmpty())
			{
				body.add("Quests are the way to start this skill.");
			}
			else
			{
				body.add(methods.get(0).title + ". " + methods.get(0).how);
			}
			body.addAll(topic.body.stream().skip(1).collect(Collectors.toList()));
			topic.body = body;
			topic.choices = methods.isEmpty() ? null : choices(skills, methods.get(0));
			topic.tip = methods.size() < 2 ? null : "Or try " + methods.get(1).title + ". " + methods.get(1).how;
			return topic;
		}

		private Topic topic(Method method)
		{
			Topic topic = new Topic();
			topic.id = "method:" + method.title;
			topic.title = method.title;
			topic.way = method.title;
			topic.icon = "skill:" + method.skills.get(0);
			topic.group = GROUPS.get(method.attention);
			topic.where = method.where;
			topic.rules = method.rules;
			topic.wear = method.wear;
			topic.bring = method.bring;
			topic.body = Stream.of(method.how, method.watch).filter(line -> line != null).collect(Collectors.toList());
			if (method.strength > 0 || method.watch != null)
			{
				danger(topic, method.safeFor, false);
			}
			return topic;
		}

		/** The ways to train a skill from here, best first. What the player chose goes before that. */
		private List<Method> methods(String skill)
		{
			List<Method> methods = usual(skill);
			String chosen = setup.training.get(skill);
			return methods.stream().sorted(Comparator.comparing(method -> !method.title.equals(chosen))).collect(Collectors.toList());
		}

		/** What else there is for these skills. Null when there is only one way. */
		private Choices choices(List<String> skills, Method now)
		{
			Choices choices = new Choices();
			choices.key = String.join("+", skills);
			choices.now = now.title;
			for (String skill : skills)
			{
				List<Method> methods = usual(skill);
				choices.usual = choices.usual == null ? methods.get(0).title : choices.usual;
				for (Method method : methods)
				{
					List<String> trains = skills.stream().filter(method.skills::contains).collect(Collectors.toList());
					choices.ways.putIfAbsent(method.title, trains.size() == skills.size() ? method.title : method.title + ": " + String.join(", ", trains));
				}
			}
			return choices.ways.size() < 2 ? null : choices;
		}

		private List<Method> usual(String skill)
		{
			int level = level(skill);
			return library.methods.stream()
				.filter(method -> method.skills.contains(skill) && method.low <= level && level < method.high)
				.filter(method -> (state.member || method.free) && !(method.main && account.isIron()))
				.filter(method -> method.once == null || !done.contains("quest:" + method.once))
				.filter(method -> method.rules.stream().allMatch(this::meets) && (combat() >= gate(method.strength) || safe(method)))
				.sorted(Comparator.comparingDouble(this::misfit)).collect(Collectors.toList());
		}

		private boolean safe(Method method)
		{
			return state.account == Account.HARDCORE && "solo".equals(method.safeFor);
		}

		/** How far a method is from what the player likes. Methods that open later are usually better. */
		private double misfit(Method method)
		{
			double distance = method.attention == QUICK_JOB ? 2.5 : setup.attention.level < 0 ? 0 : Math.abs(method.attention - setup.attention.level);
			return distance * 3 - method.low / 25.0 - (method.main ? 2 : 0) - (method.once != null ? 10 : 0) + (method.extra ? 100 : 0) + stock(method);
		}

		/** Gathering comes first while there isn't enough for a good session, and using it up once there is */
		private int stock(Method method)
		{
			Session uses = sessions.of(method.title, state);
			Session fills = sessions.filledBy(method.title, state);
			return uses != null && !Sessions.isReady(uses, state) ? 1 : fills != null && !fills.ways.isEmpty() && fills.skill.equals("Cooking") && !Sessions.isReady(fills, state) ? -4 : 0;
		}

		/** The best way to train each skill now, and the quick jobs worth doing beside it */
		private List<Topic> training()
		{
			Map<Method, List<String>> picked = new LinkedHashMap<>();
			for (String skill : ProgressPages.SKILLS)
			{
				if (level(skill) < MAX)
				{
					List<Method> methods = methods(skill);
					methods.stream().limit(1).forEach(method -> picked.computeIfAbsent(method, m -> new ArrayList<>()).add(skill));
					methods.stream().skip(1).filter(method -> method.attention == QUICK_JOB).limit(1).forEach(method -> picked.computeIfAbsent(method, m -> new ArrayList<>()).add(skill));
				}
			}
			return picked.entrySet().stream().sorted(Comparator.comparingInt(entry -> entry.getKey().attention)).map(entry ->
			{
				Topic topic = topic(entry.getKey());
				topic.subtitle = String.join(", ", entry.getValue());
				topic.icon = "skill:" + entry.getValue().get(0);
				topic.choices = entry.getKey().attention == QUICK_JOB ? null : choices(entry.getValue(), entry.getKey());
				return topic;
			}).collect(Collectors.toList());
		}

		/** Gear still to get, the closest first */
		private List<Topic> gear()
		{
			return library.steps.stream().filter(step -> step.kind.equals("gear") && !done.contains(step.id) && suits(step))
				.sorted(Comparator.comparingDouble(step -> step.hours + trainingHours(step) + before(step.id, new HashSet<>()).stream().map(library::step)
					.mapToDouble(first -> first.hours + trainingHours(first)).sum()))
				.map(this::topic).collect(Collectors.toList());
		}
	}

	/** Skills a free account can't train */
	private static final Collection<String> MEMBERS = Set.of("Agility", "Herblore", "Thieving", "Fletching", "Slayer", "Farming", "Construction", "Hunter", "Sailing");
	/** Side menu headings, by how much attention a method takes */
	private static final List<String> GROUPS = List.of("Barely Looking", "A Click Every Minute or So", "Quick Jobs When You Log In", "When You Have More Focus");
}
