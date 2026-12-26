package com.progressguide;

import com.progressguide.GuideData.DiaryTask;
import com.progressguide.GuideData.Topic;
import com.progressguide.Page.Block;
import com.progressguide.Page.Kind;
import com.progressguide.Page.Mark;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * The page in RuneLite's sidebar: whatever is switched on in the guide, from what to take to how it is done.
 */
@RequiredArgsConstructor
class SidePages
{
	/** Sections that start closed */
	private static final Set<String> CLOSED = Set.of("On You", "Recommended", "Rewards");

	private final GuideData data;
	private final GuideContent content;

	static Page message(String text)
	{
		return new Page("", null, Mark.NONE, null).text(text, Palette.TEXT);
	}

	Page build(PlayerState state)
	{
		Loadout plan = state.plan;
		if (plan == null && state.diaryStep != null)
		{
			Page page = new Page(state.diaryStep.getQuest(), null, Mark.NONE, null);
			page.close = "plan:" + Planner.OFF;
			content.follow.show(page, state.diaryStep);
			return page;
		}
		if (plan == null)
		{
			Page page = new Page("Nothing Selected", null, Mark.NONE, null);
			if (!state.setup.isComplete())
			{
				page.text("Answer Three Questions to Get Your Route", Palette.ORANGE).icon("quest").action(GuideWindow.OPEN + SetupPages.TITLE);
			}
			page.blocks.addAll(content.ready(state).blocks);
			return page;
		}
		Page page = new Page(plan.title, null, Mark.NONE, plan.icon);
		page.close = "plan:" + Planner.OFF;
		page.text(plan.danger, plan.safe ? Palette.GREEN : Palette.RED).text(plan.warning, Palette.RED);
		if (plan.own != null)
		{
			String name = plan.own.name;
			page.text(plan.pick.startsWith(Planner.OWN) ? "Change This Loadout" : "Your Loadout: " + name, Palette.ORANGE).icon(Icons.BLANK).action(OwnPages.open(name));
		}

		String quest = quest(plan.pick, state);
		Page about = new Page("", null, Mark.NONE, null);
		if (quest != null)
		{
			content.questing.about(about, quest, state.planGuide, state);
		}
		else
		{
			about(about, plan.pick, state);
		}
		// What to do now comes before what to take, and everything else after it
		int rest = next(about.blocks);
		page.blocks.addAll(about.blocks.subList(0, rest));
		content.packing(page, state);
		page.blocks.addAll(about.blocks.subList(rest, about.blocks.size()));
		List<Loadout> others = state.offers.stream().filter(offer -> !offer.title.equals(plan.title)).collect(Collectors.toList());
		if (!others.isEmpty())
		{
			page.heading("Switch To");
			others.forEach(offer -> page.text(offer.title, Palette.ORANGE).icon(offer.icon).action("plan:" + offer.pick));
		}
		fold(page, plan.danger);
		return page;
	}

	/** The quest a pick stands for, or null */
	private static String quest(String pick, PlayerState state)
	{
		return pick.startsWith(Planner.LATER) ? pick.substring(Planner.LATER.length())
			: pick.equals(Planner.QUEST) && state.questStep != null ? state.questStep.getQuest() : null;
	}

	/** Where the part about the current step ends */
	private static int next(List<Block> blocks)
	{
		Set<String> now = Set.of("Do This Now", "If You Already Did That", "Needed for This Step", "Coming Up");
		for (int i = 0; i < blocks.size(); i++)
		{
			if (blocks.get(i).getKind() == Kind.HEADING && !now.contains(blocks.get(i).getText()))
			{
				return i;
			}
		}
		return blocks.size();
	}

	private void about(Page page, String pick, PlayerState state)
	{
		int slash = pick.indexOf('/');
		String diary = content.follow.diary(pick);
		if (diary != null && state.diaryStep != null)
		{
			content.follow.show(page, state.diaryStep);
			page.heading("The Whole Diary").text(state.diaryStep.getPart(), Palette.YELLOW).text("Open the Full Diary", Palette.ORANGE).icon(Icons.BLANK).action(GuideWindow.OPEN + diary);
		}
		if (pick.startsWith(Planner.BOSS))
		{
			content.bosses.about(page, pick.substring(Planner.BOSS.length()), state);
		}
		else if (pick.startsWith(Planner.TASK))
		{
			String level = pick.substring(Planner.TASK.length(), slash);
			DiaryTask task = data.diaries.stream().flatMap(region -> region.levels.stream()
				.filter(one -> level.equals(region.name + " " + one.tier))).findFirst().orElseThrow().tasks.get(Integer.parseInt(pick.substring(slash + 1)));
			content.diaries.about(page, task, state);
		}
		else if (pick.equals(Planner.SLAYER))
		{
			page.bar(state.slayerTask, state.slayerSize - state.slayerLeft, state.slayerSize).icon(data.monsterIcon(state.slayerTask));
			topic(page, data.slayerTopic(state.slayerTask), state);
		}
		else if (pick.startsWith(Planner.TOPIC))
		{
			Planner.topics(data, pick.substring(Planner.TOPIC.length(), slash), state).stream()
				.filter(topic -> topic.title.equals(pick.substring(slash + 1))).findFirst().ifPresent(topic -> topic(page, topic, state));
		}
	}

	private void topic(Page page, Topic topic, PlayerState state)
	{
		content.somethingElse(page, topic);
		content.quests(page, topic, state);
		if (topic.quests.isEmpty())
		{
			page.heading("What to Do");
		}
		if (topic.subtitle != null && topic.subtitle.startsWith("You get: ") || !content.skillLevels(page, topic.subtitle, state))
		{
			page.text(topic.subtitle, Palette.YELLOW);
		}
		topic.body.forEach(line -> page.text(line, Palette.TEXT));
		content.place(page, topic, state);
		if (topic.tip != null)
		{
			page.heading("Tip").text(topic.tip, Palette.TEXT);
		}
	}

	/** Puts what follows each heading under it, to open and close. Headings with the same name become one. */
	private static void fold(Page page, String danger)
	{
		List<Block> top = new ArrayList<>();
		Map<String, List<Block>> sections = new LinkedHashMap<>();
		List<Block> into = top;
		for (Block block : page.blocks)
		{
			if (block.getKind() == Kind.HEADING)
			{
				into = sections.computeIfAbsent(block.getText(), key -> new ArrayList<>());
			}
			// The danger is the first line already, and a quest and its route can bring the same remark
			else if (block.getKind() != Kind.TEXT || block == page.blocks.get(0)
				|| into.stream().noneMatch(line -> block.getText().equals(line.getText())) && (danger == null || !block.getText().endsWith(danger)))
			{
				into.add(block);
			}
		}
		page.blocks.clear();
		page.blocks.addAll(top);
		sections.forEach((heading, blocks) ->
		{
			if (!blocks.isEmpty())
			{
				page.heading(heading).details(blocks);
				if (!CLOSED.contains(heading))
				{
					page.open();
				}
			}
		});
	}
}
