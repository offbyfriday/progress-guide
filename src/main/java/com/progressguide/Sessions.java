package com.progressguide;

import com.progressguide.GuideData.Topic;
import com.progressguide.StepLibrary.Session;
import com.progressguide.StepLibrary.Stock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * Whether the bank holds enough to cook, fletch or smith for an hour. Until it does, an ironman is better off
 * gathering. Accounts that can trade buy what they need, so they never have to wait.
 */
@RequiredArgsConstructor
class Sessions
{
	/** Side menu heading for what has to wait */
	static final String WAITING = "Save Up First";
	private static final int HOUR = 60;

	private final StepLibrary library;

	/** What this way to train uses up. Null when it doesn't need saving up, or when the bank isn't known yet. */
	Session of(String way, PlayerState state)
	{
		return find(state).stream().filter(session -> session.ways.contains(way)).findFirst().orElse(null);
	}

	/** What this way to train brings in for later */
	Session filledBy(String way, PlayerState state)
	{
		return find(state).stream().filter(session -> session.fill.contains(way)).findFirst().orElse(null);
	}

	private List<Session> find(PlayerState state)
	{
		return state.bankKnown && state.account.isIron() ? library.sessions : List.of();
	}

	/** The things worth using at this level that the player has. Small fry from long ago doesn't count. */
	static List<Stock> worth(Session session, PlayerState state)
	{
		int level = state.level(session.skill);
		int lowest = Math.min(level - session.span, session.cap);
		return session.items.stream().filter(item -> item.level <= level && (item.always || item.level >= lowest) && state.count(item.name) > 0)
			.sorted(Comparator.comparingInt((Stock item) -> item.level).reversed()).collect(Collectors.toList());
	}

	static int have(Session session, PlayerState state)
	{
		return worth(session, state).stream().mapToInt(item -> state.count(item.name)).sum();
	}

	static boolean isReady(Session session, PlayerState state)
	{
		return have(session, state) >= session.hour;
	}

	boolean isWaiting(Topic topic, PlayerState state)
	{
		Session session = of(way(topic), state);
		return session != null && !isReady(session, state);
	}

	private static String way(Topic topic)
	{
		return topic.way == null ? topic.title : topic.way;
	}

	/** Everything that can be done now first, and what has to wait at the end */
	List<Topic> sorted(List<Topic> topics, PlayerState state)
	{
		List<Topic> sorted = topics.stream().filter(topic -> !isWaiting(topic, state)).collect(Collectors.toCollection(ArrayList::new));
		topics.stream().filter(topic -> isWaiting(topic, state)).forEach(sorted::add);
		return sorted;
	}

	/** Which sessions are ready, for whoever keeps something that depends on it */
	List<String> ready(PlayerState state)
	{
		return find(state).stream().filter(session -> isReady(session, state)).map(session -> session.name).collect(Collectors.toList());
	}

	/** How much is saved up, on the page that uses it and on the pages that gather it */
	void show(Page page, Topic topic, List<Topic> others, PlayerState state)
	{
		Session uses = of(way(topic), state);
		Session fills = filledBy(way(topic), state);
		Session session = uses != null ? uses : fills;
		if (session == null)
		{
			return;
		}
		int have = have(session, state);
		boolean ready = have >= session.hour;
		page.heading(uses != null ? "Enough for an Hour" : "Saving Up for Later").bar(session.name, have, session.hour);
		page.text(worth(session, state).stream().map(item -> String.format("%,d %s", state.count(item.name), item.name.toLowerCase(Locale.ROOT))).collect(Collectors.joining(", ")), Palette.MUTED);
		page.text(time(have, session), ready ? Palette.YELLOW : Palette.TEXT);
		if (uses != null && !ready)
		{
			page.text(session.save, Palette.TEXT);
		}
		List<String> links = uses != null ? ready ? List.of() : session.fill : ready ? session.ways : List.of();
		others.stream().map(other -> other.title).filter(title -> links.contains(title) && !title.equals(topic.title)).findFirst()
			.ifPresent(title -> page.text(title, Palette.ORANGE).icon(Icons.BLANK).action(GuideWindow.TURN + "Skilling/" + title));
	}

	/** Such as About 1 hour and 10 minutes of cooking */
	static String time(int have, Session session)
	{
		int minutes = have * HOUR / session.hour;
		if (minutes < 1)
		{
			return "Not enough to start " + session.doing + " yet.";
		}
		int rounded = minutes < 10 ? minutes : minutes / 5 * 5;
		String hours = rounded < HOUR ? null : rounded < 2 * HOUR ? "1 hour" : rounded / HOUR + " hours";
		String rest = rounded % HOUR == 0 || rounded >= 5 * HOUR ? null : rounded % HOUR + (rounded % HOUR == 1 ? " minute" : " minutes");
		return "About " + (hours == null ? rest : rest == null ? hours : hours + " and " + rest) + " of " + session.doing + ".";
	}
}
