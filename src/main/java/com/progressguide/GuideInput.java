package com.progressguide;

import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import javax.inject.Inject;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.MouseListener;
import net.runelite.client.input.MouseWheelListener;

/**
 * Hands the mouse to the window while it is over it, so clicks never reach the game underneath.
 */
class GuideInput implements MouseListener, MouseWheelListener, KeyListener
{
	private final GuideWindow window;
	/** A press on the window also owns the release and click that follow it */
	private boolean pressed;

	@Inject
	private GuideInput(GuideWindow window)
	{
		this.window = window;
	}

	@Override
	public MouseEvent mousePressed(MouseEvent event)
	{
		pressed = window.contains(event.getPoint());
		if (pressed)
		{
			// The game takes the keyboard when it is clicked, but this click never gets there
			event.getComponent().requestFocusInWindow();
			if (event.getButton() == MouseEvent.BUTTON1)
			{
				window.press(event.getPoint());
			}
			event.consume();
		}
		else
		{
			window.endSearch();
		}
		return event;
	}

	@Override
	public MouseEvent mouseReleased(MouseEvent event)
	{
		window.release();
		return consumeIfOurs(event);
	}

	@Override
	public MouseEvent mouseClicked(MouseEvent event)
	{
		return consumeIfOurs(event);
	}

	private MouseEvent consumeIfOurs(MouseEvent event)
	{
		if (pressed)
		{
			event.consume();
		}
		return event;
	}

	@Override
	public MouseEvent mouseDragged(MouseEvent event)
	{
		if (window.isBusy())
		{
			window.drag(event.getPoint());
		}
		window.move(event.getPoint());
		return consumeIfOurs(event);
	}

	@Override
	public MouseEvent mouseMoved(MouseEvent event)
	{
		window.move(event.getPoint());
		return event;
	}

	@Override
	public MouseEvent mouseEntered(MouseEvent event)
	{
		return event;
	}

	@Override
	public MouseEvent mouseExited(MouseEvent event)
	{
		return event;
	}

	@Override
	public MouseWheelEvent mouseWheelMoved(MouseWheelEvent event)
	{
		if (window.contains(event.getPoint()))
		{
			window.wheel(event.getPoint(), event.getWheelRotation());
			event.consume();
		}
		return event;
	}

	@Override
	public void keyPressed(KeyEvent event)
	{
		// While searching, Escape only ends the search
		if (event.getKeyCode() == KeyEvent.VK_ESCAPE && window.isVisible() && !window.isTyping() && !window.isAsking())
		{
			window.setVisible(false);
			event.consume();
		}
	}

	@Override
	public void keyTyped(KeyEvent event)
	{
	}

	@Override
	public void keyReleased(KeyEvent event)
	{
	}
}
