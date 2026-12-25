package com.progressguide;

import com.progressguide.Loadout.Place;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.inject.Inject;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

/**
 * Outlines the items in the bank that the plan still needs.
 */
class BankOutline extends WidgetItemOverlay
{
	private final ItemManager itemManager;
	private final ProgressGuideConfig config;
	/** Names still to take, without doses or charges */
	private Loadout wanted;

	@Inject
	private BankOutline(ItemManager itemManager, ProgressGuideConfig config)
	{
		this.itemManager = itemManager;
		this.config = config;
		showOnBank();
	}

	void show(PlayerState state)
	{
		if (state == null || state.plan == null)
		{
			wanted = null;
			return;
		}
		wanted = new Loadout(state.plan.title, null);
		wanted.entries.addAll(state.plan.at(Place.BANKED, state));
		wanted.entries.addAll(state.plan.at(Place.MISSING, state));
	}

	@Override
	public void renderItemOverlay(Graphics2D graphics, int itemId, WidgetItem widgetItem)
	{
		if (wanted == null || !config.bankOutline() || widgetItem.getQuantity() <= 0
			|| !wanted.contains(itemManager.getItemComposition(itemId).getMembersName()))
		{
			return;
		}
		Rectangle at = widgetItem.getCanvasBounds();
		graphics.drawImage(itemManager.getItemOutline(itemId, widgetItem.getQuantity(), Palette.YELLOW), at.x, at.y, null);
	}
}
