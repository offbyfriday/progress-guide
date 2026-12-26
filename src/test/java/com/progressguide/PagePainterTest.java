package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.progressguide.Page.Block;
import com.progressguide.Page.Mark;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PagePainterTest
{
	private final Graphics2D g = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB).createGraphics();
	private final List<String> done = new ArrayList<>();
	private final PagePainter painter = new PagePainter(new Icons(id -> null))
	{
		@Override
		void act(String action)
		{
			done.add(action);
		}
	};

	private int draw(Page page)
	{
		painter.clicks.clear();
		return painter.blocks(g, page.blocks, new Rectangle(0, 0, 300, 5000), 0, 200, 0, true);
	}

	private void click(int x, int y)
	{
		painter.clicks.entrySet().stream().filter(click -> click.getKey().contains(new Point(x, y))).findFirst().orElseThrow().getValue().run();
	}

	private static Page page()
	{
		return new Page("", null, Mark.NONE, null);
	}

	@Test
	public void anItemThatLeadsBackToItselfOpensOnce()
	{
		Page page = page().text("Milk", Palette.RED);
		List<Block> details = new ArrayList<>(page().text("Cheese", Palette.RED).blocks);
		page.details(details);
		details.set(0, details.get(0).toBuilder().details(page.blocks).build());
		int closed = draw(page);
		painter.unfolded.addAll(List.of("Milk", "Cheese"));
		assertTrue(draw(page) > closed);
	}

	@Test
	public void aSectionThatStartsOpenClosesWithAClick()
	{
		Page page = page().heading("Still to Take").details(page().text("Logs", Palette.TEXT).action("logs").blocks).open();
		int open = draw(page);
		click(20, 40);
		assertEquals(List.of("logs"), done);
		click(20, 15);
		assertTrue(draw(page) < open);
	}
}
