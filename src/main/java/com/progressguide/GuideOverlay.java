package com.progressguide;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

class GuideOverlay extends Overlay
{
	private final Client client;
	private final GuideWindow window;

	@Inject
	private GuideOverlay(Client client, GuideWindow window)
	{
		this.client = client;
		this.window = window;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		setPriority(PRIORITY_HIGHEST);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!window.isVisible())
		{
			return null;
		}
		window.fit(client.getRealDimensions());
		Point at = window.getPosition();
		Graphics2D g = (Graphics2D) graphics.create();
		g.translate(at.x, at.y);
		window.draw(g);
		g.dispose();
		return null;
	}
}
