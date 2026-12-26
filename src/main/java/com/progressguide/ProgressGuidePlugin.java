package com.progressguide;

import com.google.gson.Gson;
import com.google.inject.Binder;
import com.google.inject.Provides;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.event.InputEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.inject.Provider;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.QuestState;
import net.runelite.api.ScriptID;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Keybind;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.OverlayMenuClicked;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.chatbox.ChatboxItemSearch;
import net.runelite.client.game.chatbox.ChatboxPanelManager;
import net.runelite.client.game.chatbox.ChatboxTextInput;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.xptracker.XpTrackerPlugin;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayMenuEntry;
import net.runelite.client.util.HotkeyListener;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.LinkBrowser;
import net.runelite.client.util.OSType;
import net.runelite.client.util.Text;
import okhttp3.HttpUrl;

@Slf4j
@PluginDependency(XpTrackerPlugin.class)
@PluginDescriptor(
	name = "Progress Guide",
	description = "Your next steps, picked for your account, with quests, gear, bosses, diaries and a bank filter",
	tags = {"ironman", "hardcore", "quest", "progress", "guide", "goals", "gear", "bank"}
)
public class ProgressGuidePlugin extends Plugin
{
	/** Goes straight to a page with that name, and searches when there is none */
	private static final HttpUrl WIKI = HttpUrl.get("https://oldschool.runescape.wiki/w/Special:Search");
	private static final String REPORT = "https://github.com/offbyfriday/progress-guide/issues";
	private static final String LOG_IN = "Log in to see what you are working on.";
	private static final String NEW_IN_LOG = "New item added to your collection log:";
	/** About five minutes */
	private static final int FINISHED_TICKS = 500;
	private static final int LOG_ITEM_SCRIPT = 4100;
	private static final int REFRESH_TICKS = 5;
	/** About a minute */
	private static final int RECORD_TICKS = 100;
	/** How long the ready check stays after the bank closes, about 30 seconds */
	private static final int READY_CHECK_TICKS = 50;

	@Inject
	private Client client;
	@Inject
	private ClientThread clientThread;
	@Inject
	private ClientToolbar clientToolbar;
	@Inject
	private OverlayManager overlayManager;
	@Inject
	private MouseManager mouseManager;
	@Inject
	private KeyManager keyManager;
	@Inject
	private ProgressGuideConfig config;
	@Inject
	private GuideContent content;
	@Inject
	private StepLibrary library;
	@Inject
	private QuestLibrary quests;
	@Inject
	private QuestTracker tracker;
	@Inject
	private ItemManager itemManager;
	@Inject
	private GuideWindow window;
	@Inject
	private GuideOverlay overlay;
	@Inject
	private QuestBoxOverlay questBox;
	@Inject
	private ReadyOverlay ready;
	@Inject
	private BankOutline outline;
	@Inject
	private BankButton bankButton;
	@Inject
	private EventBus eventBus;
	@Inject
	private ConfigManager configManager;
	@Inject
	private PluginLinks links;
	@Inject
	private GuideInput input;
	@Inject
	private ChatboxPanelManager chatbox;
	@Inject
	private Provider<ChatboxItemSearch> itemSearch;
	@Inject
	private StateReader reader;

	private Planner planner;
	private RoutePicker picker;
	private Setup setup = new Setup();
	private String savedPlan;
	private OwnLoadouts own = new OwnLoadouts();
	private Map<String, String> gearChoices = new HashMap<>();
	private Set<String> cleanupPicks = new HashSet<>();
	private int checkTicks;
	private GuidePanel panel;
	private NavigationButton button;
	/** The text field of the quest search while it is open, or null */
	private ChatboxTextInput searchField;
	private final HotkeyListener hotkey = opensWith(() -> config.hotkey());
	private final HotkeyListener macHotkey = opensWith(() -> onMac(config.hotkey()));
	private int ticks;
	/** Something went wrong, so nothing runs until the player opens the guide again */
	private boolean broken;
	/** The window was opened before the game knew the character */
	private boolean waiting;
	private String skillSort = "gap";
	/** The quest being followed, or null */
	private String followed;
	/** How far each quest was the last time the player was read, to notice one that starts */
	private Map<String, QuestState> questStates = Map.of();
	/** The step shown now, to redraw as soon as it changes */
	private QuestStepInfo questStep;
	private QuestStepInfo diaryStep;
	/** How long the reward of a finished diary has been pointed out */
	private int finishedTicks;

