package com.cgsplits;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

/**
 * Stores every run (completed or not) in the plugin's data folder, .runelite/plugin-data/cg-splits/,
 * and derives the PB, best splits and aggregate stats from them. Runs that reached the Hunllef
 * room each get their own JSON file in runs/. Resets (runs that never got there) are small and
 * many, so they all share one file, resets.json, with a run per line. All file access goes
 * through RuneLite's {@link Filepath}.
 */
@Slf4j
@Singleton
public class RunStore
{
	private static final String PLAY_TIME_FILE = "playtime.json";
	private static final String RESETS_FILE = "resets.json";

	/** Where runs that entered the Hunllef room are saved; set by {@link #load(Filepath)} when the plugin starts. */
	private volatile Filepath runsDir;
	/** Every reset, next to the runs folder; set by {@link #load(Filepath)}. */
	private volatile Filepath resetsFile;
	/** Overall play time, next to the runs folder; set by {@link #load(Filepath)}. */
	private volatile Filepath playTimeFile;

	private final Gson gson;
	/** For resets.json, which keeps each run on one line. */
	private final Gson compactGson;
	private final ScheduledExecutorService executor;
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

	/** Corrupted runs only, newest first. Replaced wholesale, never mutated, so reads need no lock. */
	private volatile List<Run> runs = new ArrayList<>();
	private volatile Run personalBest;
	private volatile Map<Milestone, Integer> bestSplits = new EnumMap<>(Milestone.class);
	private volatile Map<Milestone, Integer> bestTicks = new EnumMap<>(Milestone.class);
	private volatile RunStats stats = RunStats.of(new ArrayList<>());
	/** Pinned runs, newest first. */
	private volatile List<Run> pinned = Collections.emptyList();

	@Inject
	RunStore(Gson gson, ScheduledExecutorService executor)
	{
		this.gson = gson.newBuilder().setPrettyPrinting().create();
		this.compactGson = gson;
		this.executor = executor;
	}

	/** Called (on the thread that changed the data) whenever runs are loaded or saved. */
	public void addListener(Runnable listener)
	{
		listeners.add(listener);
	}

	public void removeListener(Runnable listener)
	{
		listeners.remove(listener);
	}

	/**
	 * Loads every saved run from the plugin's data folder. Resets saved as their own files by
	 * older versions are moved into resets.json, and their files deleted once it's written.
	 *
	 * @param pluginDirectory the folder RuneLite gives this plugin (see {@code Plugin#getPluginDirectory})
	 */
	public synchronized void load(Filepath pluginDirectory)
	{
		playTimeFile = pluginDirectory.joinSegment(PLAY_TIME_FILE);
		resetsFile = pluginDirectory.joinSegment(RESETS_FILE);
		runsDir = pluginDirectory.joinSegment("runs");

		List<Run> loaded = new ArrayList<>(readResets(resetsFile));
		Set<Long> inResetsFile = new HashSet<>();
		for (Run run : loaded)
		{
			inResetsFile.add(run.getStartedAt());
		}

		// Resets that still have a file of their own, to move into resets.json
		List<Filepath> looseResets = new ArrayList<>();
		if (runsDir.isDirectory())
		{
			List<Filepath> files;
			try (Stream<Filepath> walk = runsDir.walk(1))
			{
				files = walk
					.filter(f -> f.isFile() && f.getFileName().endsWith(".json"))
					.collect(Collectors.toList());
			}
			catch (IOException e)
			{
				log.warn("Couldn't list saved Gauntlet runs in {}", runsDir, e);
				files = Collections.emptyList();
			}

			for (Filepath file : files)
			{
				try (Reader reader = file.openBufferedReader())
				{
					Run run = gson.fromJson(reader, Run.class);
					if (!counts(run))
					{
						continue;
					}
					if (neverEntered(run))
					{
						looseResets.add(file);
						// Already in resets.json if a move was cut short (client closed mid-way)
						if (inResetsFile.contains(run.getStartedAt()))
						{
							continue;
						}
					}
					loaded.add(run);
				}
				catch (Exception e)
				{
					log.warn("Skipping unreadable run file {}", file, e);
				}
			}
		}
		update(loaded);
		log.debug("Loaded {} Gauntlet runs", loaded.size());

		if (!looseResets.isEmpty())
		{
			Filepath resets = resetsFile;
			List<Run> all = runs;
			executor.execute(() ->
			{
				// Only once every reset is safely in resets.json
				if (!writeResets(resets, all))
				{
					return;
				}
				for (Filepath file : looseResets)
				{
					try
					{
						file.deleteIfExists();
					}
					catch (IOException e)
					{
						log.warn("Couldn't delete {} after moving it into {}", file, resets, e);
					}
				}
				log.debug("Moved {} resets into {}", looseResets.size(), resets);
			});
		}
	}

