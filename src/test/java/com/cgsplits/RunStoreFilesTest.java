package com.cgsplits;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.google.gson.Gson;
import java.io.File;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import net.runelite.client.util.Filepath;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Resets share resets.json; runs that entered the Hunllef room keep a file each. */
public class RunStoreFilesTest
{
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private final Gson gson = new Gson();
	private ScheduledExecutorService executor;
	private Path dir;
	private Path runsDir;
	private Path resetsFile;

	@Before
	public void setUp() throws Exception
	{
		executor = Executors.newSingleThreadScheduledExecutor();
		dir = folder.getRoot().toPath();
		runsDir = dir.resolve("runs");
		resetsFile = dir.resolve("resets.json");
		Files.createDirectories(runsDir);
	}

	@After
	public void tearDown()
	{
		executor.shutdownNow();
	}

	@Test
	public void oldResetFilesMoveIntoOneFile() throws Exception
	{
		writeRunFile(entered(1000));
		writeRunFile(reset(2000));
		writeRunFile(reset(3000));

		RunStore store = load();
		assertEquals(3, store.getRuns().size());

		// The entered run keeps its file; the resets' files are gone, into resets.json
		assertTrue(Files.exists(runsDir.resolve("1000.json")));
		assertFalse(Files.exists(runsDir.resolve("2000.json")));
		assertFalse(Files.exists(runsDir.resolve("3000.json")));
		assertEquals(2, savedResets().size());

		// Nothing lost when loading again from the new layout
		assertEquals(3, load().getRuns().size());
	}

	@Test
	public void newRunsGoToTheRightFile() throws Exception
	{
		RunStore store = load();
		store.save(reset(1000));
		store.save(reset(2000));
		store.save(entered(3000));
		flush();

		assertEquals(2, savedResets().size());
		assertTrue(Files.exists(runsDir.resolve("3000.json")));
		assertFalse(Files.exists(runsDir.resolve("1000.json")));
		// One run per line
		assertEquals(4, Files.readAllLines(resetsFile, StandardCharsets.UTF_8).size());

		assertTrue(store.delete(store.getRuns().get(2))); // the reset at 1000, oldest last
		flush();
		assertEquals(1, savedResets().size());
		assertEquals(2000, savedResets().get(0).getStartedAt());

		assertEquals(2, load().getRuns().size());
	}

	@Test
	public void moveCutShortIsNotCountedTwice() throws Exception
	{
		// resets.json was written but the client closed before the old file was deleted
		writeRunFile(reset(2000));
		Files.write(resetsFile, ("[\n" + gson.toJson(reset(2000)) + "\n]\n").getBytes(StandardCharsets.UTF_8));

		RunStore store = load();
		assertEquals(1, store.getRuns().size());
		assertFalse(Files.exists(runsDir.resolve("2000.json")));
		assertEquals(1, savedResets().size());
	}

	@Test
	public void pinsAndNotesAreSavedWithTheRun() throws Exception
	{
		RunStore store = load();
		store.save(entered(1000));
		flush();

		Run run = store.getRuns().get(0);
		assertTrue(store.setPinned(run, true));
		assertTrue(store.setNote(run, "  first sub 6  "));
		flush();

		Run loaded = load().getRuns().get(0);
		assertTrue(loaded.isPinned());
		assertEquals("first sub 6", loaded.getNote());

		// Too long is cut short; blank removes it
		RunStore again = load();
		Run reloaded = again.getRuns().get(0);
		again.setNote(reloaded, new String(new char[200]).replace('\0', 'x'));
		assertEquals(RunStore.MAX_NOTE_LENGTH, reloaded.getNote().length());
		again.setNote(reloaded, "   ");
		again.setPinned(reloaded, false);
		flush();
		Run cleared = load().getRuns().get(0);
		assertFalse(cleared.isPinned());
		assertEquals(null, cleared.getNote());
	}

	private RunStore load() throws Exception
	{
		RunStore store = new RunStore(gson, executor);
		store.load(filepath(dir));
		flush();
		return store;
	}

	/** Waits for the store's background saves to finish. */
	private void flush() throws Exception
	{
		executor.submit(() ->
		{
		}).get(10, TimeUnit.SECONDS);
	}

	private List<Run> savedResets() throws Exception
	{
		String json = new String(Files.readAllBytes(resetsFile), StandardCharsets.UTF_8);
		return java.util.Arrays.asList(gson.fromJson(json, Run[].class));
	}

	private void writeRunFile(Run run) throws Exception
	{
		File file = runsDir.resolve(run.getStartedAt() + ".json").toFile();
		Files.write(file.toPath(), gson.toJson(run).getBytes(StandardCharsets.UTF_8));
	}

	/** RuneLite only hands plugins a Filepath for their own folder; tests make one for a temp folder. */
	private static Filepath filepath(Path path) throws Exception
	{
		Constructor<Filepath> constructor = Filepath.class.getDeclaredConstructor(Path.class, Path.class);
		constructor.setAccessible(true);
		return constructor.newInstance(path, path);
	}

	private static Run reset(long startedAt)
	{
		Run run = new Run();
		run.setStartedAt(startedAt);
		run.setMode(Run.Mode.CORRUPTED);
		run.setEndReason(Run.EndReason.LEFT);
		run.setTicks(40);
		return run;
	}

	private static Run entered(long startedAt)
	{
		Run run = reset(startedAt);
		run.setEndReason(Run.EndReason.DIED);
		run.setTicks(300);
		run.getSplits().put(Milestone.FIRST_WEAPON, 60);
		run.getSplits().put(Milestone.BOSS_ROOM, 200);
		run.setArmourAtEnter(Armour.FULL);
		return run;
	}
}
