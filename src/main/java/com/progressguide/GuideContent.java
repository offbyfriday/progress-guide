package com.progressguide;

import com.progressguide.GuideData.Choices;
import com.progressguide.GuideData.Master;
import com.progressguide.GuideData.Tab;
import com.progressguide.GuideData.Task;
import com.progressguide.GuideData.Topic;
import com.progressguide.GuideData.Unlock;
import com.progressguide.GearPicker.Pick;
import com.progressguide.Loadout.Entry;
import com.progressguide.Loadout.Place;
import com.progressguide.Page.Block;
import com.progressguide.Page.Mark;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Turns the guide and the player's state into the pages of each tab.
 */
class GuideContent
{
	/** Lets go of the quest being followed */
	static final String STOP = "follow:";
	private static final String MYSTERY_BOX = "item:6199";
	private static final int SHOWN_STEPS = 10;
	/** The first four tasks of a streak pay nothing */
	private static final int FIRST_PAID_TASK = 5;

	final GuideData data;
	final DiaryPages diaries;
	final DiaryTracker follow;
	private final CombatPages combat;
	private final ProgressPages progress;
	private final SetupPages setup;
	final BossPages bosses;
	final QuestPages questing;
	final Cleanup cleanup;
	final SidePages side;
	private final OwnPages own;
	private final CluePages clues;
	private final LogPages log;
	private final Sessions sessions;
	private final Travel travel;

	GuideContent(GuideData data, StepLibrary library)
	{
		setup = new SetupPages(library);
		this.data = data;
		cleanup = new Cleanup(data, library);
		diaries = new DiaryPages(data, this);
		follow = new DiaryTracker(data);
		combat = new CombatPages(data);
		progress = new ProgressPages(data);
		bosses = new BossPages(data, this);
		questing = new QuestPages(data, this);
		side = new SidePages(data, this);
		own = new OwnPages(data, this);
		clues = new CluePages(data, this);
		log = new LogPages(data);
		sessions = new Sessions(library);
		travel = library.travel;
	}

	Map<String, List<Page>> build(PlayerState state, long now)
	{
		Map<String, List<Page>> tabs = new LinkedHashMap<>();
		for (Tab tab : data.tabs)
		{
			List<Page> pages = new ArrayList<>();
			switch (tab.name)
			{
				case "Overview":
					pages.addAll(overview(state, now));
					break;
				case "Combat":
					pages.addAll(combat.build(state));
					break;
				case DiaryPages.TAB:
					pages.addAll(diaries.build(state));
					break;
				case "Gear":
					pages.addAll(sets(state));
					pages.addAll(own.build(state));
					break;
				case "Slayer":
					pages.add(slayer(state));
					pages.add(slayerBlocks(state));
					pages.add(slayerUnlocks(state));
					break;
			}
			Topic next = null;
			if (tab.name.equals("Route"))
			{
				Topic followed = followed(shown(tab, state), state.questStep);
				if (state.questStep != null && followed == null)
				{
					// The quest being followed is not on the route
					Page live = new Page(state.questStep.getQuest(), "Following Now", Mark.NEXT, "quest");
					getReady(live, Planner.QUEST, state.questStep.getQuest(), state);
					following(live, state);
					pages.add(liveStep(live, state.questStep, state));
				}
				// Opens on the quest being followed, or else on the next step of the route
				next = followed != null ? followed : state.questStep == null ? nextStep(state) : null;
			}
			if (List.of("Route", "Skilling", "Gear").contains(tab.name) && shown(tab, state).isEmpty() && pages.isEmpty())
			{
				pages.add(setup.empty(state));
			}
			String group = pages.isEmpty() ? null : tab.name.equals("Route") ? "Your Route" : tab.name.equals("Gear") ? "Next Upgrades" : null;
			for (Topic topic : tab.name.equals(CluePages.TAB) ? tab.topics : shown(tab, state))
			{
				String heading = tab.name.equals("Skilling") && sessions.isWaiting(topic, state) ? Sessions.WAITING : topic.group;
				pages.add(page(tab.name, topic, group == null ? heading : group, topic == next, state, now));
			}
			Page aside = tab.name.equals("Route") ? setup.setAside(state.setup) : null;
			if (aside != null)
			{
				pages.add(aside);
			}
			if (tab.name.equals(BossPages.TAB))
			{
				pages.addAll(bosses.build(state));
				Page deaths = setup.deaths(state);
				if (deaths != null)
				{
					pages.add(deaths);
				}
			}
			if (tab.name.equals(CluePages.TAB))
			{
				pages.addAll(clues.build(state));
				pages.addAll(log.build(state));
			}
			tabs.put(tab.name, pages);
			if (tab.name.equals("Route"))
			{
				tabs.put(QuestPages.TAB, questing.build(state, shown(tab, state)));
			}
		}
		return tabs;
	}