	/** Runs that count: corrupted, and not entered without a weapon (older versions saved those too). */
	private static boolean counts(Run run)
	{
		if (run == null || !run.isCorrupted() || run.isWeaponlessEnter())
		{
			return false;
		}
		run.migrateLegacySplits();
		return true;
	}

	/** Never reached the Hunllef room, so it's kept in resets.json rather than its own file. */
	static boolean neverEntered(Run run)
	{
		return !run.hasSplit(Milestone.BOSS_ROOM);
	}

	/** Every reset in resets.json, or none if it's missing or unreadable. */
	private List<Run> readResets(Filepath file)
	{
		List<Run> resets = new ArrayList<>();
		if (!file.isFile())
		{
			return resets;
		}
		try (Reader reader = file.openBufferedReader())
		{
			Run[] saved = gson.fromJson(reader, Run[].class);
			if (saved != null)
			{
				for (Run run : saved)
				{
					if (counts(run))
					{
						resets.add(run);
					}
				}
			}
		}
		catch (Exception e)
		{
			log.warn("Couldn't read saved Gauntlet resets from {}", file, e);
		}
		return resets;
	}

	/**
	 * Rewrites resets.json with every reset in {@code all}, oldest first and one per line.
	 * Written to a temporary file that then replaces it, so a client closed mid-write can't
	 * leave it half written.
	 *
	 * @return whether it was written
	 */
	private boolean writeResets(Filepath file, List<Run> all)
	{
		List<Run> resets = new ArrayList<>();
		for (Run run : all)
		{
			if (neverEntered(run))
			{
				resets.add(run);
			}
		}
		resets.sort(Comparator.comparingLong(Run::getStartedAt));

		Filepath temp = null;
		try
		{
			file.getParent().createDirectories();
			temp = file.getParent().createTempFile("resets", ".tmp");
			try (Writer writer = temp.openBufferedWriter())
			{
				writer.write("[");
				for (int i = 0; i < resets.size(); i++)
				{
					writer.write(i == 0 ? "\n" : ",\n");
					compactGson.toJson(resets.get(i), writer);
				}
				writer.write("\n]\n");
			}
			temp.moveTo(file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			return true;
		}
		catch (IOException e)
		{
			log.warn("Failed to save Gauntlet resets to {}", file, e);
			if (temp != null)
			{
				try
				{
					temp.deleteIfExists();
				}
				catch (IOException ignored)
				{
					// Only a leftover temporary file
				}
			}
			return false;
		}
	}

	/** Overall play time saved last time, or zeroes if there's none yet. Call after {@link #load(Filepath)}. */
	public PlayTime loadPlayTime()
	{
		Filepath file = playTimeFile;
		if (file != null && file.isFile())
		{
			try (Reader reader = file.openBufferedReader())
			{
				PlayTime saved = gson.fromJson(reader, PlayTime.class);
				if (saved != null)
				{
					return saved;
				}
			}
			catch (Exception e)
			{
				log.warn("Couldn't read overall play time from {}", file, e);
			}
		}
		return new PlayTime();
	}

	public void savePlayTime(PlayTime playTime)
	{
		Filepath file = playTimeFile;
		if (file == null)
		{
			return;
		}
		executor.execute(() ->
		{
			try
			{
				file.getParent().createDirectories();
				try (Writer writer = file.openBufferedWriter())
				{
					gson.toJson(playTime, writer);
				}
			}
			catch (IOException e)
			{
				log.warn("Failed to save overall play time to {}", file, e);
			}
		});
	}

	public synchronized void save(Run run)
	{
		if (!run.isCorrupted())
		{
			executor.execute(() -> write(run));
			return;
		}

		List<Run> updated = new ArrayList<>(runs);
		updated.add(run);
		update(updated);

		Filepath resets = resetsFile;
		if (neverEntered(run) && resets != null)
		{
			// Every reset so far, as of now: saves run in order, so the newest write wins
			List<Run> all = runs;
			executor.execute(() -> writeResets(resets, all));
		}
		else
		{
			executor.execute(() -> write(run));
		}
	}

	/**
	 * Removes a run for good: its file, and its part in the PB, best splits and stats. For runs
	 * that shouldn't count, like a test kill. The file is deleted on the same background thread
	 * as saves, so it can't be written back by a save that was still pending.
	 *
	 * @return false if the run wasn't saved (or was already deleted)
	 */
	public synchronized boolean delete(Run run)
	{
		List<Run> updated = new ArrayList<>(runs);
		if (!updated.remove(run))
		{
			return false;
		}
		update(updated);

		Filepath dir = runsDir;
		if (dir == null)
		{
			return true;
		}
		Filepath file = dir.joinSegment(run.getStartedAt() + ".json");
		Filepath resets = resetsFile;
		List<Run> all = runs;
		executor.execute(() ->
		{
			try
			{
				if (neverEntered(run) && resets != null)
				{
					writeResets(resets, all);
				}
				// A reset can still have its own file if it hasn't been moved yet
				file.deleteIfExists();
			}
			catch (IOException e)
			{
				log.warn("Failed to delete Gauntlet run {}", file, e);
			}
		});
		return true;
	}

	/** Corrupted runs, newest first. */
	public List<Run> getRuns()
	{
		return runs;
	}

	/**
	 * Fastest completed corrupted run other than {@code run}, or null. Used to colour a run's
	 * splits: a new PB is compared against the PB it beat, not against itself.
	 */
	public Run getPersonalBestExcluding(Run run)
	{
		Run best = null;
		for (Run other : runs)
		{
			if (other != run && other.isCompleted() && (best == null || other.getTicks() < best.getTicks()))
			{
				best = other;
			}
		}
		return best;
	}

	/**
	 * Best (lowest) tick a recorded split was ever reached at, counted from the run start.
	 * Worked out once when runs change, since the timer overlay asks for it every frame.
	 */
	public Integer bestTick(Milestone milestone)
	{
		return bestTicks.get(milestone);
	}

	/** Fastest completed corrupted run, or null. */
	public Run getPersonalBest()
	{
		return personalBest;
	}

	/** Best-ever tick each milestone was reached at, across all corrupted runs. */
	public Map<Milestone, Integer> getBestSplits()
	{
		return bestSplits;
	}

	public RunStats getStats()
	{
		return stats;
	}

	/** Runs pinned in the sidebar, newest first. */
	public List<Run> getPinned()
	{
		return pinned;
	}

	/**
	 * Pins or unpins a run and saves that to its file (or resets.json), so it stays pinned
	 * after a restart.
	 *
	 * @return false if the run isn't saved (e.g. it was deleted)
	 */
	public synchronized boolean setPinned(Run run, boolean pin)
	{
		if (!runs.contains(run))
		{
			return false;
		}
		run.setPinned(pin ? Boolean.TRUE : null);
		saveEdited(run);
		return true;
	}

	/** Longest note a run can have, so it fits on a couple of lines in the sidebar. */
	static final int MAX_NOTE_LENGTH = 80;

	/**
	 * Sets a run's note and saves it with the run. Blank removes it; longer than
	 * {@link #MAX_NOTE_LENGTH} is cut short.
	 *
	 * @return false if the run isn't saved (e.g. it was deleted)
	 */
	public synchronized boolean setNote(Run run, String note)
	{
		if (!runs.contains(run))
		{
			return false;
		}
		String trimmed = note == null ? "" : note.trim();
		if (trimmed.length() > MAX_NOTE_LENGTH)
		{
			trimmed = trimmed.substring(0, MAX_NOTE_LENGTH).trim();
		}
		run.setNote(trimmed.isEmpty() ? null : trimmed);
		saveEdited(run);
		return true;
	}

	/** Refreshes the sidebar and rewrites the file holding a run that was changed in place. */
	private void saveEdited(Run run)
	{
		update(new ArrayList<>(runs));

		Filepath resets = resetsFile;
		if (neverEntered(run) && resets != null)
		{
			List<Run> all = runs;
			executor.execute(() -> writeResets(resets, all));
		}
		else
		{
			executor.execute(() -> write(run));
		}
	}

	private void update(List<Run> newRuns)
	{
		newRuns.sort(Comparator.comparingLong(Run::getStartedAt).reversed());

		Run pb = null;
		Map<Milestone, Integer> best = new EnumMap<>(Milestone.class);
		Map<Milestone, Integer> ticks = new EnumMap<>(Milestone.class);
		for (Run run : newRuns)
		{
			run.getSplits().forEach((milestone, tick) ->
			{
				if (milestone != null && tick != null)
				{
					ticks.merge(milestone, tick, Math::min);
				}
			});
			if (run.isCompleted() && (pb == null || run.getTicks() < pb.getTicks()))
			{
				pb = run;
			}
			for (Milestone milestone : Milestone.values())
			{
				Integer time = run.splitTime(milestone);
				if (time != null)
				{
					best.merge(milestone, time, Math::min);
				}
			}
		}

		List<Run> pins = new ArrayList<>();
		for (Run run : newRuns)
		{
			if (run.isPinned())
			{
				pins.add(run);
			}
		}

		runs = Collections.unmodifiableList(newRuns);
		personalBest = pb;
		bestSplits = best;
		bestTicks = ticks;
		stats = RunStats.of(newRuns);
		pinned = Collections.unmodifiableList(pins);

		for (Runnable listener : listeners)
		{
			listener.run();
		}
	}

	private void write(Run run)
	{
		Filepath dir = runsDir;
		if (dir == null)
		{
			log.warn("Not saving Gauntlet run: data folder not set up");
			return;
		}
		Filepath file = dir.joinSegment(run.getStartedAt() + ".json");
		try
		{
			dir.createDirectories();
			try (Writer writer = file.openBufferedWriter())
			{
				gson.toJson(run, writer);
			}
		}
		catch (IOException e)
		{
			log.warn("Failed to save Gauntlet run to {}", file, e);
		}
	}
}
