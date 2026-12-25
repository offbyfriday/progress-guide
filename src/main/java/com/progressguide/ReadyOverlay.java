package com.progressguide;

import com.progressguide.Loadout.Entry;
import com.progressguide.Loadout.Place;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.util.List;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;

/**
 * The ready check: what is still missing for the plan, shown at the bank and for a moment after it.
 */
class ReadyOverlay extends OverlayPanel
{
	private final GuideWindow window;
	private final ProgressGuideConfig config;
	/** The lines to draw, worked out once for each change instead of for every frame. Null hides the check. */
	private List<LayoutableRenderableEntity> lines;

	@Inject
	private ReadyOverlay(GuideWindow window, ProgressGuideConfig config)
	{
		this.window = window;
		this.config = config;
		setPosition(OverlayPosition.TOP_LEFT);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	/** Null hides the check. Runs on the client thread, like drawing does. */
	void show(PlayerState state)
	{
		if (state == null || state.plan == null)
		{
			lines = null;
			return;
		}
		PanelComponent panel = new PanelComponent();
		fill(panel, state.plan, state);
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
		return super.render(graphics);
	}

	private static void style(PanelComponent panel)
	{
		panel.setPreferredSize(new Dimension(QuestBoxOverlay.WIDTH, 0));
		panel.setBackgroundColor(QuestBoxOverlay.BACKGROUND);
		panel.setGap(new Point(0, 3));
	}

	static void fill(PanelComponent panel, Loadout plan, PlayerState state)
	{
		style(panel);
		// A trip like "Wanted!: errands" already names what it is for
		line(panel, plan.part == null ? plan.title : plan.part.contains(": ") ? plan.part : plan.title + ": " + plan.part, Palette.ORANGE);
		if (!plan.safe && plan.danger != null)
		{
			line(panel, plan.danger, Palette.RED);
		}
		List<Entry> take = plan.at(Place.BANKED, state);
		List<Entry> missing = plan.at(Place.MISSING, state);
		if (take.isEmpty() && missing.isEmpty())
		{
			line(panel, plan.at(Place.CARRIED, state).isEmpty() ? "Nothing to pack" : "You have everything", Palette.TEXT);
			return;
		}
		list(panel, "Still to Take", Loadout.summary(take), Palette.YELLOW);
		list(panel, "Not in Your Bank", missing.stream().map(Entry::getText).distinct().collect(Collectors.toList()), Palette.RED);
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

	private static void line(PanelComponent panel, String text, Color color)
	{
		panel.getChildren().add(LineComponent.builder().left(text).leftColor(color).build());
	}
}