	private Page page(String tab, Topic topic, String group, boolean next, PlayerState state, long now)
	{
		boolean done = isDone(topic, state);
		Page page = new Page(topic.title, group, done ? Mark.DONE : next ? Mark.NEXT : Mark.NONE, topic.icon);
		// What a step gives can name skills too, but those are not its goal
		if (topic.subtitle != null && topic.subtitle.startsWith("You get: ") || !skillLevels(page, topic.subtitle, state))
		{
			page.text(topic.subtitle, Palette.YELLOW);
		}
		if (done)
		{
			page.text("Done!", Palette.GREEN);
		}
		String danger = Loadout.danger(topic, state);
		if (danger != null)
		{
			page.text(danger, topic.safe ? Palette.GREEN : Palette.RED);
		}
		if (!done && (Loadout.has(topic) || state.questStep != null && covers(topic, state.questStep)))
		{
			String diary = follow.diary(Planner.key(tab, topic));
			if (diary == null)
			{
				getReady(page, Planner.key(tab, topic), topic.title, state);
			}
			else
			{
				followDiary(page, diary, state);
				page.text("Open the Full Diary", Palette.ORANGE).icon(Icons.BLANK).action(GuideWindow.OPEN + diary);
			}
		}
		somethingElse(page, topic);
		quests(page, topic, state);
		if (topic.title.equals("Bird House Run") && state.birdHousesReady > 0)
		{
			long minutes = (state.birdHousesReady - now + 59) / 60;
			page.text(minutes <= 0 ? "Your bird houses are ready." : "Your bird houses are ready in " + minutes + " min.",
				minutes <= 0 ? Palette.GREEN : Palette.ORANGE);
		}
		topic.body.forEach(line -> page.text(line, Palette.TEXT));
		sessions.show(page, topic, topics(data, "Skilling", state), state);
		if (topic.id != null && tab.equals("Route"))
		{
			page.text("Not Now, Show Me Something Else", Palette.ORANGE).icon(Icons.BLANK).action("setup:skip=" + topic.id);
			if (!state.setup.skipped.isEmpty())
			{
				page.text("See What You Set Aside (" + state.setup.skipped.size() + ")", Palette.ORANGE).icon(Icons.BLANK).action(GuideWindow.OPEN + SetupPages.SET_ASIDE);
			}
		}

		place(page, topic, state);
		pack(page, "Inventory", Loadout.tools(topic.bring, state), state);
		gear(page, Loadout.gear(topic, tab.equals("Slayer"), state), state);
		if (topic.tip != null)
		{
			page.heading("Tip").text(topic.tip, Palette.TEXT);
		}
		return page;
	}

	/** Where a topic takes place, what it requires and which of its tasks are done */
	void place(Page page, Topic topic, PlayerState state)
	{
		int kills = topic.loot.stream().mapToInt(name -> state.kills.getOrDefault(name, 0)).sum();
		if (kills > 0)
		{
			page.text(String.format("Loot Tracker has counted %,d so far.", kills), Palette.ORANGE);
		}
		if (topic.where != null)
		{
			page.heading("Best Place").text(topic.where, Palette.TEXT);
		}
		travel.show(page, topic, state);
		if (!topic.rules.isEmpty())
		{
			page.heading("Requirements");
			topic.rules.forEach(rule -> requirement(page, rule, state));
		}
		if (!topic.tasks.isEmpty())
		{
			page.heading("Tasks");
			for (Task task : topic.tasks)
			{
				if (isDone(task, state))
				{
					page.struck(task.text, true);
					continue;
				}
				page.text(task.text, Palette.TEXT);
				for (String rule : task.rules)
				{
					Requirement requirement = Requirement.check(rule, state);
					if (!requirement.isMet())
					{
						page.text("   " + requirement.getText(), requirement.getColor());
					}
				}
			}
		}
	}

