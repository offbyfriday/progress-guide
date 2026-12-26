package com.progressguide;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.ScriptEvent;
import net.runelite.api.ScriptID;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptCallbackEvent;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.ItemQuantityMode;
import net.runelite.api.widgets.JavaScriptCallback;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.bank.BankSearch;
import net.runelite.client.util.Text;

/**
 * Two buttons at the top of the bank, working like Quest Helper's: one shows only the items of the plan, the other only
 * what the player can throw out. They filter what is drawn on this computer. Items are still taken by hand, and nothing is sent to the game.
 */
class BankButton
{
	private static final int SIZE = 25;
	/** Just left of Quest Helper's button, which sits at 408 */
	private static final int PLAN_X = 380;
	/** At the other end of the title, so that neither is clicked by mistake for the other */
	private static final int CLEANUP_X = 86;
	private static final int Y = 5;
	private static final int POTION_STORE_TAB = 15;
	/** Starts like this so that tag tabs and Quest Helper's tab close themselves when it is clicked */
	private static final String VIEW_TAB = "View tab ";

	private final Client client;
	private final BankSearch bankSearch;
	private final ItemManager itemManager;
	private final ProgressGuideConfig config;
	private final Button planButton = new Button(PLAN_X, ItemID.ARDOUGNE_BOOK);
	private final Button cleanupButton = new Button(CLEANUP_X, ItemID.BURNTFISH2);
	private Loadout plan;
	/** Names in lower case */
	private Set<String> junk = Collections.emptySet();
	/** Whether the bank holds any of it */
	private boolean any;
	/** The one that is filtering the bank, or null */
	private Button active;

	/** One button, which only has widgets while the bank is loaded */
	@RequiredArgsConstructor
	private class Button
	{
		private final int x;
		private final int item;
		private Widget background;
		private Widget icon;

		private String name()
		{
			return "<col=ff981f>" + (this == cleanupButton ? Cleanup.TITLE : plan == null ? "Progress Guide" : plan.title) + "</col>";
		}

		private boolean shows(ItemComposition composition)
		{
			String name = composition.getMembersName();
			if (this == planButton)
			{
				return plan != null && plan.contains(name);
			}
			// The placeholder of something thrown out is not worth another look
			return composition.getPlaceholderTemplateId() == -1 && junk.contains(name.toLowerCase(Locale.ROOT));
		}

		private void add(Widget bank, boolean hidden)
		{
			background = graphic(bank, x, SIZE);
			background.setSpriteId(SpriteID.Miscgraphics3.UNKNOWN_BUTTON_SQUARE_SMALL);
			background.setName(name());
			background.setAction(1, VIEW_TAB);
			background.setHasListener(true);
			background.setOnOpListener((JavaScriptCallback) event -> click(this, event));
			background.revalidate();
			icon = graphic(bank, x + 2, SIZE - 4);
			icon.setOriginalY(Y + 2);
			icon.setItemId(item);
			icon.setItemQuantity(1);
			icon.setItemQuantityMode(ItemQuantityMode.NEVER);
			icon.revalidate();
			hide(hidden);
		}

		private void hide(boolean hidden)
		{
			if (background != null)
			{
				background.setHidden(hidden);
				icon.setHidden(hidden);
			}
		}

		private void select(boolean selected)
		{
			if (background != null)
			{
				background.setSpriteId(selected ? SpriteID.Miscgraphics3.UNKNOWN_BUTTON_SQUARE_SMALL_SELECTED : SpriteID.Miscgraphics3.UNKNOWN_BUTTON_SQUARE_SMALL);
				background.revalidate();
			}
		}

		private void forget()
		{
			background = null;
			icon = null;
		}
	}

	@Inject
	private BankButton(Client client, BankSearch bankSearch, ItemManager itemManager, ProgressGuideConfig config)
	{
		this.client = client;
		this.bankSearch = bankSearch;
		this.itemManager = itemManager;
		this.config = config;
	}

	/** Runs on the client thread. The open filter follows the plan. */
	void setPlan(Loadout wanted)
	{
		// An empty bank helps nobody
		Loadout plan = wanted == null || wanted.isEmpty() ? null : wanted;
		boolean changed = this.plan == null || plan == null || !this.plan.title.equals(plan.title)
			|| !this.plan.entries.equals(plan.entries);
		this.plan = plan;
		if (planButton.background == null || !changed)
		{
			return;
		}
		planButton.background.setName(planButton.name());
		planButton.hide(plan == null);
		if (active == planButton)
		{
			if (plan == null)
			{
				close();
			}
			// Leaves an amount that is being typed alone
			bankSearch.layoutBank();
		}
	}

	/** Runs on the client thread. The button is only there when the bank holds junk, but it never vanishes while in use. */
	void setJunk(Set<String> junk, Map<String, Integer> bank)
	{
		boolean changed = !this.junk.equals(junk);
		this.junk = junk;
		any = junk.stream().anyMatch(bank::containsKey);
		cleanupButton.hide(!any && active != cleanupButton);
		if (changed && active == cleanupButton)
		{
			bankSearch.layoutBank();
		}
	}

	private Widget bank()
	{
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		return bank == null || bank.isHidden() ? null : bank;
	}

