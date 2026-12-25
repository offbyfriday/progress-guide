package com.progressguide;

import lombok.Value;

/** Something that becomes ready at a moment, in epoch seconds. In the past or 0 means it is ready. */
@Value
class Timer
{
	String name;
	String icon;
	long readyAt;

	boolean isReady(long now)
	{
		return readyAt <= now;
	}

	/** Such as 45 min or 3 h 20 min */
	static String left(long seconds)
	{
		long minutes = Math.max(1, (seconds + 59) / 60);
		if (minutes < 60)
		{
			return minutes + " min";
		}
		long hours = minutes / 60;
		return hours >= 48 ? String.format("%,d days", Math.round(hours / 24.0)) : hours + " h" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + " min");
	}
}