	/** The levels and goals of the skills a skilling method trains. False when the names aren't skills. */
	boolean skillLevels(Page page, String names, PlayerState state)
	{
		boolean found = false;
		for (String skill : names == null ? new String[0] : names.split(", | and "))
		{
			if (state.levels.containsKey(skill))
			{
				int level = state.level(skill);
				String goal = state.route.skillGoals.stream().filter(g -> g.skill.equals(skill)).findFirst()
					.map(g -> level < g.level ? ", goal " + g.level : ", goal reached").orElse("");
				page.text(skill + " " + level + goal, Palette.TEXT).icon("skill:" + skill);
				found = true;
			}
		}
		return found;
	}

	/** The live step when this topic's quest is being followed, or else its quests to pick from */
	void quests(Page page, Topic topic, PlayerState state)
	{
		if (topic.quests.isEmpty())
		{
			return;
		}
		boolean following = state.questStep != null && covers(topic, state.questStep);
		if (following)
		{
			following(page, state);
			page.heading("Do This Now: " + state.questStep.getQuest());
			liveStep(page, state.questStep, state);
		}
		List<String> left = topic.quests.stream().filter(quest -> !state.finished(quest))
			.filter(quest -> state.guides.contains(quest) && (!following || !quest.equals(state.questStep.getQuest()))).collect(Collectors.toList());
		if (!left.isEmpty())
		{
			page.heading(following ? "Switch to Another Quest" : "Click a Quest for Live Steps");
			for (String quest : left)
			{
				page.text(quest, Palette.ORANGE).icon("quest").action("follow:" + quest);
			}
		}
		if (following || !left.isEmpty())
		{
			page.heading("About This Step");
		}
	}

	/** The ways out of a quest that is being followed */
	private static void following(Page page, PlayerState state)
	{
		page.text("Stop Following This Quest", Palette.ORANGE).icon(Icons.BLANK).action(STOP);
		state.quests.keySet().stream().filter(quest -> quest.equals(state.questStep.getQuest())).findFirst()
			.ifPresent(quest -> page.text("Open the Full Quest Guide", Palette.ORANGE).icon("quest").action(QuestPages.open(quest)));
	}

	/** The line that makes something the plan, green while it is. Clicking it again leaves nothing to get ready for. */
	void getReady(Page page, String key, String title, PlayerState state)
	{
		getReady(page, key, title, "Get Ready for This", state);
	}

	/** The switch for a whole diary, with what to do now while it is on */
	void followDiary(Page page, String diary, PlayerState state)
	{
		getReady(page, Planner.DIARY + diary, DiaryTracker.title(diary), "Follow This Diary", state);
		if (state.diaryStep != null && state.diaryStep.getQuest().equals(DiaryTracker.title(diary)))
		{
			follow.show(page, state.diaryStep);
		}
	}

	private void getReady(Page page, String key, String title, String label, PlayerState state)
	{
		// The current quest and Slayer task go by themselves, so that the next one takes over when they are done
		String pick = state.offers.stream().filter(offer -> offer.title.equals(title) && List.of(Planner.QUEST, Planner.SLAYER).contains(offer.pick))
			.findFirst().map(offer -> offer.pick).orElse(key);
		// Two pages can have the same name, like a monster to slay and to farm
		boolean on = state.plan != null && state.plan.title.equals(title) && (List.of(key, pick).contains(state.plan.pick) || key.startsWith(Planner.DIARY));
		page.text(label, on ? Palette.GREEN : Palette.ORANGE).icon(data.itemIcon("Looting bag"))
			.action("plan:" + (on ? Planner.OFF : pick));
		if (!key.startsWith(Planner.OWN))
		{
			own.choose(page, key, title, state);
		}
	}

