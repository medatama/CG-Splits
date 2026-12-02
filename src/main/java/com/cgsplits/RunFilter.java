package com.cgsplits;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

/**
 * The Recent Runs filter in the sidebar: armour worn on entering the Hunllef room, which weapons
 * were tier 3 (perfected) by then, and the slowest preparation and finish times to show.
 * Everything left at its default lets every run through.
 */
@Getter
@Setter
class RunFilter
{
	/** The armour choices, in the order the dropdown lists them. */
	@RequiredArgsConstructor
	enum ArmourChoice
	{
		ANY("Any"),
		T1("T1"),
		NONE("No armour"),
		ERM("erm"),
		T2("T2"),
		T3("T3");

		private final String name;

		@Override
		public String toString()
		{
			return name;
		}
	}

	static final String[] WEAPONS = {"Staff", "Bow", "Halberd"};
	private static final String[] ARMOUR_PIECES = {"Helm", "Body", "Legs"};

	private ArmourChoice armour = ArmourChoice.ANY;
	/** Weapons that must have been tier 3 on entering, e.g. "Staff". */
	private final Set<String> tier3Weapons = new LinkedHashSet<>();
	/** Slowest entry into the Hunllef room to show, in ticks; null for no limit. */
	private Integer maxPrepTicks;
	/** Slowest completion to show, in ticks; null for no limit. Hides runs that weren't completed. */
	private Integer maxFinishTicks;

	/** How many of the filters are set, for "Filter (2)". */
	int activeCount()
	{
		return (armour != ArmourChoice.ANY ? 1 : 0) + tier3Weapons.size()
			+ (maxPrepTicks != null ? 1 : 0) + (maxFinishTicks != null ? 1 : 0);
	}

	void clear()
	{
		armour = ArmourChoice.ANY;
		tier3Weapons.clear();
		maxPrepTicks = null;
		maxFinishTicks = null;
	}

	boolean matches(Run run)
	{
		if (!armourMatches(run))
		{
			return false;
		}
		for (String weapon : tier3Weapons)
		{
			if (!wasTier3(run, weapon))
			{
				return false;
			}
		}
		if (maxPrepTicks != null)
		{
			Integer prep = run.getSplits().get(Milestone.BOSS_ROOM);
			if (prep == null || prep > maxPrepTicks)
			{
				return false;
			}
		}
		return maxFinishTicks == null || (run.isCompleted() && run.getTicks() <= maxFinishTicks);
	}

	private boolean armourMatches(Run run)
	{
		Armour worn = run.getArmourAtEnter();
		switch (armour)
		{
			case ANY:
				return true;
			case NONE:
				return worn == Armour.NONE;
			case ERM:
				return worn == Armour.ERM || worn == Armour.PARTIAL;
			case T1:
				return worn == Armour.FULL && setTier(run) == 1;
			case T2:
				return worn == Armour.FULL && setTier(run) == 2;
			case T3:
				return worn == Armour.FULL && setTier(run) == 3;
			default:
				return true;
		}
	}

	/**
	 * Tier of a full armour set: its weakest piece, so T2/T1/T1 counts as T1. Runs saved before
	 * each piece's tier was recorded count as T1.
	 */
	static int setTier(Run run)
	{
		Map<String, Integer> gear = run.getGearAtEnter();
		if (gear == null)
		{
			return 1;
		}
		int lowest = Integer.MAX_VALUE;
		for (String piece : ARMOUR_PIECES)
		{
			Integer tier = gear.get(piece);
			if (tier != null)
			{
				lowest = Math.min(lowest, tier);
			}
		}
		return lowest == Integer.MAX_VALUE ? 1 : lowest;
	}

	/** Perfected by the time the run entered the Hunllef room. */
	static boolean wasTier3(Run run, String weapon)
	{
		Map<String, Integer> gear = run.getGearAtEnter();
		if (gear != null)
		{
			Integer tier = gear.get(weapon);
			return tier != null && tier == 3;
		}
		// Older runs only recorded which weapons were perfected
		List<String> perfected = run.getPerfectedAtEnter();
		return perfected != null && perfected.contains(weapon);
	}
}