	@Provides
	ProgressGuideConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ProgressGuideConfig.class);
	}

	@Provides
	@Singleton
	StepLibrary provideLibrary(Gson gson) throws IOException
	{
		return StepLibrary.load(gson);
	}

	@Provides
	@Singleton
	QuestLibrary provideQuests(Gson gson) throws IOException
	{
		return QuestLibrary.load(gson);
	}

	@Provides
	@Singleton
	GuideContent provideContent(Gson gson, StepLibrary library) throws IOException
	{
		return new GuideContent(GuideData.load(gson), library);
	}

	@Provides
	@Singleton
	GuideWindow provideWindow(GuideContent content, ItemManager itemManager, ClientThread clientThread)
	{
		Map<String, String> tabIcons = new HashMap<>();
		content.data.tabs.forEach(tab -> tabIcons.put(tab.name, tab.icon));
		return new GuideWindow(icons(itemManager, null), tabIcons, action -> clientThread.invokeLater(() -> safely(() -> act(action))));
	}

	/** Pictures of items come in late the first time, which only the sidebar has to be told about */
	private static Icons icons(ItemManager itemManager, Runnable loaded)
	{
		Map<Integer, BufferedImage> seen = new HashMap<>();
		return new Icons(item -> seen.computeIfAbsent(item, id ->
		{
			// A single coin says little, so coins are drawn as a pile
			AsyncBufferedImage image = id == ItemID.COINS ? itemManager.getImage(id, 10_000, false) : itemManager.getImage(id);
			if (loaded != null && image != null)
			{
				image.onLoaded(loaded);
			}
			return image;
		}));
	}

	@Override
	public void configure(Binder binder)
	{
		binder.bind(QuestTracker.class).in(Singleton.class);
		binder.bind(StateReader.class).in(Singleton.class);
	}

	@Override
	protected void startUp()
	{
		picker = new RoutePicker(library);
		planner = new Planner(content.data);

		panel = new GuidePanel(icons(itemManager, () -> panel.repaint()), action -> clientThread.invokeLater(() -> actInPanel(action)));
		panel.show(SidePages.message(LOG_IN));
		BufferedImage icon = ImageUtil.loadImageResource(ProgressGuidePlugin.class, "icon.png");
		button = NavigationButton.builder()
			.tooltip("Progress Guide")
			.icon(icon)
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(button);

		keyManager.registerKeyListener(hotkey);
		keyManager.registerKeyListener(macHotkey);
		keyManager.registerKeyListener(input);
		mouseManager.registerMouseListener(input);
		mouseManager.registerMouseWheelListener(input);
		overlayManager.add(overlay);
		overlayManager.add(questBox);
		overlayManager.add(ready);
		overlayManager.add(outline);
		eventBus.register(bankButton);
		clientThread.invokeLater(() -> safely(() ->
		{
			loadCharacter();
			bankButton.add();
		}));
	}

	@Override
	protected void shutDown()
	{
		window.setVisible(false);
		clientThread.invokeLater(this::endSearch);
		eventBus.unregister(bankButton);
		overlayManager.remove(outline);
		overlayManager.remove(ready);
		overlayManager.remove(questBox);
		overlayManager.remove(overlay);
		mouseManager.unregisterMouseWheelListener(input);
		mouseManager.unregisterMouseListener(input);
		keyManager.unregisterKeyListener(input);
		keyManager.unregisterKeyListener(macHotkey);
		keyManager.unregisterKeyListener(hotkey);
		clientToolbar.removeNavigation(button);
		clientThread.invokeLater(() ->
		{
			bankButton.remove();
			reader.saveBank();
			reader.saveLog();
		});
	}

	/** Carries out a click in the sidebar. The window only opens for clicks that ask for one of its pages. */
	private void actInPanel(String action)
	{
		if (action.equals(GuidePanel.SETTINGS))
		{
			openSettings();
		}
		else if (action.equals(GuidePanel.REPORT))
		{
			LinkBrowser.browse(REPORT);
		}
		else if (client.getGameState() != GameState.LOGGED_IN)
		{
			panel.show(SidePages.message(LOG_IN));
		}
		else
		{
			broken = false;
			safely(() ->
			{
				boolean page = action.startsWith(GuideWindow.OPEN) || action.startsWith(GuideWindow.TURN);
				if (page || action.equals(GuidePanel.GUIDE))
				{
					window.setVisible(true);
				}
				if (action.startsWith("plan:"))
				{
					planner.choose(action.substring("plan:".length()));
				}
				else if (!page && !action.isEmpty() && !action.equals(GuidePanel.GUIDE))
				{
					act(action);
					return;
				}
				refresh();
				if (page)
				{
					window.go(action);
					// Some pages are only filled in once they are open
					refresh();
				}
			});
		}
	}

	/** RuneLite opens a plugin's settings when an overlay of that plugin is asked for them */
	private void openSettings()
	{
		eventBus.post(new OverlayMenuClicked(new OverlayMenuEntry(MenuAction.RUNELITE_OVERLAY_CONFIG, "Configure", getName()), new Overlay(this)
		{
			@Override
			public Dimension render(Graphics2D graphics)
			{
				return null;
			}
		}));
	}

	/** Carries out a click in the window. Nothing here reaches the game. */
	private void act(String action)
	{
		String target = action.substring(action.indexOf(':') + 1);
		if (action.startsWith("follow:"))
		{
			if (target.isEmpty())
			{
				follow(null);
				planner.stopQuest();
			}
			else
			{
				follow(target);
				planner.choose(Planner.QUEST);
			}
		}
		else if (action.equals(GuideWindow.START_SEARCH))
		{
			startSearch();
		}
		else if (action.equals(GuideWindow.END_SEARCH))
		{
			endSearch();
		}
		else if (action.startsWith(GuideWindow.WIKI))
		{
			LinkBrowser.browse(WIKI.newBuilder().addQueryParameter("search", target).build().toString());
		}
		else if (action.startsWith("unlock:"))
		{
			reader.toggle(target);
		}
		else if (action.startsWith("setup:"))
		{
			setup.choose(target);
			reader.saveSetup(setup);
		}
		else if (action.startsWith("swap:"))
		{
			swap(target.split("/"));
			return;
		}
		else if (action.startsWith("route:"))
		{
			window.show("Route");
		}
		else if (action.startsWith("sort:"))
		{
			skillSort = target;
		}
		else if (action.startsWith("plan:"))
		{
			planner.choose(target);
			if (target.equals(Planner.OFF))
			{
				window.leavePlan();
			}
			else
			{
				window.openPlan();
			}
		}
		else if (action.startsWith("part:"))
		{
			planner.choosePart(target);
		}
		else if (action.startsWith("gear:"))
		{
			String[] choice = target.split("=", 2);
			if (choice[1].isEmpty())
			{
				gearChoices.remove(choice[0]);
			}
			else
			{
				gearChoices.put(choice[0], choice[1]);
			}
			reader.saveGear(gearChoices);
		}
		else if (action.startsWith("loadout:"))
		{
			loadouts(target);
			return;
		}
		else if (action.startsWith("junk:"))
		{
			if (!cleanupPicks.remove(target))
			{
				cleanupPicks.add(target);
			}
			reader.saveCleanup(cleanupPicks);
		}
		else if (action.startsWith("style:"))
		{
			configManager.setConfiguration(ProgressGuideConfig.GROUP, "playStyle", PlayStyle.valueOf(target));
		}
		refresh();
	}

	private HotkeyListener opensWith(Supplier<Keybind> key)
	{
		return new HotkeyListener(key)
		{
			@Override
			public void hotkeyPressed()
			{
				toggle();
			}
		};
	}

	/** On a Mac, Command works as well as Control, since that is the key most shortcuts there use */
	private static Keybind onMac(Keybind key)
	{
		return OSType.getOSType() == OSType.MacOS && key.getModifiers() == InputEvent.CTRL_DOWN_MASK
			? new Keybind(key.getKeyCode(), InputEvent.META_DOWN_MASK) : Keybind.NOT_SET;
	}

	/** Types in RuneLite's own text field over the chat, so that no letter reaches the game */
	private void startSearch()
	{
		if (searchField == null || chatbox.getCurrentInput() != searchField)
		{
			searchField = chatbox.openTextInput("Search quests")
				.value(window.getSearch())
				.onChanged(window::setSearch)
				.onDone((String text) -> window.openFirstFound())
				.onClose(window::stopTyping);
			searchField.build();
		}
	}

	private void endSearch()
	{
		if (searchField != null && chatbox.getCurrentInput() == searchField)
		{
			chatbox.close();
		}
		searchField = null;
	}

	/** Trains in another way: the skills, the page it was on, the choice to keep or nothing, and the way to show */
	private void swap(String[] part)
	{
		setup.train(part[0], part[2].isEmpty() ? null : part[2]);
		reader.saveSetup(setup);
		planner.swap(Planner.TOPIC + "Skilling/" + part[1], Planner.TOPIC + "Skilling/" + part[3]);
		boolean here = window.openTitle().equals(part[1]);
		refresh();
		if (here && !window.openTitle().equals(part[1]))
		{
			window.go(GuideWindow.OPEN + part[3]);
			refresh();
		}
	}

	/** A click on one of the player's own loadouts */
	private void loadouts(String target)
	{
		int equals = target.indexOf('=');
		String verb = target.substring(0, equals);
		String about = target.substring(equals + 1);
		OwnLoadout loadout = own.find(about.split("/")[0]);
		switch (verb)
		{
			case "rename":
				ask("Name this loadout", loadout.name, name -> changed(own.rename(loadout, name, content.gearTitles(read()))));
				return;
			case "count":
				String item = about.substring(about.indexOf('/') + 1);
				ask("How many? 0 takes it out", String.valueOf(loadout.count(item)), amount -> changed(loadout.setCount(item, amount) ? loadout : null));
				return;
			case "add":
				window.setAsking(true);
				itemSearch.get().tooltipText("Add")
					.onItemSelected(id -> clientThread.invokeLater(() -> safely(() ->
					{
						loadout.take(reader.itemName(id), id, 1);
						changed(loadout);
					})))
					.onClose(() -> window.setAsking(false)).build();
				return;
			case "new":
				changed(own.create(about, about.equals("now") ? reader.worn() : null, content.data, content.gearTitles(read()), read()));
				return;
			case "from":
				PlayerState state = read();
				changed(own.copy(planner.guide(about, state), content.data, content.gearTitles(state), state));
				return;
			default:
				own.edit(verb, about, content.data);
				reader.saveLoadouts(own);
				refresh();
		}
	}

	/** Saves the loadouts and shows this one. Null when nothing came of it. */
	private void changed(OwnLoadout loadout)
	{
		if (loadout != null)
		{
			reader.saveLoadouts(own);
			refresh();
			window.go(OwnPages.open(loadout.name));
		}
	}

	/** Asks for a few words in RuneLite's own text field over the chat, so that no letter reaches the game */
	private void ask(String question, String now, Consumer<String> answer)
	{
		window.setAsking(true);
		chatbox.openTextInput(question).value(now)
			.onDone((String text) -> clientThread.invokeLater(() -> safely(() -> answer.accept(text))))
			.onClose(() -> window.setAsking(false)).build();
	}

	private void loadCharacter()
	{
		window.forget();
		reader.loadBank();
		reader.loadLog();
		savedPlan = reader.loadPlan();
		planner.load(savedPlan);
		diaryStep = null;
		gearChoices = reader.loadGear();
		own = reader.loadLoadouts();
		setup = reader.loadSetup();
		cleanupPicks = reader.loadCleanup();
		followed = reader.loadFollowed();
		questStates = Map.of();
	}

	/**
	 * A mistake in the guide must never stop the game, least of all in a fight. The client only survives exceptions,
	 * so this also catches the errors a faulty build can cause. The guide then rests until it is opened again.
	 */
	private void safely(Runnable work)
	{
		try
		{
			work.run();
		}
		catch (RuntimeException | LinkageError | AssertionError | StackOverflowError e)
		{
			log.error("The guide ran into a problem", e);
			broken = true;
			ready.show(null, content);
			outline.show(null);
			questBox.setStep(null, 0);
			panel.show(SidePages.message("The guide stopped itself so your game keeps running. Close and open this panel to try again."));
			window.setTabs(Map.of("Overview", List.of(new Page("Something Went Wrong", null, Page.Mark.NONE, null)
				.text("The guide stopped itself so your game keeps running. Close and open it to try again.", Palette.TEXT)
				.heading("What Happened").text(e.toString(), Palette.RED))));
		}
	}

	private void toggle()
	{
		if (window.isVisible())
		{
			window.setVisible(false);
			return;
		}
		// Before that the window isn't drawn, but it would still catch clicks on the login screen
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		clientThread.invokeLater(() ->
		{
			broken = false;
			window.setVisible(true);
			safely(this::refresh);
		});
	}

	/** Everything the guide knows, with the plan worked out */
	private PlayerState read()
	{
		if (reader.character() == null)
		{
			return new PlayerState();
		}
		PlayerState state = reader.read(content.data, library);
		if (state.loggedIn)
		{
			state.setup = setup;
			state.own = own;
			state.route = picker.pick(state, setup);
			state.skillSort = skillSort;
			noticeQuests(state);
			state.guides = quests.names();
			state.questStep = tracker.read(followed);
			state.questItems = followed == null ? List.of() : quests.guide(followed, state).getItems();
			if (window.isVisible())
			{
				state.openQuest = window.openTitle(QuestPages.TAB);
				state.questGuide = quests.guide(state.openQuest, state);
				state.questReady = quests.ready(state);
			}
			links.read(state);
			state.gear = new GearPicker(content.data.gear, state, config.playStyle(), config.bestGear(), gearChoices);
			state.cleanupPicks = Set.copyOf(cleanupPicks);
			planner.observe(state);
			state.planGuide = quests.guide(planner.planned(state), state);
			state.plan = planner.current(state);
			diaryStep = content.follow.step(planner.pick(), state);
			state.diaryStep = diaryStep;
			state.offers = planner.offers(state);
			if (!planner.save().equals(savedPlan))
			{
				savedPlan = planner.save();
				reader.savePlan(savedPlan);
			}
		}
		return state;
	}

	/** Follows a quest, or none when it is null */
	private void follow(String quest)
	{
		followed = quest;
		reader.saveFollowed(quest);
	}

	/** Lets go of a finished quest, and follows one that the player has just started */
	private void noticeQuests(PlayerState state)
	{
		if (followed != null && (state.finished(followed) || quests.find(followed) == null))
		{
			follow(null);
		}
		Map<String, QuestState> before = questStates;
		questStates = Map.copyOf(state.quests);
		state.quests.keySet().stream()
			.filter(quest -> before.get(quest) == QuestState.NOT_STARTED && state.quest(quest) == QuestState.IN_PROGRESS && quests.find(quest) != null)
			.findFirst().ifPresent(this::follow);
	}

	private void refresh()
	{
		show(read());
	}

	private void show(PlayerState state)
	{
		questStep = state.questStep;
		if (!state.loggedIn)
		{
			window.setTabs(Map.of("Overview", List.of(new Page("One Moment", null, Page.Mark.NONE, null).text("The game is still loading your character.", Palette.TEXT))));
			panel.show(SidePages.message("The game is still loading your character."));
			waiting = true;
			return;
		}
		waiting = false;
		if (window.isVisible())
		{
			window.setTabs(content.build(state, Instant.now().getEpochSecond()));
		}
		if (panel.isOpen())
		{
			panel.show(content.side.build(state));
		}
		buttons(state);
	}

	private void buttons(PlayerState state)
	{
		bankButton.setPlan(state.plan);
		bankButton.setJunk(content.cleanup.names(state), state.bank);
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (!broken)
		{
			safely(this::tick);
		}
	}

	private void tick()
	{
		ticks++;
		if (ticks % RECORD_TICKS == 0)
		{
			reader.record(LocalDate.now());
		}
		QuestStepInfo step = tracker.read(followed);
		boolean bankOpen = client.getItemContainer(InventoryID.BANK) != null && client.getWidget(InterfaceID.Bankmain.UNIVERSE) != null;
		// At the bank the ready check takes its place
		boolean diary = content.follow.diary(planner.pick()) != null;
		questBox.setStep(bankOpen ? null : diary ? diaryStep : step, diary ? DiaryTracker.AHEAD : 1);
		finishedTicks = diary && diaryStep != null && planner.isFinished() ? finishedTicks + 1 : 0;
		if (finishedTicks > FINISHED_TICKS)
		{
			planner.choose(Planner.OFF);
		}
		checkTicks = bankOpen ? READY_CHECK_TICKS : Math.max(0, checkTicks - 1);
		boolean due = (window.isVisible() || panel.isOpen()) && (waiting || ticks % REFRESH_TICKS == 0 || !Objects.equals(questStep, step))
			|| diary && (diaryStep == null || ticks % REFRESH_TICKS == 0);
		PlayerState state = due || checkTicks > 0 ? read() : null;
		if (state == null || !state.loggedIn)
		{
			ready.show(null, content);
			outline.show(null);
			return;
		}
		if (due)
		{
			show(state);
		}
		buttons(state);
		// Once the bank is closed only something missing is worth showing
		boolean complete = state.plan == null || state.plan.at(Loadout.Place.BANKED, state).isEmpty()
			&& state.plan.at(Loadout.Place.MISSING, state).isEmpty();
		ready.show(bankOpen || checkTicks > 0 && !complete ? state : null, content);
		outline.show(bankOpen ? state : null);
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.BANK)
		{
			reader.bankSeen(event.getItemContainer());
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		if (event.getGroupId() == InterfaceID.BANKMAIN)
		{
			reader.saveBank();
		}
		else if (event.getGroupId() == InterfaceID.COLLECTION)
		{
			reader.saveLog();
		}
	}

	/** The game runs this script for every item the player has when they search their collection log */
	@Subscribe
	public void onScriptPreFired(ScriptPreFired event)
	{
		if (event.getScriptId() != LOG_ITEM_SCRIPT || broken || event.getScriptEvent() == null)
		{
			return;
		}
		Object[] arguments = event.getScriptEvent().getArguments();
		if (arguments != null && arguments.length > 1 && arguments[1] instanceof Integer)
		{
			safely(() -> reader.logSeen((Integer) arguments[1]));
		}
	}

	/** An open page of the collection log draws the items the player lacks faded */
	@Subscribe
	public void onScriptPostFired(ScriptPostFired event)
	{
		Widget items = event.getScriptId() != ScriptID.COLLECTION_DRAW_LIST || broken ? null : client.getWidget(InterfaceID.Collection.ITEMS_CONTENTS);
		Widget[] drawn = items == null ? null : items.getDynamicChildren();
		if (drawn != null)
		{
			safely(() -> Arrays.stream(drawn).filter(item -> item != null && item.getOpacity() == 0 && item.getItemId() > 0)
				.forEach(item -> reader.logSeen(item.getItemId())));
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (!broken && event.getType() == ChatMessageType.GAMEMESSAGE)
		{
			String message = Text.removeTags(event.getMessage());
			if (message.startsWith(NEW_IN_LOG))
			{
				safely(() -> reader.logGained(message.substring(NEW_IN_LOG.length()).trim()));
			}
		}
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
	{
		safely(this::loadCharacter);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		// The numbers belong to a character, so the window closes with it
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			window.setVisible(false);
			panel.show(SidePages.message(LOG_IN));
			checkTicks = 0;
			ready.show(null, content);
			outline.show(null);
			questBox.setStep(null, 0);
			// The bank may have been open
			reader.saveBank();
			reader.saveLog();
		}
	}
}