	/** Other ways to train the same: a random one, or one from a list */
	void somethingElse(Page page, Topic topic)
	{
		if (topic.choices == null)
		{
			return;
		}
		Choices choices = topic.choices;
		List<String> others = choices.ways.keySet().stream().filter(way -> !way.equals(choices.now)).collect(Collectors.toList());
		String random = others.get(ThreadLocalRandom.current().nextInt(others.size()));
		page.text("Roll Something Random", Palette.ORANGE).icon(MYSTERY_BOX).action(swap(topic, random));
		Page list = new Page("", null, Mark.NONE, null);
		choices.ways.forEach((way, text) ->
		{
			boolean on = way.equals(choices.now);
			list.text(text, on ? Palette.YELLOW : Palette.TEXT).icon(on ? "pick:on" : "pick:off").action(swap(topic, way));
		});
		page.text("Choose Something Else", Palette.ORANGE).icon(Icons.BLANK).details(list.blocks);
	}

	/** Choosing what the guide shows by itself leaves the choice to the guide again */
	private static String swap(Topic topic, String way)
	{
		return "swap:" + String.join("/", topic.choices.key, topic.title, way.equals(topic.choices.usual) ? "" : way, way);
	}

	/** Names on the Gear tab that a loadout of the player's own can't have */
	Set<String> gearTitles(PlayerState state)
	{
		Set<String> titles = new HashSet<>(OwnPages.TAKEN);
		data.topics("Gear").forEach(topic -> titles.add(topic.title));
		topics(data, "Gear", state).forEach(topic -> titles.add(topic.title));
		return titles;
	}

	/** What to take for the plan, and what of it is still in the bank */
	Page ready(PlayerState state)
	{
		Loadout plan = state.plan;
		Page page = new Page(GuideWindow.PLAN, null, Mark.NONE, data.itemIcon("Looting bag"));
		if (plan == null)
		{
			state.offers.forEach(offer -> page.heading(offer.offer).text(offer.title, Palette.ORANGE).icon(offer.icon).action("plan:" + offer.pick));
			if (!state.own.list.isEmpty())
			{
				page.heading(OwnPages.GROUP);
				state.own.list.forEach(loadout -> page.text(loadout.name, Palette.ORANGE).icon(loadout.icon(data)).action("plan:" + Planner.OWN + loadout.id));
			}
			return page.heading("Anything Else").text("Skilling, Slayer, quest, gear, diary, boss and drop pages have \"Get Ready for This\" to click.", Palette.MUTED);
		}
		page.text(plan.title, Palette.YELLOW).icon(plan.icon);
		if (plan.danger != null)
		{
			page.text(plan.danger, plan.safe ? Palette.GREEN : Palette.RED);
		}
		page.text(plan.warning, Palette.RED);
		getReady(page, plan.pick, plan.title, state);
		packing(page, state);
		return page;
	}

	/** The trips of the plan, and where everything for it is */
	void packing(Page page, PlayerState state)
	{
		Loadout plan = state.plan;
		if (plan.parts.size() > 1)
		{
			page.heading("Which Trip?");
			plan.parts.forEach(part -> page.text(part, part.equals(plan.part) ? Palette.YELLOW : Palette.TEXT)
				.icon(part.equals(plan.part) ? "pick:on" : "pick:off").action("part:" + part));
		}
		entries(page, "Still to Take", plan.at(Place.BANKED, state), state, entry -> page.text(entry.getText(), Palette.TEXT));
		entries(page, "Not in Your Bank", plan.at(Place.MISSING, state), state, entry -> page.text(entry.getText(), Palette.RED).howTo(howToGet(entry, state)));
		entries(page, "On You", plan.at(Place.CARRIED, state), state, entry -> page.struck(entry.getText(), false));
		if (!plan.notes().isEmpty())
		{
			page.heading("Good to Know");
			plan.notes().forEach(note -> page.text(note.getText(), Palette.MUTED));
		}
	}

	/** The quest the plan is for, or null */
	private static String planned(PlayerState state)
	{
		return state.quests.containsKey(state.plan.title) ? state.plan.title : null;
	}

