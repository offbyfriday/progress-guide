package com.progressguide;

import com.progressguide.Loadout.Entry;
import com.progressguide.Loadout.Place;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/**
 * The ready check: what is still missing for the plan, shown at the bank and for a moment after it.
 */
class ReadyOverlay extends OverlayPanel
{
	private final GuideWindow window;
	private final ProgressGuideConfig config;
	private final Client client;
	private final TooltipManager tooltips;
	/** The lines to draw, worked out once for each change instead of for every frame. Null hides the check. */
	private List<LayoutableRenderableEntity> lines;
	/** How to get what is missing, by the line it is on */
	private final Map<LayoutableRenderableEntity, HowToGet> ways = new IdentityHashMap<>();

	@Inject
	private ReadyOverlay(GuideWindow window, ProgressGuideConfig config, Client client, TooltipManager tooltips)
	{
		this.window = window;
		this.config = config;
		this.client = client;
		this.tooltips = tooltips;
		setPosition(OverlayPosition.TOP_LEFT);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	/** Null hides the check. Runs on the client thread, like drawing does. */
	void show(PlayerState state, GuideContent content)
	{
		ways.clear();
		if (state == null || state.plan == null)
		{
			lines = null;
			return;
		}
		PanelComponent panel = new PanelComponent();
		fill(panel, state.plan, state).forEach((line, entry) -> ways.put(line, content.howToGet(entry, state)));
		lines = panel.getChildren();
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (lines == null || window.isVisible() || !config.readyCheck())
		{
			return null;
		}
		style(panelComponent);
		panelComponent.getChildren().addAll(lines);
		Dimension size = super.render(graphics);
		tip();
		return size;
	}

	/** The fastest way to get the missing item under the mouse */
	private void tip()
	{
		if (client.isMenuOpen())
		{
			return;
		}
		net.runelite.api.Point mouse = client.getMouseCanvasPosition();
		Point at = new Point(mouse.getX() - getBounds().x, mouse.getY() - getBounds().y);
		ways.forEach((line, howTo) ->
		{
			if (howTo != null && line.getBounds().contains(at))
			{
				tooltips.add(new Tooltip(howTo.tooltip()));
			}
		});
	}

	private static void style(PanelComponent panel)
	{
		panel.setPreferredSize(new Dimension(QuestBoxOverlay.WIDTH, 0));
		panel.setBackgroundColor(QuestBoxOverlay.BACKGROUND);
		panel.setGap(new Point(0, 3));
	}

	/** The lines of what the player doesn't have */
	static Map<LayoutableRenderableEntity, Entry> fill(PanelComponent panel, Loadout plan, PlayerState state)
	{
		Map<LayoutableRenderableEntity, Entry> missingLines = new IdentityHashMap<>();
		style(panel);
		// A trip like "Wanted!: errands" already names what it is for
		line(panel, plan.part == null ? plan.title : plan.part.contains(": ") ? plan.part : plan.title + ": " + plan.part, Palette.ORANGE);
		if (!plan.safe && plan.danger != null)
		{
			line(panel, plan.danger, Palette.RED);
		}
		if (plan.warning != null)
		{
			line(panel, plan.warning, Palette.RED);
		}
		List<Entry> take = plan.at(Place.BANKED, state);
		List<Entry> missing = plan.at(Place.MISSING, state);
		if (take.isEmpty() && missing.isEmpty())
		{
			boolean carried = !plan.at(Place.CARRIED, state).isEmpty();
			List<String> notes = carried ? List.of() : plan.notes().stream().map(Entry::getText).collect(Collectors.toList());
			if (notes.isEmpty())
			{
				line(panel, carried ? "You have everything" : "Nothing to pack", Palette.TEXT);
			}
			notes.forEach(note -> line(panel, note, Palette.TEXT));
			return missingLines;
		}
		list(panel, "Still to Take", Loadout.summary(take), Palette.YELLOW);
		if (!missing.isEmpty())
		{
			line(panel, "Not in Your Bank", Palette.ORANGE);
			missing.stream().collect(Collectors.toMap(Entry::getText, entry -> entry, (one, same) -> one, LinkedHashMap::new))
				.forEach((text, entry) -> missingLines.put(line(panel, text, Palette.RED), entry));
		}
		return missingLines;
	}

	private static void list(PanelComponent panel, String heading, List<String> lines, Color color)
	{
		if (lines.isEmpty())
		{
			return;
		}
		line(panel, heading, Palette.ORANGE);
		lines.forEach(text -> line(panel, text, color));
	}

	private static LayoutableRenderableEntity line(PanelComponent panel, String text, Color color)
	{
		LineComponent line = LineComponent.builder().left(text).leftColor(color).build();
		panel.getChildren().add(line);
		return line;
	}
}