	/** Adds the buttons to a bank that is open. */
	void add()
	{
		Widget bank = bank();
		if (bank == null)
		{
			return;
		}
		active = null;
		// Like Quest Helper's button, they are only there when there is something to filter for
		if (config.bankButton())
		{
			planButton.add(bank, plan == null);
		}
		if (config.cleanupButton())
		{
			cleanupButton.add(bank, !any);
		}
	}

	private static Widget graphic(Widget parent, int x, int size)
	{
		Widget widget = parent.createChild(-1, WidgetType.GRAPHIC);
		widget.setOriginalX(x);
		widget.setOriginalY(Y);
		widget.setOriginalWidth(size);
		widget.setOriginalHeight(size);
		return widget;
	}

	/** Takes the buttons away again when the plugin stops. */
	void remove()
	{
		boolean filtered = active != null;
		close();
		if (bank() != null)
		{
			planButton.hide(true);
			cleanupButton.hide(true);
			if (filtered)
			{
				bankSearch.reset(true);
			}
		}
		planButton.forget();
		cleanupButton.forget();
	}

	private void click(Button button, ScriptEvent event)
	{
		if (event.getOp() != 2)
		{
			return;
		}
		if (active == button)
		{
			close();
			bankSearch.reset(true);
		}
		else
		{
			open(button);
		}
	}

	private void open(Button button)
	{
		// Leaving the potion store takes a real click, which is up to the player
		if (bank() == null || client.getVarbitValue(VarbitID.BANK_CURRENTTAB) == POTION_STORE_TAB)
		{
			return;
		}
		close();
		active = button;
		client.setVarbit(VarbitID.BANK_CURRENTTAB, 0);
		button.select(true);
		bankSearch.reset(true);
		// The search button keeps a timer that would put the bank back, the same as in the game's own search
		Widget search = client.getWidget(InterfaceID.Bankmain.SEARCH);
		if (search != null)
		{
			search.setOnTimerListener((Object[]) null);
			search.setSpriteId(SpriteID.Miscgraphics.EQUIPMENT_SLOT_TILE);
		}
	}

	private void close()
	{
		if (active != null)
		{
			active.select(false);
			active = null;
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		if (event.getGroupId() == InterfaceID.BANKMAIN)
		{
			add();
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		if (event.getGroupId() != InterfaceID.BANKMAIN)
		{
			return;
		}
		// The next visit starts with the whole bank
		close();
		if (event.isUnload())
		{
			planButton.forget();
			cleanupButton.forget();
		}
	}

	/** Any other tab closes this one. */
	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		if (active == null || active.background == null)
		{
			return;
		}
		String option = event.getMenuOption();
		if (option.startsWith("View tab") && !isThis(event) || option.equals("View all items") || option.startsWith("View tag tab") || option.startsWith("Potion store"))
		{
			close();
		}
	}

	/** A button turns itself off when it is clicked, so it must not be taken for another tab. */
	private boolean isThis(MenuOptionClicked event)
	{
		return event.getParam1() == active.background.getId() && event.getParam0() == active.background.getIndex()
			|| sameName(event.getMenuTarget(), active.name());
	}

	/** The game keeps the spaces in a name as non-breaking ones, so the two never match as they are. */
	static boolean sameName(String one, String other)
	{
		return Text.standardize(one).equals(Text.standardize(other));
	}

	@Subscribe
	public void onScriptPreFired(ScriptPreFired event)
	{
		if (active == null)
		{
			return;
		}
		if (event.getScriptId() == ScriptID.BANKMAIN_SEARCH_TOGGLE)
		{
			close();
			// So that this click opens the search instead of closing it first
			client.setVarcStrValue(VarClientID.MESLAYERINPUT, "");
			client.setVarcIntValue(VarClientID.MESLAYERMODE, 0);
		}
		else if (event.getScriptId() == ScriptID.BANKMAIN_FINISHBUILDING)
		{
			Widget title = client.getWidget(InterfaceID.Bankmain.TITLE);
			if (title != null)
			{
				title.setText(active.name());
			}
		}
	}

	@Subscribe
	public void onScriptPostFired(ScriptPostFired event)
	{
		if (active != null && event.getScriptId() == ScriptID.BANKMAIN_SEARCHING)
		{
			// Makes the bank filter its items, as it does while searching
			client.getIntStack()[client.getIntStackSize() - 1] = 1;
		}
	}

	/** After Bank Tags and Quest Helper, which answer the same questions for their own tabs */
	@Subscribe(priority = -1)
	public void onScriptCallbackEvent(ScriptCallbackEvent event)
	{
		if (active == null)
		{
			return;
		}
		int[] stack = client.getIntStack();
		int size = client.getIntStackSize();
		// One plain list, without a line for each empty bank tab
		if (event.getEventName().equals("getSearchingTagTab") || event.getEventName().equals("bankBuildTab"))
		{
			stack[size - 1] = 1;
		}
		else if (event.getEventName().equals("bankSearchFilter") && client.getItemContainer(InventoryID.BANK) != null)
		{
			int item = stack[size - 1];
			stack[size - 2] = item > -1 && active.shows(itemManager.getItemComposition(item)) ? 1 : 0;
		}
	}
}
