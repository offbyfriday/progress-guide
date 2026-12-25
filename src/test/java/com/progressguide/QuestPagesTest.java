package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.Page.Mark;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Before;
import org.junit.Test;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;

public class QuestPagesTest
{
	private final PlayerState state = Players.fresh(Account.HARDCORE);
	private final List<String> actions = new ArrayList<>();
	private GuideData data;
	private StepLibrary library;
	private GuideWindow window;

	@Before
	public void setUp() throws IOException
	{
		data = GuideData.load(new Gson());
		library = StepLibrary.load(new Gson());
		for (Quest quest : Quest.values())
		{
			state.quests.put(quest.getName(), QuestState.NOT_STARTED);
		}
		state.setup = Players.setup("gloves", Setup.Care.SAFE, Setup.Attention.SOME);
		state.guides = state.quests.keySet();
		state.loggedIn = true;
		window = new GuideWindow(new Icons(id -> null), new HashMap<>(), actions::add);
		window.setPosition(new Point(0, 0));
		window.setVisible(true);
	}

	private static QuestStepInfo step(String quest)
	{
		return new QuestStepInfo(quest, null, List.of("Talk to someone."), List.of(), List.of(), List.of());
	}

	private Map<String, List<Page>> build()
	{
		state.route = new RoutePicker(library).pick(state, state.setup);
		Map<String, List<Page>> tabs = new GuideContent(data, library).build(state, 0);
		window.setTabs(tabs);
		draw();
		return tabs;
	}

	private void draw()
	{
		window.draw(new BufferedImage(GuideWindow.WIDTH, GuideWindow.HEIGHT, BufferedImage.TYPE_INT_RGB).createGraphics());
	}

	private void click(int x, int y)
	{
		window.press(new Point(x, y));
		window.release();
		draw();
	}

	private List<String> searches()
	{
		return actions.stream().filter(action -> action.startsWith("search:")).collect(Collectors.toList());
	}

	private static List<String> actions(Page page)
	{
		return page.blocks.stream().map(Page.Block::getAction).filter(action -> action != null).collect(Collectors.toList());
	}

	private Page quest(String name)
	{
		state.openQuest = name;
		return build().get(QuestPages.TAB).stream().filter(page -> page.title.equals(name)).findFirst().orElseThrow();
	}

	@Test
	public void everyQuestIsListedOnce()
	{
		List<String> titles = build().get(QuestPages.TAB).stream().map(page -> page.title).sorted().collect(Collectors.toList());
		assertEquals(state.quests.keySet().stream().sorted().collect(Collectors.toList()), titles);
	}

	@Test
	public void questsAreGroupedByWhatThePlayerCanDo()
	{
		state.quests.put("Cook's Assistant", QuestState.FINISHED);
		state.quests.put("The Restless Ghost", QuestState.IN_PROGRESS);
		state.questReady = Map.of("Dragon Slayer II", false, "Sheep Shearer", true);
		assertEquals("Completed", quest("Cook's Assistant").group);
		assertEquals("In Progress", quest("The Restless Ghost").group);
		assertEquals("Not Ready Yet", quest("Dragon Slayer II").group);
		assertEquals("You Can Start", quest("Sheep Shearer").group);
		assertEquals("Next on Your Route", quest("Plague City").group);
	}

	@Test
	public void aFollowedQuestCanBeStoppedOrSwitched()
	{
		state.questStep = step("Cook's Assistant");
		Page route = build().get("Route").stream().filter(page -> page.mark == Mark.NEXT).findFirst().orElseThrow();
		assertTrue(actions(route).contains(GuideContent.STOP));
		assertFalse(actions(route).contains("follow:Cook's Assistant"));
		assertTrue(actions(route).contains(QuestPages.open("Cook's Assistant")));

		Page quest = quest("Cook's Assistant");
		assertEquals("Following Now", quest.group);
		assertTrue(actions(quest).contains(GuideContent.STOP));
	}

	@Test
	public void aFollowedQuestOutsideTheRouteCanBeStopped()
	{
		state.questStep = step("Cook's Assistant");
		assertTrue(actions(build().get("Route").get(0)).contains(GuideContent.STOP));
	}

	@Test
	public void stoppingTheQuestTurnsItsPlanOffOnly()
	{
		Planner planner = new Planner(data);
		state.questStep = step("Wanted!");
		planner.observe(state);
		assertTrue(planner.save().startsWith(Planner.QUEST));
		planner.stopQuest();
		assertTrue(planner.save().startsWith(Planner.OFF));
		// The same quest counts as new when it is picked again
		planner.observe(state);
		assertTrue(planner.save().startsWith(Planner.QUEST));

		planner.choose("topic:Skilling/Motherlode Mine");
		planner.stopQuest();
		assertTrue(planner.save().startsWith("topic:Skilling/Motherlode Mine"));
	}

	@Test
	public void searchFindsNamesAndInitials()
	{
		assertTrue(QuestPages.matches("Dragon Slayer II", "ds2"));
		assertTrue(QuestPages.matches("Recipe for Disaster - Evil Dave", "rfd"));
		assertTrue(QuestPages.matches("Cook's Assistant", "cooks a"));
		assertTrue(QuestPages.matches("Witch's House", "witch's"));
		assertFalse(QuestPages.matches("Cook's Assistant", "dragon"));
	}

	@Test
	public void theHalvesAndTheSearchBarWork()
	{
		build();
		window.open("Route", "");
		draw();
		click(140, 80);
		assertTrue(window.isOpen(QuestPages.TAB));
		assertFalse(window.isTyping());
		click(60, 104);
		assertTrue(window.isTyping());

		assertEquals(List.of(GuideWindow.START_SEARCH), searches());
		window.setSearch("ds2");
		draw();
		window.openFirstFound();
		assertEquals("Dragon Slayer II", window.openTitle());
		assertFalse(window.isTyping());

		click(50, 80);
		assertTrue(window.isOpen("Route"));
	}

	@Test
	public void typingStopsWithAClickAnywhereElse()
	{
		build();
		window.open(QuestPages.TAB, "Wanted!");
		draw();
		click(60, 104);
		assertTrue(window.isTyping());
		click(400, 300);
		assertFalse(window.isTyping());
		assertEquals(List.of(GuideWindow.START_SEARCH, GuideWindow.END_SEARCH), searches());
		click(60, 104);
		window.setVisible(false);
		window.setVisible(true);
		assertFalse(window.isTyping());
	}

	@Test
	public void aClickThatChangesThingsKeepsThePageOpen()
	{
		state.questStep = step("Cook's Assistant");
		build();
		window.open("Route", "");
		draw();
		assertEquals("Cook's Assistant", window.openTitle());
		for (int y = 100; y < 300 && !actions.contains(GuideContent.STOP); y += 4)
		{
			actions.clear();
			click(300, y);
		}
		assertTrue(actions.contains(GuideContent.STOP));
		state.questStep = null;
		build();
		assertEquals("Cook's Assistant", window.openTitle());
	}
}
