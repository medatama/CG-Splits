package com.cgsplits;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class QuarterPaceTest
{
	/** A run whose four quarters took the given ticks. */
	private static Run fight(int... quarters)
	{
		Run run = new Run();
		int tick = 200;
		run.getSplits().put(Milestone.BOSS_ROOM, tick);
		Milestone[] ends = {Milestone.HUNLLEF_75, Milestone.HUNLLEF_50, Milestone.HUNLLEF_25, Milestone.HUNLLEF};
		for (int i = 0; i < quarters.length; i++)
		{
			tick += quarters[i];
			run.getSplits().put(ends[i], tick);
		}
		return run;
	}

	@Test
	public void averageIsOverEveryQuarterOfEveryRun()
	{
		assertNull(RunStats.of(Collections.emptyList()).averageQuarterTicks());

		// Quarters 70, 80, 90, 100 and 60, 80: 480 ticks over 6 quarters
		RunStats stats = RunStats.of(Arrays.asList(fight(70, 80, 90, 100), fight(60, 80)));
		assertEquals(Integer.valueOf(80), stats.averageQuarterTicks());
	}

	@Test
	public void bestThenAgainstTheAverage()
	{
		// Your best for that quarter wins, even if it's slower than your average quarter
		assertEquals(CGSplitsPanel.QuarterPace.BEST, CGSplitsPanel.quarterPace(90, 90, 80));
		assertEquals(CGSplitsPanel.QuarterPace.FASTER, CGSplitsPanel.quarterPace(79, 70, 80));
		assertEquals(CGSplitsPanel.QuarterPace.AVERAGE, CGSplitsPanel.quarterPace(80, 70, 80));
		assertEquals(CGSplitsPanel.QuarterPace.SLOWER, CGSplitsPanel.quarterPace(81, 70, 80));
		// Nothing to compare with yet
		assertEquals(CGSplitsPanel.QuarterPace.AVERAGE, CGSplitsPanel.quarterPace(81, null, null));
	}
}
