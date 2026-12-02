package com.cgsplits;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;

public class CompletionScreenshotTest
{
	@Test
	public void readsCorruptedCompletionCount()
	{
		assertEquals("1385", CGSplitsPlugin.completionCount("Your Corrupted Gauntlet completion count is: 1,385."));
		assertEquals("7", CGSplitsPlugin.completionCount("Your Corrupted Gauntlet completion count is: 7."));
	}

	@Test
	public void ignoresOtherMessages()
	{
		// The normal Gauntlet doesn't count
		assertNull(CGSplitsPlugin.completionCount("Your Gauntlet completion count is: 52."));
		assertNull(CGSplitsPlugin.completionCount("Corrupted challenge duration: 4:00.00 (new personal best)."));
	}
}