	private void entries(Page page, String heading, List<Entry> entries, PlayerState state, Consumer<Entry> add)
	{
		if (entries.isEmpty())
		{
			return;
		}
		page.heading(heading);
		for (Entry entry : entries)
		{
			add.accept(entry);
			page.icon(data.icon(entry));
			page.details(swaps(entry.getPick(), state));
		}
	}

	private Page timers(PlayerState state, long now)
	{
		Page page = new Page("Timers", null, Mark.NONE, data.itemIcon("Bird house"));
		List<Timer> timers = timers(state);
		List<Timer> ready = timers.stream().filter(timer -> timer.isReady(now)).collect(Collectors.toList());
		if (!ready.isEmpty())
		{
			page.heading("Ready Now");
			ready.forEach(timer -> page.text(timer.getName(), Palette.YELLOW).icon(timer.getIcon()));
		}
		if (timers.size() > ready.size())
		{
			page.heading("Growing");
			timers.stream().filter(timer -> !timer.isReady(now)).sorted(Comparator.comparingLong(Timer::getReadyAt))
				.forEach(timer -> page.text(timer.getName() + ", " + Timer.left(timer.getReadyAt() - now), Palette.TEXT).icon(timer.getIcon()));
		}
		if (timers.isEmpty())
		{
			page.text("No patches or bird houses yet. RuneLite starts a timer when you visit one with something growing.", Palette.TEXT);
		}
		if (!state.dailies.isEmpty())
		{
			page.heading("Free Every Day");
			state.dailies.forEach((name, left) ->
			{
				if (left)
				{
					page.text(name, Palette.YELLOW);
				}
				else
				{
					page.struck(name, true);
				}
			});
		}
		return page;
	}

	private List<Timer> timers(PlayerState state)
	{
		List<Timer> timers = new ArrayList<>();
		if (state.birdHousesReady > 0)
		{
			timers.add(new Timer("Bird Houses", data.itemIcon("Bird house"), state.birdHousesReady));
		}
		timers.addAll(state.patches);
		return timers;
	}

	static boolean covers(Topic topic, QuestStepInfo step)
	{
		return topic.quests.stream().anyMatch(quest -> quest.equals(step.getQuest()));
	}

	private static Topic followed(List<Topic> topics, QuestStepInfo step)
	{
		return step == null ? null : topics.stream().filter(topic -> covers(topic, step)).findFirst().orElse(null);
	}

	Page liveStep(Page page, QuestStepInfo step, PlayerState state)
	{
		page.text(step.getPart(), Palette.MUTED);
		step.getSteps().forEach(line -> page.text(line, Palette.YELLOW));
		if (!step.getMaybe().isEmpty())
		{
			page.heading("If You Already Did That");
			step.getMaybe().forEach(line -> page.text(line, Palette.TEXT));
		}
		if (!step.getNeeds().isEmpty())
		{
			page.heading("Needed for This Step");
			for (QuestStepInfo.Need need : step.getNeeds())
			{
				if (need.getHeld() == QuestStepInfo.Held.YES)
				{
					page.struck(need.getText(), false);
				}
				else
				{
					page.text(need.getText(), need.getHeld() == QuestStepInfo.Held.NO ? Palette.RED : Palette.TEXT);
					page.howTo(need.getHeld() == QuestStepInfo.Held.NO ? data.howToGet(Loadout.Entry.item(need.getText(), List.of(need.getText()), 1), step.getQuest(), state) : null);
				}
			}
		}
		if (!step.getNext().isEmpty())
		{
			page.heading("Coming Up");
			step.getNext().forEach(line -> page.text(line, Palette.MUTED));
		}
		return page;
	}

	/** How to get an entry of the plan */
	HowToGet howToGet(Loadout.Entry entry, PlayerState state)
	{
		return data.howToGet(entry, planned(state), state);
	}

	HowToGet howToGet(String rule, PlayerState state)
	{
		return data.howToGet(rule, state);
	}

