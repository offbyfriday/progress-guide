package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.Page.Block;
import com.progressguide.Page.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Before;
import org.junit.Test;

public class SidePagesTest
{
	private GuideData data;
	private GuideContent content;
	private PlayerState state;
	private Planner planner;

	@Before
	public void setUp() throws Exception
	{
		data = GuideData.load(new Gson());
		StepLibrary library = StepLibrary.load(new Gson());
		content = new GuideContent(data, library);
		planner = new Planner(data);
		state = Players.fresh(Account.HARDCORE);
		state.setup = Players.setup("gloves", Setup.Care.SAFE, Setup.Attention.SOME);
		Players.levels(state, 60);
		state.route = new RoutePicker(library).pick(state, state.setup);
	}

	private Page side(String pick)
	{
		planner.choose(pick);
		state.plan = planner.current(state);
		state.offers = planner.offers(state);
		return content.side.build(state);
	}

	private static List<String> headings(Page page)
	{
		return page.blocks.stream().filter(block -> block.getKind() == Kind.HEADING).map(Block::getText).collect(Collectors.toList());
	}

	@Test
	public void nothingSelectedOffersWhatMakesSense()
	{
		Page page = side(Planner.OFF);
		assertEquals("Nothing Selected", page.title);
		assertNull(page.close);
		assertTrue(headings(page).contains("Next on Your Route"));
		assertTrue(page.blocks.stream().anyMatch(block -> block.getAction() != null && block.getAction().startsWith("plan:topic:Route/")));
	}

	@Test
	public void everyActivityThatCanBeSelectedShowsThere()
	{
		List<String> picks = new ArrayList<>();
		for (String tab : List.of("Route", "Skilling", "Slayer", "Gear", "Drops"))
		{
			Planner.topics(data, tab, state).stream().filter(topic -> !GuideContent.isDone(topic, state) && Loadout.has(topic))
				.forEach(topic -> picks.add(Planner.key(tab, topic)));
		}
		data.bosses.stream().filter(boss -> data.bossGuide(boss.name) != null).forEach(boss -> picks.add(Planner.BOSS + boss.name));
		data.diaries.forEach(region -> region.levels.forEach(level ->
		{
			for (int i = 0; i < level.tasks.size(); i++)
			{
				if (!DiaryPages.isDone(level.tasks.get(i), state))
				{
					picks.add(Planner.key(region.name + " " + level.tier, i));
				}
			}
		}));
		state.quests.keySet().forEach(quest -> picks.add(Planner.LATER + quest));
		assertTrue(picks.size() > 700);
		for (String pick : picks)
		{
			Page page = side(pick);
			assertNotNull(pick, state.plan);
			assertEquals(pick, state.plan.title, page.title);
			assertEquals(pick, "plan:off", page.close);
			List<String> headings = headings(page);
			assertFalse(pick, headings.isEmpty());
			assertEquals(pick, headings.stream().distinct().count(), headings.size());
			if (state.plan.danger != null)
			{
				assertEquals(pick, state.plan.danger, page.blocks.get(0).getText());
			}
			page.blocks.stream().filter(block -> block.getKind() == Kind.HEADING).forEach(block -> assertFalse(pick, block.getDetails().isEmpty()));
		}
	}

	@Test
	public void theLiveStepOfAQuestComesFirst()
	{
		state.questStep = new QuestStepInfo("Cook's Assistant", null, List.of("Talk to the Cook."), List.of(), List.of(), List.of());
		state.questItems = List.of(Loadout.Entry.item("Egg", List.of("Egg"), 1));
		Page page = side(Planner.QUEST);
		assertEquals("Cook's Assistant", page.title);
		assertEquals(List.of("Do This Now", "Not in Your Bank"), headings(page).subList(0, 2));
		Block now = page.blocks.stream().filter(block -> "Do This Now".equals(block.getText())).findFirst().orElseThrow();
		assertTrue(now.isOpen());
		assertEquals("Talk to the Cook.", now.getDetails().get(0).getText());
	}

	@Test
	public void aSlayerTaskShowsHowManyAreLeft()
	{
		state.slayerTask = "Blue Dragons";
		state.slayerLeft = 40;
		state.slayerSize = 100;
		Page page = side(Planner.SLAYER);
		Block bar = page.blocks.stream().filter(block -> block.getKind() == Kind.BAR).findFirst().orElseThrow();
		assertEquals(60, bar.getHave());
		assertEquals(100, bar.getNeed());
	}
}
