package com.progressguide;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SortedMap;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.Value;

/**
 * One entry of the side menu and what shows beside it, ready to draw.
 */
@RequiredArgsConstructor
class Page
{
	enum Mark
	{
		NONE, DONE, NEXT, SHORT
	}

	enum Kind
	{
		HEADING, TEXT, SPANS, BAR, GRID, CHART
	}

	/** A few words inside a line, with their own color */
	@Value
	static class Span
	{
		String text;
		Color color;
		boolean strike;
		/** How to get this item, for one the player lacks. Null for anything else. */
		HowToGet howTo;

		Span(String text, Color color, boolean strike)
		{
			this(text, color, strike, null);
		}

		Span(String text, Color color, boolean strike, HowToGet howTo)
		{
			this.text = text;
			this.color = color;
			this.strike = strike;
			this.howTo = howTo;
		}
	}

	@Value
	@Builder
	static class Cell
	{
		/** Drawn left of the text, or null */
		String icon;
		@Builder.Default
		String text = "";
		@Builder.Default
		Color color = Palette.TEXT;
		/** Draws the icon faded */
		boolean dim;
		/** Draws the cell as a bar when need is above 0 */
		int have;
		int need;
		/** Shown in a small window while the mouse is over the cell. A tab splits a line into left and right. */
		@Builder.Default
		List<String> tip = Collections.emptyList();
		String action;
	}

	@Value
	static class Grid
	{
		/** Column widths in pixels, repeated for every row */
		int[] widths;
		int rowHeight;
		List<Cell> cells;
	}

	@Value
	@Builder(toBuilder = true)
	static class Block
	{
		Kind kind;
		String text;
		Color color;
		boolean strike;
		int have;
		int need;
		/** Where the goal sits on a bar, or 0 */
		int goal;
		/** Written at the right end of a bar in place of have / need */
		String right;
		/** Drawn before the text. Null for none, Icons.BLANK to only keep the space. */
		String icon;
		/** What a click on this line does, or null. See GuideWindow.act. */
		String action;
		List<Span> spans;
		Grid grid;
		/** Values by date (yyyy-mm-dd), for a chart */
		SortedMap<String, Integer> points;
		/** Shown under this line after a click on it, or null */
		List<Block> details;
		/** Whether the details show before any click */
		boolean open;
		/** How to get the item on this line, for one the player lacks. Shown beside the mouse, and in full after a click. */
		HowToGet howTo;
	}

	final String title;
	final String group;
	final Mark mark;
	/** Shown in the side menu and beside the title, or null */
	final String icon;
	final List<Block> blocks = new ArrayList<>();
	/** Shown in place of the side menu while this page is open, under a Back button. Null for none. */
	Page aside;
	/** The page Back goes to */
	String back;
	/** What the X beside the title does. Null for no X. */
	String close;
	/** Whether the side menu lists this page */
	boolean listed = true;

	private Page add(Block.BlockBuilder block)
	{
		blocks.add(block.build());
		return this;
	}

	private Page change(Block block)
	{
		blocks.set(blocks.size() - 1, block);
		return this;
	}

	private Block last()
	{
		return blocks.get(blocks.size() - 1);
	}

	/** Puts an icon on the block added last */
	Page icon(String icon)
	{
		return change(last().toBuilder().icon(icon).build());
	}

	/** Makes the block added last clickable */
	Page action(String action)
	{
		return change(last().toBuilder().action(action).build());
	}

	/** Hides these blocks under the block added last until it is clicked */
	Page details(List<Block> details)
	{
		return details.isEmpty() ? this : change(last().toBuilder().details(details).build());
	}

	/** Shows the details of the block added last from the start */
	Page open()
	{
		return change(last().toBuilder().open(true).build());
	}

	/** Tells how to get the item in the block added last. Null does nothing. */
	Page howTo(HowToGet howTo)
	{
		return howTo == null ? this : change(last().toBuilder().howTo(howTo).build());
	}

	Page heading(String text)
	{
		return add(Block.builder().kind(Kind.HEADING).text(text).color(Palette.ORANGE));
	}

	Page text(String text, Color color)
	{
		return text == null || text.isEmpty() ? this : add(Block.builder().kind(Kind.TEXT).text(text).color(color));
	}

	/** Green for something completed, plain for something the player has or meets */
	Page struck(String text, boolean completed)
	{
		return add(Block.builder().kind(Kind.TEXT).text(text).color(completed ? Palette.GREEN : Palette.MUTED).strike(true));
	}

	Page spans(List<Span> spans)
	{
		return spans.isEmpty() ? this : add(Block.builder().kind(Kind.SPANS).spans(spans));
	}

	Page bar(String text, int have, int need)
	{
		return bar(text, have, need, 0, String.format("%,d / %,d", have, need));
	}

	Page bar(String text, int have, int need, int goal, String right)
	{
		return add(Block.builder().kind(Kind.BAR).text(text).color(Palette.TEXT).have(have).need(need).goal(goal).right(right));
	}

	Page grid(int[] widths, int rowHeight, List<Cell> cells)
	{
		return add(Block.builder().kind(Kind.GRID).grid(new Grid(widths, rowHeight, cells)));
	}

	Page chart(SortedMap<String, Integer> points)
	{
		return add(Block.builder().kind(Kind.CHART).points(points));
	}
}
