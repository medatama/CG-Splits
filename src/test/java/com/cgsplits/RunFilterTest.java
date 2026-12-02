package com.cgsplits;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

public class RunFilterTest
{
	/** A run that entered at {@code prep} ticks with the given gear, completed at {@code finish} (or died if null). */
	private static Run run(int prep, Integer finish, Armour armour, Map<String, Integer> gear)
	{
		Run run = new Run();
		run.setMode(Run.Mode.CORRUPTED);
		run.getSplits().put(Milestone.FIRST_WEAPON, 50);
		run.getSplits().put(Milestone.BOSS_ROOM, prep);
		run.setArmourAtEnter(armour);
		run.setGearAtEnter(gear);
		if (finish != null)
		{
			run.setCompleted(true);
			run.setTicks(finish);
			run.getSplits().put(Milestone.HUNLLEF, finish);
		}
		else
		{
			run.setEndReason(Run.EndReason.DIED);
			run.setTicks(prep + 100);
		}
		return run;
	}

	private static Map<String, Integer> gear(Object... pairs)
	{
		Map<String, Integer> gear = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2)
		{
			gear.put((String) pairs[i], (Integer) pairs[i + 1]);
		}
		return gear;
	}

	private final Run t1StaffBow = run(150, 400, Armour.FULL, gear("Helm", 1, "Body", 1, "Legs", 1, "Staff", 3, "Bow", 3, "Halberd", 1));
	private final Run t2Staff = run(160, 420, Armour.FULL, gear("Helm", 2, "Body", 2, "Legs", 2, "Staff", 3, "Bow", 2));
	private final Run mixedSet = run(155, null, Armour.FULL, gear("Helm", 2, "Body", 1, "Legs", 1, "Staff", 3));
	private final Run noArmour = run(140, 410, Armour.NONE, gear("Staff", 3, "Bow", 3, "Halberd", 3));
	private final Run erm = run(170, null, Armour.ERM, gear("Helm", 1, "Staff", 1));

	private int count(RunFilter filter)
	{
		int matches = 0;
		for (Run run : Arrays.asList(t1StaffBow, t2Staff, mixedSet, noArmour, erm))
		{
			matches += filter.matches(run) ? 1 : 0;
		}
		return matches;
	}

	@Test
	public void emptyFilterShowsEverything()
	{
		RunFilter filter = new RunFilter();
		assertEquals(0, filter.activeCount());
		assertEquals(5, count(filter));
	}

	@Test
	public void armourTiers()
	{
		RunFilter filter = new RunFilter();
		filter.setArmour(RunFilter.ArmourChoice.T1);
		// A mixed T2/T1/T1 set counts at its weakest piece
		assertTrue(filter.matches(t1StaffBow));
		assertTrue(filter.matches(mixedSet));
		assertEquals(2, count(filter));

		filter.setArmour(RunFilter.ArmourChoice.T2);
		assertTrue(filter.matches(t2Staff));
		assertEquals(1, count(filter));

		filter.setArmour(RunFilter.ArmourChoice.T3);
		assertEquals(0, count(filter));

		filter.setArmour(RunFilter.ArmourChoice.NONE);
		assertTrue(filter.matches(noArmour));
		assertEquals(1, count(filter));

		filter.setArmour(RunFilter.ArmourChoice.ERM);
		assertTrue(filter.matches(erm));
		assertEquals(1, count(filter));
	}

	@Test
	public void oldRunsWithoutTiersCountAsT1()
	{
		Run old = run(150, 400, Armour.FULL, null);
		old.setPerfectedAtEnter(Arrays.asList("Staff", "Bow"));
		RunFilter filter = new RunFilter();
		filter.setArmour(RunFilter.ArmourChoice.T1);
		assertTrue(filter.matches(old));
		filter.getTier3Weapons().add("Bow");
		assertTrue(filter.matches(old));
		filter.getTier3Weapons().add("Halberd");
		assertFalse(filter.matches(old));
	}

	@Test
	public void everyTickedWeaponMustBeTier3()
	{
		RunFilter filter = new RunFilter();
		filter.getTier3Weapons().add("Staff");
		assertEquals(4, count(filter));
		filter.getTier3Weapons().add("Bow");
		assertEquals(2, count(filter));
		filter.getTier3Weapons().add("Halberd");
		assertEquals(1, count(filter));
		assertEquals(3, filter.activeCount());
	}

	@Test
	public void timesAreAtOrUnder()
	{
		RunFilter filter = new RunFilter();
		filter.setMaxPrepTicks(150); // 1:30
		assertTrue(filter.matches(t1StaffBow)); // exactly 1:30
		assertTrue(filter.matches(noArmour));
		assertEquals(2, count(filter));

		filter.setMaxPrepTicks(null);
		filter.setMaxFinishTicks(410);
		// Runs that weren't completed have no finish time, so they're hidden
		assertFalse(filter.matches(mixedSet));
		assertEquals(2, count(filter));

		filter.setMaxPrepTicks(145);
		assertEquals(1, count(filter));
		assertEquals(2, filter.activeCount());

		filter.clear();
		assertEquals(5, count(filter));
	}
}