	void requirement(Page page, String rule, PlayerState state)
	{
		Requirement requirement = Requirement.check(rule, state);
		if (requirement.isMet())
		{
			page.struck(requirement.getText(), requirement.getStatus() == Requirement.Status.COMPLETED);
		}
		else
		{
			page.text(requirement.getText(), requirement.getColor());
		}
		page.icon(data.ruleIcon(rule)).howTo(data.howToGet(rule, state));
	}

	void pack(Page page, String heading, List<String> tokens, PlayerState state)
	{
		if (tokens.isEmpty())
		{
			return;
		}
		page.heading(heading);
		for (String token : tokens)
		{
			PackItem item = PackItem.check(token, state);
			switch (item.getStatus())
			{
				case HEADING:
					page.text(item.getText(), Palette.YELLOW);
					break;
				case OWNED:
					page.struck(item.getText(), false);
					break;
				case MISSING:
					// Before the bank has been seen, nothing can be called missing
					page.text(item.getText(), state.bankKnown ? Palette.RED : Palette.TEXT)
						.howTo(PackItem.isItem(token) ? data.howToGet(PackItem.names(token), PackItem.amount(token), state) : data.howToGet(List.of(PackItem.plain(item.getText())), 1, state));
					break;
				case FOUND:
					page.text(item.getText() + " (found on the way)", Palette.MUTED);
					break;
				default:
					page.text(item.getText(), Palette.MUTED);
			}
			if (item.getName() != null)
			{
				page.icon(data.itemIcon(item.getName()));
			}
		}
	}

	void gear(Page page, List<Pick> picks, PlayerState state)
	{
		pack(page, "Gear", picks.stream().map(Pick::getToken).collect(Collectors.toList()), state);
	}

	/** What else could go in a slot, to click. The guide's own pick comes back with the last line. */
	private List<Block> swaps(Pick pick, PlayerState state)
	{
		Page swaps = new Page("", null, Mark.NONE, null);
		if (pick == null || pick.getOptions().isEmpty())
		{
			return swaps.blocks;
		}
		String now = PackItem.itemName(pick.getToken());
		String action = "gear:" + pick.getSlot() + "=";
		for (String option : pick.getOptions())
		{
			swaps.text(option, option.equals(now) ? Palette.YELLOW : Palette.TEXT).icon(data.itemIcon(option)).action(action + option);
		}
		if (state.gear.choice(pick.getSlot()) != null)
		{
			swaps.text("Let the guide pick", Palette.ORANGE).icon(Icons.BLANK).action(action);
		}
		return swaps.blocks;
	}

	/** The usual gear of each combat style. A piece changed here changes everywhere. */
	private List<Page> sets(PlayerState state)
	{
		List<Page> pages = new ArrayList<>();
		if (state.gear == null || !state.gear.isAutomatic())
		{
			return pages;
		}
		state.gear.sets().forEach((set, picks) ->
		{
			String name = set.substring(0, 1).toUpperCase(Locale.ROOT) + set.substring(1);
			Page page = new Page(name, OwnPages.GROUP, Mark.NONE, "skill:" + (set.equals("melee") ? "Attack" : name)).heading("Click to Swap");
			for (Pick pick : picks)
			{
				String item = PackItem.itemName(pick.getToken());
				page.text(item, state.count(item) > 0 ? Palette.TEXT : Palette.RED).icon(data.itemIcon(item)).details(swaps(pick, state))
					.howTo(state.count(item) > 0 ? null : data.howToGet(List.of(item), 1, state));
			}
			page.heading("Play Style");
			for (PlayStyle style : PlayStyle.values())
			{
				boolean on = state.gear.getStyle() == style;
				page.text(style.toString(), on ? Palette.YELLOW : Palette.TEXT).icon(on ? "pick:on" : "pick:off").action("style:" + style.name());
			}
			pages.add(page);
		});
		return pages;
	}

