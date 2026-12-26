package com.progressguide;

import com.progressguide.QuestStepInfo.Held;
import com.progressguide.QuestStepInfo.Need;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.util.List;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;

/**
 * A small box with the step of the quest or diary being followed, shown while the guide is closed.
 */
class QuestBoxOverlay extends OverlayPanel
{
	static final int WIDTH = 180;
	static final Color BACKGROUND = new Color(Palette.BACK.getRed(), Palette.BACK.getGreen(), Palette.BACK.getBlue(), 215);

	private final Client client;
	private final GuideWindow window;
	private final ProgressGuideConfig config;
	private QuestStepInfo step;
	/** How many lines to show of what comes after it */
	private int ahead = 1;

	@Inject
	private QuestBoxOverlay(Client client, GuideWindow window, ProgressGuideConfig config)
	{
		this.client = client;
		this.window = window;
		this.config = config;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	/** Null hides the box. Runs on the client thread, like drawing does. */
	void setStep(QuestStepInfo step, int ahead)
	{
		this.step = step;
		this.ahead = ahead;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (step == null || window.isVisible() || !config.questBox() || client.getGameState() != GameState.LOGGED_IN)
		{
			return null;
		}
		fill(panelComponent, step, ahead);
		return super.render(graphics);
	}

	static void fill(PanelComponent panel, QuestStepInfo step, int ahead)
	{
		panel.setPreferredSize(new Dimension(WIDTH, 0));
		panel.setBackgroundColor(BACKGROUND);
		panel.setGap(new Point(0, 3));
		line(panel, step.getQuest(), Palette.ORANGE);
		line(panel, step.getPart(), Palette.MUTED);
		step.getSteps().forEach(text -> line(panel, text, Palette.YELLOW));
		List<Need> missing = step.getNeeds().stream().filter(need -> need.getHeld() != Held.YES).collect(Collectors.toList());
		if (!missing.isEmpty())
		{
			line(panel, "Still Needed", Palette.ORANGE);
			missing.forEach(need -> line(panel, need.getText(), need.getHeld() == Held.NO ? Palette.RED : Palette.TEXT));
		}
		if (!step.getNext().isEmpty())
		{
			line(panel, "Coming Up", Palette.ORANGE);
			step.getNext().stream().limit(ahead).forEach(text -> line(panel, text, Palette.MUTED));
		}
	}

	private static void line(PanelComponent panel, String text, Color color)
	{
		if (text != null)
		{
			panel.getChildren().add(LineComponent.builder().left(text).leftColor(color).build());
		}
	}
}
