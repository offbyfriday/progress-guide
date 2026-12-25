package com.progressguide;

import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Skill;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.timetracking.SummaryState;
import net.runelite.client.plugins.timetracking.Tab;
import net.runelite.client.plugins.timetracking.TimeTrackingPlugin;
import net.runelite.client.plugins.timetracking.farming.FarmingTracker;
import net.runelite.client.plugins.xptracker.XpTrackerService;

/**
 * Reads what RuneLite's own Time Tracking and XP Tracker plugins have worked out.
 */
@Slf4j
class PluginLinks
{
	private static final List<Tab> PATCHES = List.of(Tab.HERB, Tab.ALLOTMENT, Tab.FLOWER, Tab.TREE, Tab.FRUIT_TREE,
		Tab.BUSH, Tab.HOPS, Tab.GRAPE, Tab.SPECIAL);

	private final PluginManager pluginManager;
	private final XpTrackerService xpTracker;
	private boolean warned;

	@Inject
	private PluginLinks(PluginManager pluginManager, XpTrackerService xpTracker)
	{
		this.pluginManager = pluginManager;
		this.xpTracker = xpTracker;
	}

	void read(PlayerState state)
	{
		for (Skill skill : Skill.values())
		{
			int hour = xpTracker.getXpHr(skill);
			if (hour > 0)
			{
				state.xpHour.put(skill.getName(), hour);
			}
		}
		try
		{
			state.patches = patches();
		}
		catch (RuntimeException e)
		{
			if (!warned)
			{
				warned = true;
				log.warn("Farming patches could not be read", e);
			}
		}
	}

	private List<Timer> patches()
	{
		List<Timer> timers = new ArrayList<>();
		pluginManager.getPlugins().stream()
			.filter(plugin -> plugin instanceof TimeTrackingPlugin && pluginManager.isPluginActive(plugin)).findFirst()
			.map(plugin -> plugin.getInjector().getInstance(FarmingTracker.class))
			.ifPresent(tracker -> PATCHES.forEach(tab ->
			{
				SummaryState summary = tracker.getSummary(tab);
				if (summary == SummaryState.COMPLETED || summary == SummaryState.IN_PROGRESS)
				{
					long at = summary == SummaryState.COMPLETED ? 0 : tracker.getCompletionTime(tab);
					timers.add(new Timer(tab.getName(), "item:" + tab.getItemID(), at));
				}
			}));
		return timers;
	}
}