	private List<Page> overview(PlayerState state, long now)
	{
		Page current = new Page("Right Now", null, Mark.NONE, "quest");
		if (state.questStep != null)
		{
			current.heading("Do This Now: " + state.questStep.getQuest()).text(state.questStep.getPart(), Palette.MUTED);
			state.questStep.getSteps().forEach(line -> current.text(line, Palette.YELLOW));
		}
		Topic next = nextStep(state);
		current.heading("Next Step");
		if (!state.setup.isComplete())
		{
			current.text("Answer three questions to get your route", Palette.ORANGE).icon("quest").action(GuideWindow.OPEN + SetupPages.TITLE);
		}
		else if (next == null)
		{
			current.text("Everything on this goal is done or set aside.", Palette.YELLOW);
		}
		else
		{
			current.text(next.title, Palette.YELLOW).icon(next.icon).action(GuideWindow.OPEN + next.title);
		}
		if (next != null && state.questStep == null)
		{
			next.body.forEach(line -> current.text(line, Palette.TEXT));
		}
		if (state.slayerTask != null && state.slayerLeft > 0)
		{
			current.heading("Slayer Task").bar(state.slayerTask, state.slayerSize - state.slayerLeft, state.slayerSize)
				.icon(data.monsterIcon(state.slayerTask));
		}
		progress.training(current, state);
		List<Timer> ready = timers(state).stream().filter(timer -> timer.isReady(now)).collect(Collectors.toList());
		if (!ready.isEmpty() || state.dailies.containsValue(true))
		{
			current.heading("Ready Now");
			ready.forEach(timer -> current.text(timer.getName(), Palette.YELLOW).icon(timer.getIcon()));
			state.dailies.forEach((name, left) -> current.text(left ? name : null, Palette.YELLOW));
		}
		current.heading("Your Account")
			.text(String.format("Total level %,d", state.totalLevel()), Palette.TEXT).icon("skill:Overall")
			.text(state.questPoints + " quest points", Palette.TEXT).icon("quest")
			.text(state.combatPoints + " combat achievement points", Palette.TEXT).icon("skill:Attack");
		if (!state.bankKnown && state.account != Account.ULTIMATE)
		{
			current.text("Open your bank once so the guide can check your items.", Palette.ORANGE);
		}

		List<Page> pages = new ArrayList<>(List.of(current, ready(state), timers(state, now), setup.goal(state), progress.skills(state),
			progress.skillGoals(state), progress.totalLevel(state), progress.places(state), cleanup.page(state)));
		// First until it is answered, and out of the way after that
		pages.add(state.setup.isComplete() ? pages.size() : 0, setup.questions(state));
		return pages;
	}

	/** The topics of a tab. The route, the training and the gear are picked for the player. */
	static List<Topic> topics(GuideData data, String tab, PlayerState state)
	{
		switch (tab)
		{
			case "Route":
				return new DiaryTracker(data).route(state.route.steps, state);
			case "Skilling":
				return state.route.training;
			case "Gear":
				return state.route.gear;
			case CluePages.TAB:
				return Stream.concat(data.topics(tab).stream(), CluePages.topics(data, state).stream()).collect(Collectors.toList());
			default:
				return data.topics(tab);
		}
	}

	private List<Topic> shown(Tab tab, PlayerState state)
	{
		List<Topic> topics = shown(topics(data, tab.name, state), tab.name);
		return tab.name.equals("Skilling") ? sessions.sorted(topics, state) : topics;
	}

	/** A list of steps or gear can be longer than what fits */
	static List<Topic> shown(List<Topic> topics, String tab)
	{
		return tab.equals("Gear") || tab.equals("Route") ? topics.stream().limit(SHOWN_STEPS).collect(Collectors.toList()) : topics;
	}

	private static boolean meets(List<String> rules, PlayerState state)
	{
		return rules.stream().allMatch(rule -> Requirement.check(rule, state).isMet());
	}

	private Master master(String role, PlayerState state)
	{
		return data.masters.stream().filter(master -> master.role.equals(role) && meets(master.rules, state)).findFirst().orElse(null);
	}

	static int slayerPay(int points, int task)
	{
		if (task < FIRST_PAID_TASK)
		{
			return 0;
		}
		return points * (task % 1000 == 0 ? 50 : task % 250 == 0 ? 35 : task % 100 == 0 ? 25 : task % 50 == 0 ? 15 : task % 10 == 0 ? 5 : 1);
	}

