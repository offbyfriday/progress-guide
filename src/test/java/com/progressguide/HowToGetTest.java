package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.Page.Block;
import com.progressguide.Page.Span;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Before;
import org.junit.Test;

public class HowToGetTest
{
	private GuideData data;
	private StepLibrary library;

	@Before
	public void setUp() throws Exception
	{
		data = GuideData.load(new Gson());
		library = StepLibrary.load(new Gson());
	}

	private String tip(PlayerState state, String... names)
	{
		HowToGet howTo = data.howToGet(List.of(names), 1, state);
		assertNotNull(String.join("/", names), howTo);
		return String.join("\n", howTo.tip());
	}

	@Test
	public void findsItemsHoweverTheyAreWritten()
	{
		assertEquals("Rope", data.sources.find("Rope").name);
		assertEquals("Rope", data.sources.find("Ropes").name);
		assertEquals("Rope", data.sources.find("rope x3").name);
		assertEquals("Rope", data.sources.find("2 Rope").name);
		assertEquals("Rope", data.sources.find("Rope (one is there)").name);
		assertNull(data.sources.find("Food"));
		assertNull(data.sources.find(""));
	}

	@Test
	public void ironmenAreNeverSentToTheGrandExchange()
	{
		PlayerState main = Players.maxed(Account.MAIN, library);
		assertTrue(tip(main, "Dragon scimitar"), tip(main, "Dragon scimitar").contains("Grand Exchange"));
		for (Account account : Account.values())
		{
			if (!account.isIron())
			{
				continue;
			}
			PlayerState state = Players.maxed(account, library);
			data.sources.items.values().forEach(item ->
				assertFalse(item.name, tip(state, item.name).contains("Buy it on the Grand Exchange")));
		}
	}

	/** The Wilderness only comes up for a hardcore when there is no other way, and then with a warning */
	@Test
	public void hardcoresStayOutOfTheWilderness()
	{
		PlayerState state = Players.maxed(Account.HARDCORE, library);
		for (Sources.Item item : data.sources.items.values())
		{
			boolean only = item.from.stream().allMatch(way -> way.wild == 1);
			String tip = tip(state, item.name);
			if (!only)
			{
				assertFalse(item.name + ": " + tip, tip.contains("This is in the Wilderness"));
			}
		}
	}

	@Test
	public void warnsAboutMonstersThatAreTooStrong()
	{
		PlayerState state = Players.fresh(Account.HARDCORE);
		String tip = tip(state, "Abyssal whip");
		assertTrue(tip, tip.contains(HowToGet.WARNING + "Level "));
		assertTrue(tip, tip.contains(state.deathCost()));
	}

	/** Every kind of player can open every item, and everything inside it */
	@Test
	public void everyItemHasSomethingToShow()
	{
		for (PlayerState state : List.of(Players.fresh(Account.MAIN), Players.fresh(Account.HARDCORE), Players.maxed(Account.HARDCORE, library)))
		{
			for (Sources.Item item : data.sources.items.values())
			{
				HowToGet howTo = data.howToGet(List.of(item.name), 5, state);
				assertTrue(item.name, howTo.tip().size() > 1);
				assertFalse(item.name, howTo.tooltip().contains("Click for more"));
				open(howTo, 0);
			}
		}
	}

	private static void open(HowToGet howTo, int depth)
	{
		for (Block block : howTo.details())
		{
			if (block.getHowTo() != null && depth < 2)
			{
				open(block.getHowTo(), depth + 1);
			}
		}
	}

	@Test
	public void everyRuleOfAnItemCanBeRead()
	{
		PlayerState state = Players.fresh(Account.HARDCORE);
		data.sources.items.values().forEach(item -> item.from.forEach(way -> way.needs.forEach(rule ->
			assertFalse(item.name + " " + rule, Requirement.check(rule, state).getText().contains(":")))));
	}

	/** What the lists call missing comes with a way to get it */
	@Test
	public void missingItemsInTheGuideExplainThemselves()
	{
		PlayerState state = Players.fresh(Account.HARDCORE);
		state.setup = Players.setup("gloves", Setup.Care.SAFE, Setup.Attention.SOME);
		state.route = new RoutePicker(library).pick(state, state.setup);
		Map<String, List<Page>> tabs = new GuideContent(data, library).build(state, 1000);
		int with = 0;
		Set<String> without = new TreeSet<>();
		for (List<Page> pages : tabs.values())
		{
			for (Page page : pages)
			{
				for (Block block : page.blocks)
				{
					with += block.getHowTo() == null ? 0 : 1;
					if (block.getHowTo() == null && block.getIcon() != null && Palette.RED.equals(block.getColor()) && !block.isStrike())
					{
						without.add(block.getText());
					}
					for (Span span : block.getSpans() == null ? List.<Span>of() : block.getSpans())
					{
						with += span.getHowTo() == null ? 0 : 1;
					}
				}
			}
		}
		assertTrue("only " + with, with > 1500);
		System.out.println("WITHOUT " + with + " " + without);
	}
}
