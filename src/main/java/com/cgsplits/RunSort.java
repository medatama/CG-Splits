package com.cgsplits;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;

/**
 * How the Logged Runs list is ordered, in the order the sidebar's dropdown lists them. Runs tied
 * on time keep their newest-first order, so the newer of two equal runs comes first.
 */
@RequiredArgsConstructor
enum RunSort
{
	NEWEST("Date (newest to oldest)"),
	OLDEST("Date (oldest to newest)"),
	FASTEST_PREP("Fastest Prep"),
	/** Completed runs fastest first, then the ones that weren't completed, newest first. */
	FASTEST_COMPLETION("Fastest Completion");

	private final String name;

	@Override
	public String toString()
	{
		return name;
	}

	/** {@code newestFirst} sorted this way, as a new list. */
	List<Run> sort(List<Run> newestFirst)
	{
		List<Run> sorted = new ArrayList<>(newestFirst);
		switch (this)
		{
			case OLDEST:
				Collections.reverse(sorted);
				break;
			case FASTEST_PREP:
				sorted.sort(Comparator.comparing(RunSort::prepTicks, Comparator.nullsLast(Comparator.naturalOrder())));
				break;
			case FASTEST_COMPLETION:
				sorted.sort(Comparator.comparing(RunSort::finishTicks, Comparator.nullsLast(Comparator.naturalOrder())));
				break;
			default:
				break;
		}
		return sorted;
	}

	private static Integer prepTicks(Run run)
	{
		return run.getSplits().get(Milestone.BOSS_ROOM);
	}

	private static Integer finishTicks(Run run)
	{
		return run.isCompleted() ? run.getTicks() : null;
	}
}
