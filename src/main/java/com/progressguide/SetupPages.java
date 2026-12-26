package com.progressguide;

import com.progressguide.Page.Mark;
import com.progressguide.Setup.Attention;
import com.progressguide.Setup.Care;
import com.progressguide.StepLibrary.Deaths;
import com.progressguide.StepLibrary.Goal;
import com.progressguide.StepLibrary.Step;
import lombok.RequiredArgsConstructor;

/**
 * The questions the route is made from, and the pages that follow from the kind of account.
 */
@RequiredArgsConstructor
class SetupPages
{
	static final String SET_ASIDE = "Set Aside";
	static final String TITLE = "Your Setup";
	private static final String CHOOSE = "setup:";

	private final StepLibrary library;

	Page questions(PlayerState state)
	{
		Setup setup = state.setup;
		Page page = new Page(TITLE, null, setup.isComplete() ? Mark.NONE : Mark.NEXT, "skill:Overall");
		page.text(setup.isComplete() ? "Change an answer any time. Your route follows." : "Answer three questions and the guide makes your route.", Palette.YELLOW);
		if (setup.isComplete())
		{
			page.text("Show My Route", Palette.ORANGE).icon("quest").action("route:");
		}

		page.heading("What Is Your Main Goal?");
		for (Goal goal : library.goals)
		{
			if (state.member || goal.free)
			{
				pick(page, goal.name, goal.id.equals(setup.goal), "goal=" + goal.id, goal.about);
			}
		}
		page.heading("How Careful Should the Guide Be?");
		for (Care care : Care.values())
		{
			pick(page, care.title, care == setup.care, "care=" + care.name(), care.about);
		}
		page.heading("How Closely Do You Want to Watch?");
		for (Attention attention : Attention.values())
		{
			pick(page, attention.title, attention == setup.attention, "attention=" + attention.name(), null);
		}

		page.heading("Your Account").text(state.account.title + (state.member ? "" : ", free to play"), Palette.TEXT);
		page.text("The guide reads this from the game.", Palette.MUTED);
		Page others = new Page("", null, Mark.NONE, null);
		pick(others, "What the game says", setup.as == null, "as=", null);
		for (Account account : Account.values())
		{
			pick(others, account.title, account == setup.as, "as=" + account.name(), null);
		}
		page.text(setup.as == null ? "Plan as another account type" : "Planning as: " + setup.as.title, setup.as == null ? Palette.ORANGE : Palette.YELLOW)
			.details(others.blocks);

		if (!setup.skipped.isEmpty())
		{
			skipped(page.heading("Set Aside"), setup);
		}
		return page;
	}

	/** The steps the player answered "Not Now" to, or null when there are none */
	Page setAside(Setup setup)
	{
		return setup.skipped.isEmpty() ? null : skipped(new Page(SET_ASIDE, "Not Now", Mark.NONE, null), setup);
	}

	private Page skipped(Page page, Setup setup)
	{
		page.text("Click one to put it back on your route.", Palette.MUTED);
		for (String id : setup.skipped)
		{
			Step step = library.step(id);
			page.text(step != null ? step.title : id.replace("train:", "Train "), Palette.ORANGE).icon(step == null ? "skill:" + id.replace("train:", "") : step.icon)
				.action(CHOOSE + "skip=" + id);
		}
		return page.text("Bring Back All", Palette.YELLOW).icon(Icons.BLANK).action(CHOOSE + "restore=all");
	}

	private static void pick(Page page, String text, boolean on, String choice, String about)
	{
		page.text(text, on ? Palette.YELLOW : Palette.TEXT).icon(on ? "pick:on" : "pick:off").action(CHOOSE + choice);
		if (about != null)
		{
			page.text(about, Palette.MUTED).icon(Icons.BLANK);
		}
	}

	/** What stands on the route before the questions are answered, and when nothing is left */
	Page empty(PlayerState state)
	{
		if (!state.setup.isComplete())
		{
			return questions(state);
		}
		Page page = new Page("Nothing Left Here", null, Mark.NONE, "quest")
			.text("Everything on this goal is done or set aside.", Palette.YELLOW);
		Goal goal = library.goal(state.setup.goal);
		Goal then = goal == null ? null : library.goal(goal.then);
		if (then != null && (state.member || then.free))
		{
			page.text("Go On With " + then.name, Palette.ORANGE).icon(then.icon).action("setup:goal=" + then.id);
		}
		page.text("Pick Another Goal", Palette.ORANGE).icon(then == null ? null : Icons.BLANK).action(GuideWindow.OPEN + TITLE);
		return state.setup.skipped.isEmpty() ? page : page.text("See what you set aside", Palette.ORANGE).action(GuideWindow.OPEN + SET_ASIDE);
	}

	/** How far along the goal is */
	Page goal(PlayerState state)
	{
		Page page = new Page("Your Goal", null, Mark.NONE, "quest");
		Goal goal = library.goal(state.setup.goal);
		if (goal == null)
		{
			return page.text("Pick a goal first", Palette.ORANGE).action(GuideWindow.OPEN + TITLE);
		}
		page.text(goal.name, Palette.YELLOW).icon(goal.icon).text(goal.about, Palette.TEXT);
		if (state.route.total > 0)
		{
			page.bar("Steps done, with everything they need", state.route.done, state.route.total);
		}
		long reached = state.route.skillGoals.stream().filter(want -> state.level(want.skill) >= want.level).count();
		if (!state.route.skillGoals.isEmpty())
		{
			page.bar("Skills at the level you need", (int) reached, state.route.skillGoals.size());
		}
		return page;
	}

	/** Which deaths are safe. Null for accounts that have no status to lose. */
	Page deaths(PlayerState state)
	{
		if (!state.account.isHardcore())
		{
			return null;
		}
		Deaths deaths = library.deaths;
		boolean solo = state.account == Account.HARDCORE;
		Page page = new Page("Safe and Unsafe Deaths", null, Mark.NONE, "skill:Hitpoints");
		page.heading("Safe Deaths for You");
		deaths.everyone.forEach(place -> page.text(place, Palette.TEXT));
		if (solo)
		{
			deaths.solo.forEach(place -> page.text(place, Palette.TEXT));
		}
		page.heading(solo ? "You Lose Hardcore Status Here" : "These Count Against Your Group");
		deaths.unsafe.forEach(place -> page.text(place, Palette.RED));
		if (!solo)
		{
			page.text("Safe only for a solo hardcore, not for you:", Palette.RED);
			deaths.solo.forEach(place -> page.text(place, Palette.RED));
		}
		return page;
	}
}
