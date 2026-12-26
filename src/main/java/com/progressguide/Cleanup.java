package com.progressguide;

import com.progressguide.GuideData.Junk;
import com.progressguide.GuideData.Topic;
import com.progressguide.GearPicker.Pick;
import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What the player can throw out. Only items on a list written by hand ever count, because an ironman can't buy a mistake back.
 */
class Cleanup
{
	static final String TITLE = "Bank Cleanup";

	private final GuideData data;
	/** Everything the guide's own pack lists, gear lists and requirements name, in lower case */
	private final Set<String> used = new HashSet<>();

	Cleanup(GuideData data, StepLibrary library)
	{
		this.data = data;
		library.steps.forEach(step ->
		{
			use(step.bring, used);
			use(step.wear, used);
			rules(step.rules);
		});
		library.methods.forEach(method ->
		{
			use(method.bring, used);
			use(method.wear, used);
		});
		use(new ArrayList<>(library.travel.items()), used);
		data.tabs.stream().flatMap(tab -> tab.topics.stream()).forEach(this::use);
		data.diaries.stream().flatMap(region -> region.levels.stream()).flatMap(level -> level.tasks.stream()).forEach(task ->
		{
			use(task.bring, used);
			use(task.wear, used);
			rules(task.rules);
		});
		data.monsterList.forEach(monster -> rules(monster.rules));
		use(data.questFights);
		use(data.questErrands);
		data.usualGear.values().forEach(set -> use(new ArrayList<>(set.values()), used));
		for (GuideData.BossGuide guide : data.bossGuides)
		{
			guide.pack.stream().filter(token -> !token.startsWith("~")).forEach(token -> used.addAll(List.of(token.toLowerCase(Locale.ROOT).split("/"))));
			guide.gear.forEach(set -> set.slots.forEach(slot -> slot.items.forEach(item -> used.add(item.toLowerCase(Locale.ROOT)))));
		}
		data.unlocks.forEach(unlock -> rules(unlock.rules));
	}

	private void use(Topic topic)
	{
		use(topic.bring, used);
		use(topic.wear, used);
		rules(topic.rules);
		topic.tasks.forEach(task -> rules(task.rules));
	}

	private static void use(List<String> tokens, Set<String> names)
	{
		tokens.stream().filter(token -> token.charAt(0) != '#' && token.charAt(0) != '~')
			.flatMap(token -> PackItem.isItem(token) ? PackItem.names(token).stream() : Stream.of(PackItem.plain(token.substring(1))))
			.forEach(name -> names.add(name.toLowerCase(Locale.ROOT)));
	}

	private void rules(List<String> rules)
	{
		for (String rule : rules)
		{
			String[] part = rule.split(":");
			if (part[0].equals("item") || part[0].equals("owned"))
			{
				used.addAll(List.of(part[1].toLowerCase(Locale.ROOT).split("/")));
			}
		}
	}

	/** The junk that may go now: its quest is finished and nothing the guide knows of asks for it. */
	private List<Junk> free(PlayerState state)
	{
		Set<String> needed = new HashSet<>(used);
		state.questItems.forEach(entry -> entry.names().forEach(name -> needed.add(name.toLowerCase(Locale.ROOT))));
		if (state.gear != null)
		{
			state.gear.sets().values().forEach(picks -> use(picks.stream().map(Pick::getToken).collect(Collectors.toList()), needed));
		}
		return data.junk.stream().filter(junk -> (junk.quest == null || state.finished(junk.quest))
			&& !needed.contains(junk.item.toLowerCase(Locale.ROOT))
			&& (state.plan == null || !state.plan.contains(junk.item))).collect(Collectors.toList());
	}

	/** Certain junk goes unless the player keeps it. A doubtful item stays unless the player lets it go. */
	private static boolean goes(Junk junk, PlayerState state)
	{
		return junk.ask == state.cleanupPicks.contains(junk.item);
	}

	/** What the bank button shows, by name in lower case */
	Set<String> names(PlayerState state)
	{
		return free(state).stream().filter(junk -> goes(junk, state))
			.map(junk -> junk.item.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
	}

	Page page(PlayerState state)
	{
		Page page = new Page(TITLE, null, Page.Mark.NONE, data.itemIcon("Burnt fish"));
		if (!state.bankKnown)
		{
			return page.text("Open your bank once so the guide can look through it.", Palette.ORANGE);
		}
		Map<String, List<Junk>> go = new LinkedHashMap<>();
		List<Junk> keep = new ArrayList<>();
		List<Junk> ask = new ArrayList<>();
		for (Junk junk : free(state))
		{
			if (state.bank.getOrDefault(junk.item.toLowerCase(Locale.ROOT), 0) == 0)
			{
				continue;
			}
			if (goes(junk, state))
			{
				go.computeIfAbsent(junk.group, group -> new ArrayList<>()).add(junk);
			}
			else
			{
				(junk.ask ? ask : keep).add(junk);
			}
		}
		if (go.isEmpty() && keep.isEmpty() && ask.isEmpty())
		{
			return page.text("Nothing to clean out.", Palette.TEXT);
		}
		if (!go.isEmpty())
		{
			page.text("Click an item to keep it.", Palette.MUTED);
		}
		go.forEach((group, items) -> list(page, group, items, Palette.TEXT, state));
		list(page, "Your Call, Click to Add", ask, Palette.ORANGE, state);
		list(page, "Keeping, Click to Undo", keep, Palette.ORANGE, state);
		return page;
	}

	private void list(Page page, String heading, List<Junk> items, Color color, PlayerState state)
	{
		if (items.isEmpty())
		{
			return;
		}
		page.heading(heading);
		for (Junk junk : items)
		{
			int amount = state.bank.get(junk.item.toLowerCase(Locale.ROOT));
			page.text(junk.item + (amount > 1 ? String.format(" x%,d", amount) : ""), color)
				.icon(data.itemIcon(junk.item)).action("junk:" + junk.item);
			if (junk.why != null)
			{
				page.text(junk.why, Palette.MUTED).icon(Icons.BLANK);
			}
		}
	}
}
