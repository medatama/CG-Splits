package com.cgsplits;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RunSortTest
{
	/** Entered at {@code prep} ticks, completed at {@code finish} (or died if null). */
	private static Run run(long startedAt, int prep, Integer finish)
	{
		Run run = new Run();
		run.setStartedAt(startedAt);
		run.getSplits().put(Milestone.FIRST_WEAPON, 50);
		run.getSplits().put(Milestone.BOSS_ROOM, prep);
		if (finish != null)
		{
			run.setCompleted(true);
			run.setTicks(finish);
		}
		else
		{
			run.setEndReason(Run.EndReason.DIED);
			run.setTicks(prep + 100);
		}
		return run;
	}

	// Newest first, the way the store keeps them
	private final Run newest = run(4, 160, null);
	private final Run fastFinish = run(3, 150, 400);
	private final Run fastPrep = run(2, 140, 420);
	private final Run oldest = run(1, 150, 400);
	private final List<Run> runs = Arrays.asList(newest, fastFinish, fastPrep, oldest);

	@Test
	public void byDate()
	{
		assertEquals(runs, RunSort.NEWEST.sort(runs));
		assertEquals(Arrays.asList(oldest, fastPrep, fastFinish, newest), RunSort.OLDEST.sort(runs));
	}

	@Test
	public void fastestPrepKeepsTiesNewestFirst()
	{
		assertEquals(Arrays.asList(fastPrep, fastFinish, oldest, newest), RunSort.FASTEST_PREP.sort(runs));
	}

	@Test
	public void fastestCompletionPutsUnfinishedRunsLast()
	{
		assertEquals(Arrays.asList(fastFinish, oldest, fastPrep, newest), RunSort.FASTEST_COMPLETION.sort(runs));
	}
}
