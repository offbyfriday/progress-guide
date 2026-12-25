package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.QuestLibrary.Branch;
import com.progressguide.QuestLibrary.Check;
import com.progressguide.QuestLibrary.Data;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.Quest;
import org.junit.Before;
import org.junit.Test;

public class QuestLibraryTest
{
	private static final Set<String> KINDS = Set.of("varbit", "varp", "item", "worn", "carried", "free", "zone", "not zone", "npc", "skill",
		"instance", "all", "any", "none", "not all", "count", "unknown", "no");

	private QuestLibrary quests;

	@Before
	public void setUp() throws Exception
	{
		quests = QuestLibrary.load(new Gson());
	}

	@Test
	public void questsHaveTheNamesTheGameUses()
	{
		Set<String> names = Arrays.stream(Quest.values()).map(Quest::getName).collect(Collectors.toSet());
		assertTrue(names.containsAll(quests.names()));
		assertTrue(quests.names().size() > 210);
	}

	@Test
	public void everyGuideIsComplete()
	{
		PlayerState state = Players.fresh(Account.HARDCORE);
		for (String name : quests.names())
		{
			QuestGuide guide = quests.guide(name, state);
			assertFalse(name, guide.getParts().isEmpty());
			assertNotNull(name, guide.getDifficulty());
		}
		assertNull(quests.guide("Nothing", state));
	}

	/** Everything in the file points at other things in it by number */
	@Test
	public void everyNumberPointsAtSomething()
	{
		for (String name : quests.names())
		{
			Data data = quests.find(name);
			assertFalse(name, data.stages.isEmpty());
			data.stages.values().forEach(node -> node(name, data, node));
			data.branches.forEach(branches -> branches.forEach(branch -> node(name, data, branch.then)));
			data.branches.stream().flatMap(List::stream).map(branch -> branch.when).filter(when -> when != -1).forEach(when -> assertNotNull(data.checks.get(when)));
			data.stepNeeds.stream().filter(need -> need.met != -1).forEach(need -> assertNotNull(data.checks.get(need.met)));
			for (QuestLibrary.Step step : data.steps)
			{
				step.text.forEach(data.texts::get);
				step.needs.forEach(data.stepNeeds::get);
				assertTrue(name, step.part == -1 || step.step < data.parts.get(step.part).steps.size());
			}
			for (Check check : data.checks)
			{
				assertTrue(name + " " + check.kind, KINDS.contains(check.kind));
				Arrays.stream(check.of).forEach(data.checks::get);
			}
		}
	}

	private static void node(String name, Data data, int node)
	{
		if (node < 0)
		{
			assertNotNull(name, data.steps.get(-1 - node));
		}
		else
		{
			assertFalse(name, data.branches.get(node).isEmpty());
		}
	}

	@Test
	public void theLastBranchTakesWhateverIsLeft()
	{
		for (String name : quests.names())
		{
			for (List<Branch> branches : quests.find(name).branches)
			{
				assertEquals(name, -1, branches.get(branches.size() - 1).when);
			}
		}
	}

	@Test
	public void readyFollowsLevelsAndQuests()
	{
		PlayerState state = Players.fresh(Account.HARDCORE);
		Map<String, Boolean> ready = quests.ready(state);
		assertTrue(ready.get("Cook's Assistant"));
		assertFalse(ready.get("Dragon Slayer II"));
	}
}
