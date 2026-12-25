package com.progressguide;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Finds the picture for an icon written as skill:Attack, quest, chart, boss:3 or item:4587, and draws it.
 */
@Slf4j
@RequiredArgsConstructor
class Icons
{
	/** Holds the space of an icon without drawing one, so lines in a list stay level */
	static final String BLANK = "";
	/** How the pictures in bosses.png are laid out */
	private static final int BOSS_COLUMNS = 9;
	private static final int BOSS_SIZE = 20;

	private final IntFunction<BufferedImage> items;
	private final Map<String, BufferedImage> loaded = new HashMap<>();

	/** Draws the icon in the middle of a box, shrunk to fit but never enlarged. */
	void draw(Graphics2D g, String icon, int x, int y, int width, int height)
	{
		BufferedImage image = icon == null || icon.isEmpty() ? null : find(icon);
		if (image == null)
		{
			return;
		}
		double scale = Math.min(1, Math.min((double) width / image.getWidth(), (double) height / image.getHeight()));
		int w = (int) Math.round(image.getWidth() * scale);
		int h = (int) Math.round(image.getHeight() * scale);
		Object before = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(image, x + (width - w) / 2, y + (height - h) / 2, w, h, null);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
			before == null ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : before);
	}

	private BufferedImage find(String icon)
	{
		String[] part = icon.split(":");
		switch (part[0])
		{
			case "item":
				return items.apply(Integer.parseInt(part[1]));
			case "skill":
				return loaded.computeIfAbsent(icon, key -> load("/skill_icons/" + part[1].toLowerCase(Locale.ROOT) + ".png"));
			case "boss":
				return loaded.computeIfAbsent(icon, key -> boss(Integer.parseInt(part[1])));
			case "quest":
			case "chart":
				return loaded.computeIfAbsent(icon, key -> load("/com/progressguide/" + icon + ".png"));
			default:
				throw new IllegalArgumentException("Unknown icon " + icon);
		}
	}

	private static BufferedImage boss(int place)
	{
		BufferedImage all = place < 0 ? null : load("/com/progressguide/bosses.png");
		int x = place % BOSS_COLUMNS * BOSS_SIZE;
		int y = place / BOSS_COLUMNS * BOSS_SIZE;
		return all == null || y + BOSS_SIZE > all.getHeight() ? null : all.getSubimage(x, y, BOSS_SIZE, BOSS_SIZE);
	}

	private static BufferedImage load(String path)
	{
		try (InputStream in = Icons.class.getResourceAsStream(path))
		{
			return in == null ? null : ImageIO.read(in);
		}
		catch (IOException e)
		{
			log.warn("Icon {} could not be read", path, e);
			return null;
		}
	}
}
