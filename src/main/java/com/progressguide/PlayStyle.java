package com.progressguide;

import lombok.RequiredArgsConstructor;

/** What matters more when two pieces of gear are close */
// Public because RuneLite reads the setting from outside this package
@RequiredArgsConstructor
public enum PlayStyle
{
	SAFER("Safer", 1),
	DAMAGE("More damage", 0.4);

	private final String title;
	/** What a point of defence is worth */
	final double defence;

	@Override
	public String toString()
	{
		return title;
	}
}