	private Page slayer(PlayerState state)
	{
		Page page = new Page("Right Now", null, Mark.NONE, "skill:Slayer");
		boolean onTask = state.slayerTask != null && state.slayerLeft > 0;
		page.heading("Current Task");
		if (onTask)
		{
			page.bar(state.slayerTask, state.slayerSize - state.slayerLeft, state.slayerSize)
				.icon(data.monsterIcon(state.slayerTask)).text(state.slayerLeft + " left", Palette.TEXT);
			Topic topic = data.slayerTopic(state.slayerTask);
			if (topic != null)
			{
				boolean any = topic.title.equals(GuideData.ANY_TASK);
				page.text(any ? topic.danger : topic.group + ": " + topic.body.get(0), any ? Palette.RED : Palette.YELLOW);
				getReady(page, Planner.SLAYER, any ? state.slayerTask : topic.title, state);
			}
		}
		else
		{
			page.text("No task right now.", Palette.TEXT);
		}
		page.text(String.format("%,d points, streak of %,d", state.slayerPoints, state.slayerStreak), Palette.TEXT);

		Master main = master("main", state);
		if (main != null)
		{
			Master tenth = master("tenth", state);
			int bonusTask = state.slayerStreak / 10 * 10 + 10;
			Master forBonus = tenth == null ? main : tenth;
			int next = state.slayerStreak + (onTask ? 2 : 1);
			Master go = next % 10 == 0 ? forBonus : main;
			page.heading("Slayer Master to Use").text(go.name, Palette.YELLOW).text(go.where + ".", Palette.TEXT).text(go.note, Palette.TEXT);
			page.bar("Task " + bonusTask + " pays " + slayerPay(forBonus.points, bonusTask) + " points", state.slayerStreak % 10, 10);
		}
		page.text(state.account.isHardcore() ? "Never take tasks from Krystilia. They are all in the Wilderness." : "Krystilia's tasks are all in the Wilderness.", state.account.isHardcore() ? Palette.RED : Palette.MUTED);
		page.text("Don't let Turael swap a task. It resets your streak.", Palette.MUTED);
		return page;
	}

	private Page slayerBlocks(PlayerState state)
	{
		Page page = new Page("Block List", null, Mark.NONE, data.itemIcon("Enchanted gem"));
		Master main = master("main", state);
		String planFor = data.blocks.isEmpty() ? "" : data.blocks.get(0).master;
		if (main != null && data.blocks.stream().noneMatch(block -> block.master.equals(main.name)))
		{
			page.text("None at " + main.name + ". Blocks don't move to the next master, so save your points for the Slayer helmet.", Palette.TEXT);
		}
		page.heading("Block at " + planFor + ", in Order");
		data.blocks.forEach(block -> page.text(block.task, Palette.YELLOW).icon(data.monsterIcon(block.task)).text(block.why + ".", Palette.TEXT));
		return page;
	}

	private Page slayerUnlocks(PlayerState state)
	{
		Page page = new Page("Unlocks", null, Mark.NONE, data.itemIcon("Slayer helmet"));
		for (Unlock unlock : data.unlocks)
		{
			if (state.slayerUnlocks.contains(unlock.id))
			{
				page.struck(unlock.name, true).icon(unlock.icon);
				continue;
			}
			page.bar(unlock.name, Math.min(state.slayerPoints, unlock.cost), unlock.cost).icon(unlock.icon).text(unlock.why, Palette.TEXT);
			unlock.rules.forEach(rule -> requirement(page, rule, state));
		}
		return page;
	}

	private static Topic nextStep(PlayerState state)
	{
		return state.route.steps.stream().findFirst().orElse(null);
	}

	static boolean isDone(Topic topic, PlayerState state)
	{
		if (!topic.doneWhen.isEmpty() && topic.doneWhen.stream().allMatch(rule -> Requirement.isDone(rule, state)))
		{
			return true;
		}
		return topic.done || topic.tasks.stream().anyMatch(task -> task.combatId >= 0)
			&& topic.tasks.stream().allMatch(task -> isDone(task, state));
	}

	private static boolean isDone(Task task, PlayerState state)
	{
		return task.done || task.combatId >= 0 && state.combatTasks.contains(task.combatId);
	}
}
