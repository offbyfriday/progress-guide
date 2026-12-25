package com.progressguide;

import com.progressguide.GuideData.SkillGoal;
import com.progressguide.GuideData.Topic;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** What the guide picked for a player: the next steps, the best training and the levels it all takes. */
class Route
{
	/** The next steps in order, ready to show */
	List<Topic> steps = Collections.emptyList();
	List<Topic> training = Collections.emptyList();
	/** Every way to train with a list of things to take, so that one switched on stays on when another becomes better */
	List<Topic> packed = Collections.emptyList();
	/** Every quest, with what to take */
	List<Topic> quests = Collections.emptyList();
	List<Topic> gear = Collections.emptyList();
	List<SkillGoal> skillGoals = Collections.emptyList();
	/** Steps of the goal, with everything they need first */
	int done;
	int total;
	/** The ids of the steps that are left */
	Set<String> left = Collections.emptySet();
}
