package com.cgsplits;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.inject.Inject;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JSeparator;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/**
 * Sidebar tab, in two views. Run Overview (shown first): the last (or selected) run's splits, your
 * PB, pinned runs and every logged run, filtered and sorted. Stats: paceman-style stats and splits
 * across every run, including incomplete ones. Every section but the selected run can be folded
 * from its right-click menu, and stays folded after a restart.
 */
class CGSplitsPanel extends PluginPanel
{
	/** Logged Runs shown per page. */
	private static final int RECENT_PAGE = 10;
	/** The line between T1 / No armour / erm and T2 / T3 in the armour dropdown. */
	private static final Object SEPARATOR = new Object();
	private static final String COLLAPSED_KEY = "collapsed_";
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d/yyyy, HH:mm").withZone(ZoneId.systemDefault());
	private static final Color MUTED = ColorScheme.LIGHT_GRAY_COLOR.darker();
	private static final Color FAILED = new Color(0xFF8C42);

	private final RunStore runStore;
	private final CGSplitsConfig config;
	private final CGSplitsPlugin plugin;
	private final SessionTracker session;
	private final JPanel content = new JPanel(new DynamicGridLayout(0, 1, 0, 4));

	// Stats card: Session and Overall share one card with a toggle; built once, updated every second
	private final JPanel statsCard = card(new DynamicGridLayout(0, 1, 0, 2));
	private final JLabel sessionTab;
	private final JLabel overallTab;
	private final JLabel statRuns;
	private final JLabel statEnters;
	private final JLabel statEph;
	private final JLabel statAvgEnter;
	private final JLabel statArmour;
	private final JLabel statErm;
	private final JLabel statKills;
	private final JLabel statTimeName;
	private final JLabel statTime;
	private final JPanel resetHolder = new JPanel(new CardLayout());
	private final Timer sessionTimer;
	/** Which view of the stats card is showing. */
	private boolean showOverall;
	/** Runs changed while the tab was hidden, so it needs rebuilding when it's next opened. */
	private boolean stale;
	/** Which tab of the splits card is showing; kept when the panel is rebuilt. */
	private String splitsTab = "Main";

	/** Run shown in the detail section; follows the newest run unless the user picked another. */
	private Run selected;
	private long newestSeen;

	private final ConfigManager configManager;
	/** Stats / Run Overview, at the top of the panel. */
	private final JPanel viewTabs = new JPanel(new GridLayout(1, 2));
	private final JLabel statsViewTab;
	private final JLabel runsViewTab;
	/** Showing Run Overview (the first tab) rather than Stats. */
	private boolean showRuns = true;
	/** How Logged Runs are ordered; like the filter, back to newest first after a restart. */
	private JComboBox<RunSort> sortBox;
	private JPanel sortRow;

	// Logged Runs filter: built once, so what's typed survives the panel being rebuilt
	private final RunFilter filter = new RunFilter();
	private JPanel filterCard;
	private JComboBox<Object> armourBox;
	private final JCheckBox[] weaponBoxes = new JCheckBox[RunFilter.WEAPONS.length];
	private JTextField prepField;
	private JTextField finishField;
	private JLabel filterError;
	private JLabel filterCount;
	/** "Filter" / "Filter (2)" on the Logged Runs header; replaced each rebuild. */
	private JLabel filterLink;
	private boolean filterOpen;
	/** Set while Clear resets the controls, so they don't each re-filter the list. */
	private boolean clearingFilter;
	/** The logged runs themselves, rebuilt on their own when the filter changes. */
	private final JPanel recentList = new JPanel(new DynamicGridLayout(0, 1, 0, 2));
	/** Which page of Logged Runs is showing, from 0. */
	private int recentPage;
	/** The run box's title ("Last Run" and the date) and the box, swapped on their own when a run is clicked. */
	private JComponent runBoxTitle;
	private JComponent runBox;

	@Inject
	CGSplitsPanel(RunStore runStore, CGSplitsConfig config, CGSplitsPlugin plugin, ConfigManager configManager)
	{
		this.runStore = runStore;
		this.config = config;
		this.plugin = plugin;
		this.session = plugin.getSession();
		this.configManager = configManager;

		setBorder(new EmptyBorder(10, 10, 10, 10));
		setLayout(new BorderLayout());
		content.setBackground(ColorScheme.DARK_GRAY_COLOR);
		add(content, BorderLayout.NORTH);

		JPanel tabs = new JPanel(new GridLayout(1, 2));
		tabs.setOpaque(false);
		sessionTab = tab("Session", () -> showStats(false));
		overallTab = tab("Overall", () -> showStats(true));
		tabs.add(sessionTab);
		tabs.add(overallTab);
		statsCard.add(tabs);

		statRuns = statRow("Runs")[1];
		statEnters = statRow("Hunllef Enters")[1];
		statEph = statRow("Enters Per Hour")[1];
		statAvgEnter = statRow("Average Enter")[1];
		statArmour = statRow("T1/No Arm")[1];
		statErm = statRow(Armour.ERM.getDisplayName())[1];
		statKills = statRow("Kills")[1];
		JLabel[] time = statRow("Session Time");
		statTimeName = time[0];
		statTime = time[1];
		((JPanel) statKills.getParent()).setToolTipText("Hunllef kills, and the share of enters that ended in one");

		// Reset only applies to the session; on Overall its space is kept so the card doesn't jump
		JButton reset = new JButton("Reset Session");
		reset.setFont(FontManager.getRunescapeSmallFont());
		reset.setFocusable(false);
		reset.addActionListener(e ->
		{
			session.reset(System.currentTimeMillis());
			updateStats();
		});
		JPanel noReset = new JPanel();
		noReset.setOpaque(false);
		resetHolder.setOpaque(false);
		resetHolder.add(reset, "session");
		resetHolder.add(noReset, "overall");
		statsCard.add(resetHolder);

		// Only tick while the tab is actually on screen; onActivate catches it up when opened
		sessionTimer = new Timer(1000, e ->
		{
			if (isShowing())
			{
				updateStats();
			}
		});
		sessionTimer.start();

		viewTabs.setOpaque(false);
		statsViewTab = tab("Stats", () -> showView(false));
		runsViewTab = tab("Run Overview", () -> showView(true));
		for (JLabel view : new JLabel[]{runsViewTab, statsViewTab})
		{
			view.setFont(FontManager.getRunescapeBoldFont());
			viewTabs.add(view);
		}

		recentList.setOpaque(false);
		buildFilterCard();
		buildSortRow();

		updateStats();
		refresh();
	}

	private void showView(boolean runs)
	{
		showRuns = runs;
		refresh();
	}

	void shutDown()
	{
		sessionTimer.stop();
	}

	/**
	 * Runs were loaded or saved. Rebuilding the panel is the most work the plugin does, and a run
	 * is saved right as you leave the instance, so it's put off until the tab is opened.
	 */
	void runsChanged()
	{
		if (isShowing())
		{
			refresh();
		}
		else
		{
			stale = true;
		}
	}

	@Override
	public void onActivate()
	{
		if (stale)
		{
			refresh();
		}
		else
		{
			updateStats();
		}
	}

	private static String hex(Color color)
	{
		return String.format("#%02X%02X%02X", color.getRed(), color.getGreen(), color.getBlue());
	}

	private void showStats(boolean overall)
	{
		showOverall = overall;
		updateStats();
	}

	/**
	 * A clickable tab label for the top of a card; style it with {@link #styleTab}. Switches on
	 * mouse press: Swing drops mouseClicked if the mouse moves even a pixel between press and
	 * release, which made quick clicks miss.
	 */
	private static JLabel tab(String text, Runnable onClick)
	{
		JLabel tab = new JLabel(text, SwingConstants.CENTER);
		tab.setFont(FontManager.getRunescapeSmallFont());
		tab.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		tab.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e))
				{
					onClick.run();
				}
			}
		});
		return tab;
	}

	private static void styleTab(JLabel tab, boolean active)
	{
		tab.setForeground(active ? Color.WHITE : MUTED);
		tab.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 2, 0, active ? ColorScheme.BRAND_ORANGE : ColorScheme.MEDIUM_GRAY_COLOR),
			new EmptyBorder(2, 0, 3, 0)));
	}

	/** Adds a "name ... value" row to the stats card; returns {name, value}. */
	private JLabel[] statRow(String name)
	{
		JPanel row = row(name, MUTED, "", Color.WHITE, FontManager.getRunescapeSmallFont());
		statsCard.add(row);
		BorderLayout layout = (BorderLayout) row.getLayout();
		return new JLabel[]{
			(JLabel) layout.getLayoutComponent(BorderLayout.WEST),
			(JLabel) layout.getLayoutComponent(BorderLayout.EAST)};
	}

	private void updateStats()
	{
		styleTab(sessionTab, !showOverall);
		styleTab(overallTab, showOverall);
		((CardLayout) resetHolder.getLayout()).show(resetHolder, showOverall ? "overall" : "session");
		if (showOverall)
		{
			showOverallStats();
		}
		else
		{
			showSessionStats();
		}
	}

	private void showSessionStats()
	{
		SessionTracker.Snapshot s = session.snapshot(System.currentTimeMillis());
		statRuns.setText(String.valueOf(s.getRuns()));
		statEnters.setText(String.valueOf(s.getEnters()));
		statEph.setText(s.getEnters() > 0 ? TimeFormat.ephPrecise(s.getEntersPerHour()) : "-");
		((JPanel) statEph.getParent()).setToolTipText("Enters per hour of session time");
		statAvgEnter.setText(s.getEnters() > 0 ? TimeFormat.ticks(s.getAverageEnterTicks()) : "-");
		statArmour.setText(s.entersWith(Armour.FULL) + "/" + s.entersWith(Armour.NONE));
		statKills.setText(kills(s.getKills(), s.getEnters()));

		// The erm row stays hidden until someone actually does one
		SessionTracker.EnterStats erm = s.getByArmour().get(Armour.ERM);
		statErm.setText(erm == null ? "-" : TimeFormat.ticks(erm.getAverageTicks()) + " (" + erm.getCount() + ")");
		statErm.getParent().setVisible(erm != null);

		statTimeName.setText("Session Time");
		((JPanel) statTime.getParent()).setToolTipText("Counts between runs too, but pauses after "
			+ SessionTracker.PAUSE_AFTER_TICKS_OUTSIDE + " ticks outside the instance");
		if (!s.isActive())
		{
			statTime.setText("Not started");
		}
		else if (s.isPaused())
		{
			statTime.setText("<html>" + TimeFormat.duration(s.getElapsedMs())
				+ " <font color='" + hex(config.behindColor()) + "'>(paused)</font></html>");
		}
		else
		{
			statTime.setText(TimeFormat.duration(s.getElapsedMs()));
		}
	}

	/** Every saved run, plus play time counted across all sessions since it was first tracked. */
	private void showOverallStats()
	{
		RunStats stats = runStore.getStats();
		RunStats.MilestoneStats enters = stats.getMilestones().get(Milestone.BOSS_ROOM);
		int enterCount = enters == null ? 0 : enters.getCount();

		statRuns.setText(String.valueOf(stats.getRuns()));
		statEnters.setText(String.valueOf(enterCount));
		statAvgEnter.setText(enterCount > 0 ? TimeFormat.ticks(enters.getAverageTicks()) : "-");
		statArmour.setText(armourEnters(stats, Armour.FULL) + "/" + armourEnters(stats, Armour.NONE));
		statKills.setText(kills(stats.getCompletions(), enterCount));

		RunStats.MilestoneStats erm = stats.getEnters().get(Armour.ERM);
		statErm.setText(erm == null ? "-" : TimeFormat.ticks(erm.getAverageTicks()) + " (" + erm.getCount() + ")");
		statErm.getParent().setVisible(erm != null);

		// EPH only counts enters made while play time was being tracked; older runs have no play time
		PlayTime playTime = session.overall(System.currentTimeMillis());
		double hours = playTime.getMs() / 3_600_000.0;
		statEph.setText(playTime.getEnters() > 0 && hours > 0 ? TimeFormat.ephPrecise(playTime.getEnters() / hours) : "-");
		String since = playTime.getSince() == 0 ? "" : " since " + DATE.format(Instant.ofEpochMilli(playTime.getSince()));
		((JPanel) statEph.getParent()).setToolTipText("Enters per hour of play time" + since);

		statTimeName.setText("Play Time");
		statTime.setText(playTime.getSince() == 0 ? "-" : TimeFormat.duration(playTime.getMs()));
		((JPanel) statTime.getParent()).setToolTipText("All session time" + since + ", including sessions you reset");
	}

	/** "6 (67%)": kills, and the share of enters that ended in one. */
	private static String kills(int kills, int enters)
	{
		return enters > 0 ? kills + " (" + Math.round(100.0 * kills / enters) + "%)" : String.valueOf(kills);
	}

	private static int armourEnters(RunStats stats, Armour armour)
	{
		RunStats.MilestoneStats e = stats.getEnters().get(armour);
		return e == null ? 0 : e.getCount();
	}

	/** Rebuild the panel from the store. Must be called on the Swing EDT. */
	void refresh()
	{
		stale = false;
		List<Run> runs = runStore.getRuns();
		if (runs.isEmpty())
		{
			selected = null;
			newestSeen = 0;
		}
		else
		{
			Run newest = runs.get(0);
			if (selected == null || newest.getStartedAt() > newestSeen)
			{
				selected = newest;
			}
			newestSeen = newest.getStartedAt();
		}

		content.removeAll();
		styleTab(statsViewTab, !showRuns);
		styleTab(runsViewTab, showRuns);
		content.add(viewTabs);

		if (showRuns)
		{
			addRunOverview(runs);
		}
		else
		{
			// Stats (Session/Overall), then Splits (Main/Prep/Hunllef)
			content.add(sectionHeader("Stats", "stats", null));
			if (!isCollapsed("stats"))
			{
				content.add(statsCard);
			}
			updateStats();

			content.add(sectionHeader("Splits", "splits", null));
			if (!isCollapsed("splits"))
			{
				content.add(splitsCard(runStore.getStats()));
			}
		}

		content.revalidate();
		content.repaint();
	}

	/** Personal Best, the selected run, Pinned, then Logged Runs with its sort and filter. */
	private void addRunOverview(List<Run> runs)
	{
		// Your fastest completed run, always at the top, its time in the best colour
		content.add(header("Personal Best"));
		Run pb = runStore.getPersonalBest();
		content.add(pb == null ? muted("No completed runs yet.") : historyRow(pb, config.bestColor()));

		runBoxTitle = runHeader(runs.isEmpty() || selected == runs.get(0) ? "Last Run" : "Selected Run", selected);
		runBox = selected == null ? muted("No runs yet. Enter the Corrupted Gauntlet to start one.") : lastRunCard(selected);
		content.add(runBoxTitle);
		content.add(runBox);

		content.add(sectionHeader("Pinned", "pinned", null));
		if (!isCollapsed("pinned"))
		{
			List<Run> pinned = runStore.getPinned();
			if (pinned.isEmpty())
			{
				content.add(muted("Right-click a run and pick Pin Run to keep it here."));
			}
			for (Run run : pinned)
			{
				content.add(historyRow(run, null));
			}
		}

		filterLink = new JLabel();
		filterLink.setFont(FontManager.getRunescapeSmallFont());
		filterLink.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		filterLink.setToolTipText("Filter Logged Runs by gear and times");
		filterLink.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e))
				{
					toggleFilter();
				}
			}
		});
		content.add(sectionHeader("Logged Runs", "logged", filterLink));
		if (!isCollapsed("logged"))
		{
			content.add(sortRow);
			if (filterOpen)
			{
				content.add(filterCard);
			}
			content.add(recentList);
		}
		refreshRecent();
	}

	/**
	 * Shows or hides the filter card on its own, just above the list. Rebuilding the whole panel
	 * for this threw away and recreated every section and row (and saved the folded state to the
	 * config), which made the sidebar flicker.
	 */
	private void toggleFilter()
	{
		filterOpen = !filterOpen;
		int listIndex = content.getComponentZOrder(recentList);
		if (listIndex < 0)
		{
			// Logged Runs is folded away, so the list isn't on screen: unfold it to show the filter
			if (filterOpen)
			{
				setCollapsed("logged", false);
				refresh();
			}
			else
			{
				styleFilterLink();
			}
			return;
		}

		if (filterOpen)
		{
			content.add(filterCard, listIndex);
		}
		else
		{
			content.remove(filterCard);
		}
		styleFilterLink();
		content.revalidate();
		content.repaint();
	}

	/** "Filter", or "Filter (2)" with two filters set; orange while it's open or filtering. */
	private void styleFilterLink()
	{
		if (filterLink != null)
		{
			int active = filter.activeCount();
			filterLink.setText(active == 0 ? "Filter" : "Filter (" + active + ")");
			filterLink.setForeground(active > 0 || filterOpen ? ColorScheme.BRAND_ORANGE : ColorScheme.LIGHT_GRAY_COLOR);
		}
	}

	/** "Sort" and its dropdown, above Logged Runs. */
	private void buildSortRow()
	{
		sortBox = new JComboBox<>(RunSort.values());
		sortBox.setFont(FontManager.getRunescapeSmallFont());
		sortBox.setFocusable(false);
		sortBox.setPreferredSize(new Dimension(140, 20));
		sortBox.setToolTipText("Order of the runs below");
		sortBox.addActionListener(e -> filterChanged());
		sortRow = labelled("Sort", sortBox);
	}

	/**
	 * Logged runs that entered the Hunllef room (resets would just be noise), filtered and sorted,
	 * a page at a time. Rebuilt on its own when the filter changes, so typing isn't interrupted.
	 */
	private void refreshRecent()
	{
		int total = 0;
		List<Run> matching = new ArrayList<>();
		for (Run run : runStore.getRuns())
		{
			if (run.hasSplit(Milestone.BOSS_ROOM))
			{
				total++;
				if (filter.matches(run))
				{
					matching.add(run);
				}
			}
		}

		matching = ((RunSort) sortBox.getSelectedItem()).sort(matching);

		int active = filter.activeCount();
		filterCount.setText(active == 0 ? total + " runs" : matching.size() + " of " + total + " runs match");
		styleFilterLink();

		recentList.removeAll();
		if (matching.isEmpty())
		{
			recentList.add(muted(total == 0 ? "No runs have entered the Hunllef room yet." : "No runs match the filter."));
		}
		// One page at a time, so the list stays short under the selected run; the page is kept
		// when a run is clicked, and pulled back in range if runs were deleted
		int pages = Math.max(1, (matching.size() + RECENT_PAGE - 1) / RECENT_PAGE);
		recentPage = Math.max(0, Math.min(recentPage, pages - 1));
		int from = recentPage * RECENT_PAGE;
		for (int i = from; i < Math.min(from + RECENT_PAGE, matching.size()); i++)
		{
			recentList.add(historyRow(matching.get(i), null));
		}
		if (pages > 1)
		{
			recentList.add(pager(pages));
		}
		recentList.revalidate();
		recentList.repaint();
	}

	/** [First] [<] Page 2 of 30 [>] [Last], under Logged Runs. */
	private JPanel pager(int pages)
	{
		JPanel pager = new JPanel(new BorderLayout(4, 0));
		pager.setOpaque(false);
		pager.setBorder(new EmptyBorder(4, 0, 0, 0));

		boolean back = recentPage > 0;
		boolean forward = recentPage < pages - 1;
		JPanel left = new JPanel(new GridLayout(1, 2, 3, 0));
		left.setOpaque(false);
		left.add(pageButton("First", null, 0, back));
		left.add(pageButton(null, Arrow.Direction.LEFT, recentPage - 1, back));
		JPanel right = new JPanel(new GridLayout(1, 2, 3, 0));
		right.setOpaque(false);
		right.add(pageButton(null, Arrow.Direction.RIGHT, recentPage + 1, forward));
		right.add(pageButton("Last", null, pages - 1, forward));

		JLabel where = label("Page " + (recentPage + 1) + " of " + pages, Color.WHITE, FontManager.getRunescapeSmallFont());
		where.setHorizontalAlignment(SwingConstants.CENTER);
		pager.add(left, BorderLayout.WEST);
		pager.add(where, BorderLayout.CENTER);
		pager.add(right, BorderLayout.EAST);
		return pager;
	}

	/**
	 * A boxed page button showing {@code text} or an arrow. Greyed out and unclickable when
	 * there's nowhere to go, e.g. the left arrow on page 1; lights up under the mouse otherwise.
	 */
	private JLabel pageButton(String text, Arrow.Direction arrow, int page, boolean enabled)
	{
		Color color = enabled ? Color.WHITE : MUTED;
		JLabel button = label(text == null ? "" : text, color, FontManager.getRunescapeSmallFont());
		if (arrow != null)
		{
			button.setIcon(new Arrow(arrow, color));
			button.setToolTipText(arrow == Arrow.Direction.LEFT ? "Previous page" : "Next page");
		}
		button.setHorizontalAlignment(SwingConstants.CENTER);
		button.setOpaque(true);
		button.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		button.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(enabled ? ColorScheme.MEDIUM_GRAY_COLOR : ColorScheme.DARKER_GRAY_HOVER_COLOR),
			new EmptyBorder(2, 5, 2, 5)));
		if (!enabled)
		{
			return button;
		}
		button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		button.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e))
				{
					recentPage = page;
					refreshRecent();
				}
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				button.setBackground(ColorScheme.DARKER_GRAY_HOVER_COLOR);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				button.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			}
		});
		return button;
	}

	private boolean isCollapsed(String section)
	{
		return Boolean.parseBoolean(configManager.getConfiguration(CGSplitsConfig.GROUP, COLLAPSED_KEY + section));
	}

	/** Saved in the plugin's own config, so folded sections stay folded after a restart. */
	private void setCollapsed(String section, boolean collapsed)
	{
		if (collapsed)
		{
			configManager.setConfiguration(CGSplitsConfig.GROUP, COLLAPSED_KEY + section, true);
		}
		else
		{
			configManager.unsetConfiguration(CGSplitsConfig.GROUP, COLLAPSED_KEY + section);
		}
	}

	/**
	 * A section title with a fold arrow. Folding is in its right-click menu rather than on a
	 * plain click, so it can't happen by accident. {@code extra} sits on the right.
	 */
	private JPanel sectionHeader(String title, String section, JComponent extra)
	{
		boolean collapsed = isCollapsed(section);
		JLabel name = header(title);
		name.setIcon(new Arrow(!collapsed));
		name.setIconTextGap(5);

		JPanel header = new JPanel(new BorderLayout());
		header.setOpaque(false);
		header.add(name, BorderLayout.WEST);
		if (extra != null)
		{
			extra.setBorder(name.getBorder());
			header.add(extra, BorderLayout.EAST);
		}
		name.setToolTipText("Right-click to " + (collapsed ? "show" : "hide") + " " + title);

		JPopupMenu menu = new JPopupMenu();
		JMenuItem fold = new JMenuItem(collapsed ? "Show " + title : "Hide " + title);
		fold.addActionListener(e ->
		{
			setCollapsed(section, !collapsed);
			refresh();
		});
		menu.add(fold);
		header.setComponentPopupMenu(menu);
		inheritPopupMenu(header);
		return header;
	}

	/**
	 * A small painted triangle, since the RuneScape fonts may not have arrow characters: on a
	 * section title it points down when the section is open and right when it's folded; the
	 * page buttons use left and right.
	 */
	private static final class Arrow implements Icon
	{
		enum Direction
		{
			DOWN, RIGHT, LEFT
		}

		private static final int SIZE = 9;
		private final Direction direction;
		private final Color color;

		/** A section title's arrow. */
		Arrow(boolean open)
		{
			this(open ? Direction.DOWN : Direction.RIGHT, MUTED);
		}

		Arrow(Direction direction, Color color)
		{
			this.direction = direction;
			this.color = color;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(color);
			Polygon triangle = new Polygon();
			switch (direction)
			{
				case DOWN:
					triangle.addPoint(x, y + 2);
					triangle.addPoint(x + SIZE, y + 2);
					triangle.addPoint(x + SIZE / 2, y + SIZE - 1);
					break;
				case LEFT:
					triangle.addPoint(x + SIZE - 2, y);
					triangle.addPoint(x + SIZE - 2, y + SIZE);
					triangle.addPoint(x + 1, y + SIZE / 2);
					break;
				default:
					triangle.addPoint(x + 2, y);
					triangle.addPoint(x + 2, y + SIZE);
					triangle.addPoint(x + SIZE - 1, y + SIZE / 2);
					break;
			}
			g2.fill(triangle);
			g2.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return SIZE;
		}

		@Override
		public int getIconHeight()
		{
			return SIZE;
		}
	}

	/**
	 * The Logged Runs filter: armour, which weapons were tier 3, and the slowest preparation and
	 * finish to show. Changes apply straight away.
	 */
	private void buildFilterCard()
	{
		filterCard = card(new DynamicGridLayout(0, 1, 0, 4));
		Font small = FontManager.getRunescapeSmallFont();

		armourBox = new JComboBox<>();
		for (RunFilter.ArmourChoice choice : RunFilter.ArmourChoice.values())
		{
			if (choice == RunFilter.ArmourChoice.T2)
			{
				armourBox.addItem(SEPARATOR);
			}
			armourBox.addItem(choice);
		}
		armourBox.setRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus)
			{
				if (value == SEPARATOR)
				{
					JPanel line = new JPanel(new BorderLayout());
					line.setBackground(list.getBackground());
					line.setBorder(new EmptyBorder(3, 2, 3, 2));
					line.add(new JSeparator(), BorderLayout.CENTER);
					return line;
				}
				return super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
			}
		});
		armourBox.setFont(small);
		armourBox.setFocusable(false);
		armourBox.setPreferredSize(new Dimension(90, 20));
		armourBox.addActionListener(e ->
		{
			Object choice = armourBox.getSelectedItem();
			if (choice == SEPARATOR)
			{
				// The line between the groups can't be picked
				armourBox.setSelectedItem(filter.getArmour());
				return;
			}
			if (!clearingFilter && choice != filter.getArmour())
			{
				filter.setArmour((RunFilter.ArmourChoice) choice);
				filterChanged();
			}
		});
		filterCard.add(labelled("Armour", armourBox));

		filterCard.add(label("Tier 3 weapons", MUTED, small));
		JPanel weapons = new JPanel(new GridLayout(1, RunFilter.WEAPONS.length));
		weapons.setOpaque(false);
		for (int i = 0; i < RunFilter.WEAPONS.length; i++)
		{
			String weapon = RunFilter.WEAPONS[i];
			JCheckBox box = new JCheckBox(weapon);
			box.setFont(small);
			box.setForeground(Color.WHITE);
			box.setOpaque(false);
			box.setFocusable(false);
			box.setToolTipText("Only runs that entered with a perfected " + weapon.toLowerCase());
			box.addItemListener(e ->
			{
				if (clearingFilter)
				{
					return;
				}
				if (box.isSelected())
				{
					filter.getTier3Weapons().add(weapon);
				}
				else
				{
					filter.getTier3Weapons().remove(weapon);
				}
				filterChanged();
			});
			weaponBoxes[i] = box;
			weapons.add(box);
		}
		filterCard.add(weapons);

		prepField = timeField("Only runs that entered the Hunllef room at or under this time, e.g. 1:30");
		finishField = timeField("Only runs completed at or under this time, e.g. 6:00");
		filterCard.add(labelled("Preparation under", prepField));
		filterCard.add(labelled("Finish under", finishField));

		filterError = label("Times look like 1:30 or 6:05.4", ColorScheme.PROGRESS_ERROR_COLOR, small);
		filterError.setVisible(false);
		filterCard.add(filterError);

		filterCount = label("", MUTED, small);
		JLabel clear = label("Clear", ColorScheme.BRAND_ORANGE, small);
		clear.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		clear.setToolTipText("Show every run again");
		clear.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e))
				{
					clearFilter();
				}
			}
		});
		JPanel bottom = new JPanel(new BorderLayout());
		bottom.setOpaque(false);
		bottom.add(filterCount, BorderLayout.WEST);
		bottom.add(clear, BorderLayout.EAST);
		filterCard.add(bottom);
	}

	private static JPanel labelled(String name, JComponent control)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setOpaque(false);
		row.add(label(name, MUTED, FontManager.getRunescapeSmallFont()), BorderLayout.WEST);
		row.add(control, BorderLayout.EAST);
		return row;
	}

	private JTextField timeField(String tooltip)
	{
		JTextField field = new JTextField();
		field.setFont(FontManager.getRunescapeSmallFont());
		field.setPreferredSize(new Dimension(60, 20));
		field.setToolTipText(tooltip);
		field.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				timesChanged();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				timesChanged();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				timesChanged();
			}
		});
		return field;
	}

	/** Applies the typed times; one that can't be read is left out until it's fixed. */
	private void timesChanged()
	{
		if (clearingFilter)
		{
			return;
		}
		boolean valid = true;
		Integer prep = null;
		Integer finish = null;
		String prepText = prepField.getText().trim();
		String finishText = finishField.getText().trim();
		if (!prepText.isEmpty())
		{
			prep = TimeFormat.parseUserTime(prepText);
			valid = prep != null;
		}
		if (!finishText.isEmpty())
		{
			finish = TimeFormat.parseUserTime(finishText);
			valid &= finish != null;
		}
		filterError.setVisible(!valid);
		filterCard.revalidate();

		if (!Objects.equals(prep, filter.getMaxPrepTicks()) || !Objects.equals(finish, filter.getMaxFinishTicks()))
		{
			filter.setMaxPrepTicks(prep);
			filter.setMaxFinishTicks(finish);
			filterChanged();
		}
	}

	private void clearFilter()
	{
		clearingFilter = true;
		try
		{
			armourBox.setSelectedItem(RunFilter.ArmourChoice.ANY);
			for (JCheckBox box : weaponBoxes)
			{
				box.setSelected(false);
			}
			prepField.setText("");
			finishField.setText("");
		}
		finally
		{
			clearingFilter = false;
		}
		filter.clear();
		filterError.setVisible(false);
		filterChanged();
	}

	/** Back to the first page, since the list is a different set of runs now. */
	private void filterChanged()
	{
		recentPage = 0;
		refreshRecent();
	}

	/**
	 * Result and final time across the top, then the gear on the left and the splits on the
	 * right. The date goes on the section title (see {@link #runHeader}). Every line is always
	 * there and the split columns have fixed widths, so the box is the same size whichever run is
	 * shown.
	 */
	private JPanel lastRunCard(Run run)
	{
		JPanel card = card(new BorderLayout(0, 4));
		card.add(row(resultText(run), resultColor(run), finalTime(run), Color.WHITE, FontManager.getRunescapeBoldFont()),
			BorderLayout.NORTH);
		JPanel body = new JPanel(new BorderLayout(6, 0));
		body.setOpaque(false);
		body.add(runSummary(run), BorderLayout.CENTER);
		body.add(splitsTable(run), BorderLayout.EAST);
		card.add(body, BorderLayout.CENTER);
		return card;
	}

	/** "Last Run" or "Selected Run", with the run's date on the right. */
	private JPanel runHeader(String title, Run run)
	{
		JLabel name = header(title);
		JPanel header = new JPanel(new BorderLayout());
		header.setOpaque(false);
		header.add(name, BorderLayout.WEST);
		if (run != null)
		{
			JLabel date = label(DATE.format(Instant.ofEpochMilli(run.getStartedAt())), MUTED, FontManager.getRunescapeSmallFont());
			date.setBorder(name.getBorder());
			header.add(date, BorderLayout.EAST);
		}
		return header;
	}

	/** Widest a run's time can be, e.g. 12:34.5, and a segment, e.g. +1:02.4. */
	private static final String WIDEST_TIME = "88:88.8";
	private static final String WIDEST_SEGMENT = "+8:88.8";

	/** Fixes a cell's width to fit {@code widest}, so the table doesn't move between runs. */
	private static JLabel fixedWidth(JLabel cell, String widest)
	{
		int width = cell.getFontMetrics(cell.getFont()).stringWidth(widest);
		cell.setPreferredSize(new Dimension(width, cell.getPreferredSize().height));
		cell.setMinimumSize(cell.getPreferredSize());
		return cell;
	}

	private static final String[] GEAR_ROWS = {"Armour", "Halberd", "Staff", "Bow"};

	/**
	 * The armour and each weapon's tier on entering the Hunllef room, one to a line. Always the
	 * same lines, blank where there's nothing to show.
	 */
	private JPanel runSummary(Run run)
	{
		Font small = FontManager.getRunescapeSmallFont();
		JPanel summary = new JPanel(new DynamicGridLayout(0, 1, 0, 1));
		summary.setOpaque(false);
		String[] gear = gearText(run);
		for (int i = 0; i < GEAR_ROWS.length; i++)
		{
			if (gear == null)
			{
				summary.add(label(" ", MUTED, small));
				continue;
			}
			boolean none = "--".equals(gear[i]);
			JPanel row = row(GEAR_ROWS[i], MUTED, gear[i], none ? MUTED : Color.WHITE, small);
			if (i == 0)
			{
				row.setToolTipText(armourTooltip(run));
			}
			summary.add(row);
		}
		return topAligned(summary);
	}

	/**
	 * Armour, Halberd, Staff and Bow on entering the Hunllef room: "T1".."T3", or "--" for none.
	 * Null for runs that never entered. Runs saved before every tier was recorded only know the
	 * armour set and which weapons were perfected, so their other weapons show "?".
	 */
	static String[] gearText(Run run)
	{
		if (!run.hasSplit(Milestone.BOSS_ROOM))
		{
			return null;
		}
		Map<String, Integer> gear = run.getGearAtEnter();
		if (gear != null)
		{
			return new String[]{armourText(gear), tierText(gear.get("Halberd")), tierText(gear.get("Staff")), tierText(gear.get("Bow"))};
		}

		Armour armour = run.getArmourAtEnter();
		List<String> perfected = run.getPerfectedAtEnter();
		String[] text = new String[GEAR_ROWS.length];
		text[0] = armour == null ? "?" : armour == Armour.NONE ? "--" : armour.getTag();
		for (int i = 1; i < GEAR_ROWS.length; i++)
		{
			text[i] = perfected != null && perfected.contains(GEAR_ROWS[i]) ? "T3" : "?";
		}
		return text;
	}

	private static final String[] ARMOUR_PIECES = {"Helm", "Body", "Legs"};

	/**
	 * "T1" for a full set of one tier, "T2/1/1" (helm/body/legs) for a mixed set, "T1 2/3" for a
	 * partial set at its lowest tier, "--" for none. Kept short to fit beside the splits.
	 */
	static String armourText(Map<String, Integer> gear)
	{
		int pieces = 0;
		int lowest = Integer.MAX_VALUE;
		int highest = 0;
		for (String piece : ARMOUR_PIECES)
		{
			Integer tier = gear.get(piece);
			if (tier != null)
			{
				pieces++;
				lowest = Math.min(lowest, tier);
				highest = Math.max(highest, tier);
			}
		}
		if (pieces == 0)
		{
			return "--";
		}
		if (pieces < ARMOUR_PIECES.length)
		{
			return "T" + lowest + " " + pieces + "/3";
		}
		if (lowest == highest)
		{
			return "T" + lowest;
		}
		return "T" + gear.get("Helm") + "/" + gear.get("Body") + "/" + gear.get("Legs");
	}

	private static String tierText(Integer tier)
	{
		return tier == null ? "--" : "T" + tier;
	}

	/** Each armour piece on hover, e.g. "Helm T1, Body T1, Legs --". */
	private static String armourTooltip(Run run)
	{
		Map<String, Integer> gear = run.getGearAtEnter();
		if (gear == null)
		{
			return "Armour on entering the Hunllef room";
		}
		List<String> parts = new ArrayList<>();
		for (String piece : ARMOUR_PIECES)
		{
			parts.add(piece + " " + tierText(gear.get(piece)));
		}
		return String.join(", ", parts);
	}

	/** The splits shown for a single run, always all of them, with "-" for ones it didn't reach. */
	private static final Milestone[] RUN_SPLITS = {
		Milestone.BOSS_ROOM, Milestone.HUNLLEF_75, Milestone.HUNLLEF_50, Milestone.HUNLLEF_25, Milestone.HUNLLEF};
	private static final String[] RUN_SPLIT_NAMES = {"Prep", "75%", "50%", "25%", "End"};
	/** The segment ending at each of {@link #RUN_SPLITS}: the same quarters as the Hunllef tab. */
	private static final Milestone[] RUN_SEGMENTS = {
		null, Milestone.QUARTER_1, Milestone.QUARTER_2, Milestone.QUARTER_3, Milestone.QUARTER_4};

	/**
	 * Prep, the Hunllef's 75/50/25% HP and End, all timed from the start of the run, coloured
	 * against PB/best with the exact gap on hover. To the right of each, the time since the split
	 * before it, like the Hunllef tab's quarters, coloured by {@link #segmentCell}.
	 */
	private JPanel splitsTable(Run run)
	{
		JPanel table = new JPanel(new GridBagLayout());
		table.setOpaque(false);
		JPanel top = new JPanel(new BorderLayout());
		top.setOpaque(false);
		top.add(table, BorderLayout.NORTH);

		// Compare against your PB, or your previous PB if this run is the PB
		Run pb = runStore.getPersonalBestExcluding(run);
		Map<Milestone, Integer> best = runStore.getBestSplits();
		Integer averageQuarter = runStore.getStats().averageQuarterTicks();

		for (int i = 0; i < RUN_SPLITS.length; i++)
		{
			Milestone milestone = RUN_SPLITS[i];
			JLabel name = cell(RUN_SPLIT_NAMES[i], Color.WHITE, SwingConstants.LEFT);
			Integer tick = run.splitTime(milestone);
			if (tick == null)
			{
				addRow(table, i, RUN_GAP, name,
					fixedWidth(cell("-", MUTED, SwingConstants.RIGHT), WIDEST_TIME),
					fixedWidth(cell("", MUTED, SwingConstants.RIGHT), WIDEST_SEGMENT));
				continue;
			}

			Integer pbTick = pb != null ? pb.splitTime(milestone) : null;
			Integer bestTick = best.get(milestone);
			Color color = Color.WHITE;
			if (pbTick != null)
			{
				color = tick <= pbTick ? config.aheadColor() : config.behindColor();
			}
			if (bestTick != null && tick <= bestTick)
			{
				color = config.bestColor();
			}

			JLabel value = cell(TimeFormat.ticks(tick), color, SwingConstants.RIGHT);
			if (pbTick != null)
			{
				value.setToolTipText(TimeFormat.delta(tick - pbTick) + " vs PB");
			}
			addRow(table, i, RUN_GAP, name, fixedWidth(value, WIDEST_TIME),
				fixedWidth(segmentCell(run, RUN_SEGMENTS[i], best, averageQuarter), WIDEST_SEGMENT));
		}
		return top;
	}

	/** How a quarter of the Hunllef fight compares, for its colour. */
	enum QuarterPace
	{
		/** Your best ever for that quarter: gold. */
		BEST,
		/** Faster than your average quarter: green. */
		FASTER,
		/** Exactly your average quarter, to the tick: white. */
		AVERAGE,
		/** Slower than your average quarter: red. */
		SLOWER
	}

	/**
	 * Compares a quarter against your best for that same quarter, then against your average
	 * time for any quarter ({@link RunStats#averageQuarterTicks()}). AVERAGE with no average yet.
	 */
	static QuarterPace quarterPace(int ticks, Integer bestTicks, Integer averageTicks)
	{
		if (bestTicks != null && ticks <= bestTicks)
		{
			return QuarterPace.BEST;
		}
		if (averageTicks == null || ticks == averageTicks)
		{
			return QuarterPace.AVERAGE;
		}
		return ticks < averageTicks ? QuarterPace.FASTER : QuarterPace.SLOWER;
	}

	/**
	 * "+46.8": time since the split before, to the tick; blank for Prep or a missing split.
	 * Gold for your best ever on that quarter, otherwise green, white or red against your
	 * average quarter.
	 */
	private JLabel segmentCell(Run run, Milestone segment, Map<Milestone, Integer> best, Integer averageQuarter)
	{
		Integer ticks = segment == null ? null : run.splitTime(segment);
		JLabel cell = cell(ticks == null ? "" : "+" + TimeFormat.ticks(ticks), Color.WHITE, SwingConstants.RIGHT);
		if (ticks != null)
		{
			switch (quarterPace(ticks, best.get(segment), averageQuarter))
			{
				case BEST:
					cell.setForeground(config.bestColor());
					break;
				case FASTER:
					cell.setForeground(config.aheadColor());
					break;
				case SLOWER:
					cell.setForeground(config.behindColor());
					break;
				default:
					break;
			}
			String tip = "Time to take the Hunllef from " + segment.getDisplayName().replace("-", "% to ") + "% HP";
			if (averageQuarter != null)
			{
				tip += "; your average quarter is " + TimeFormat.ticks(averageQuarter)
					+ " (" + TimeFormat.delta(ticks - averageQuarter) + ")";
			}
			cell.setToolTipText(tip);
		}
		return cell;
	}

	/** Segments are shown as "+40.8" to read as time added after the split before them. */
	private static String formatSplit(Milestone milestone, int ticks)
	{
		return milestone.isRelative() ? "+" + TimeFormat.ticks(ticks) : TimeFormat.ticks(ticks);
	}

	/** Split name, indented for the HP quarters under the Hunllef fight. */
	private static JLabel splitName(Milestone milestone)
	{
		JLabel name = cell(milestone.getDisplayName(), milestone.isSubSplit() ? MUTED : Color.WHITE, SwingConstants.LEFT);
		if (milestone.isSubSplit())
		{
			name.setBorder(new EmptyBorder(0, 10, 0, 0));
			name.setToolTipText("Time to take the Hunllef from " + milestone.getDisplayName().replace("-", "% to ") + "% HP");
		}
		else if (milestone == Milestone.HUNLLEF_FIGHT)
		{
			name.setToolTipText("The whole fight, from entering the room to the kill");
		}
		return name;
	}

	private static JLabel label(String text, Color color, Font font)
	{
		JLabel label = new JLabel(text);
		label.setFont(font);
		label.setForeground(color);
		return label;
	}

	private static final String[] SPLIT_TABS = {"Main", "Prep", "Hunllef"};

	/**
	 * Every split's count, average and best in one card, a tab per group: Main (the Timer's
	 * splits), Prep (milestones and enters by armour) and Hunllef (the fight and its quarters).
	 * A CardLayout sizes the card to the tallest tab, so switching doesn't move what's below.
	 */
	private JPanel splitsCard(RunStats stats)
	{
		JPanel card = card(new BorderLayout(0, 6));
		CardLayout cards = new CardLayout();
		JPanel pages = new JPanel(cards);
		pages.setOpaque(false);
		pages.add(topAligned(splitsTable(Milestone.MAIN, stats)), SPLIT_TABS[0]);
		JPanel prep = splitsTable(Milestone.PREP, stats);
		addEnterRows(prep, Milestone.PREP.size() + 1, stats);
		pages.add(topAligned(prep), SPLIT_TABS[1]);
		pages.add(topAligned(hunllefPage(stats)), SPLIT_TABS[2]);

		JPanel tabs = new JPanel(new GridLayout(1, SPLIT_TABS.length));
		tabs.setOpaque(false);
		JLabel[] labels = new JLabel[SPLIT_TABS.length];
		for (int i = 0; i < SPLIT_TABS.length; i++)
		{
			String name = SPLIT_TABS[i];
			labels[i] = tab(name, () ->
			{
				splitsTab = name;
				cards.show(pages, name);
				for (JLabel l : labels)
				{
					styleTab(l, l.getText().equals(name));
				}
			});
			styleTab(labels[i], name.equals(splitsTab));
			tabs.add(labels[i]);
		}
		cards.show(pages, splitsTab);

		card.add(tabs, BorderLayout.NORTH);
		card.add(pages, BorderLayout.CENTER);
		return card;
	}

	/**
	 * The fight and its quarters, then the average time to take 25% of the Hunllef's health,
	 * over every quarter of every run: what the run box colours each quarter against.
	 */
	private JPanel hunllefPage(RunStats stats)
	{
		JPanel page = new JPanel(new BorderLayout(0, 6));
		page.setOpaque(false);
		page.add(splitsTable(Milestone.FIGHT, stats), BorderLayout.NORTH);

		Integer average = stats.averageQuarterTicks();
		JPanel line = row("Average time to deal 25%", Color.WHITE,
			average == null ? "-" : "+" + TimeFormat.ticks(average), Color.WHITE, FontManager.getRunescapeSmallFont());
		line.setToolTipText("Over every quarter (100-75, 75-50, 50-25 and 25-0) of every run. "
			+ "The run box colours each quarter green or red against this.");
		page.add(line, BorderLayout.CENTER);
		return page;
	}

	private JPanel splitsTable(List<Milestone> milestones, RunStats stats)
	{
		JPanel table = new JPanel(new GridBagLayout());
		table.setOpaque(false);
		addRow(table, 0, headerCells("Split"));
		addMilestoneRows(table, 1, milestones, stats);
		return table;
	}

	private static JPanel topAligned(JPanel panel)
	{
		JPanel top = new JPanel(new BorderLayout());
		top.setOpaque(false);
		top.add(panel, BorderLayout.NORTH);
		return top;
	}

	/** Enters by armour: how many, average and best enter time, and kill rate on hover. */
	private void addEnterRows(JPanel table, int row, RunStats stats)
	{

		for (Armour armour : Armour.values())
		{
			// erm enters only get a row once you've done one; old partial runs load as erm enters
			if (armour == Armour.PARTIAL || (!armour.isAlwaysShown() && !stats.getEnters().containsKey(armour)))
			{
				continue;
			}
			RunStats.MilestoneStats e = stats.getEnters().get(armour);
			JLabel count = cell(e != null ? String.valueOf(e.getCount()) : "0", Color.WHITE, SwingConstants.RIGHT);
			int killRate = stats.completionPercent(armour);
			if (killRate >= 0)
			{
				count.setToolTipText(killRate + "% of these enters ended in a kill");
			}
			JLabel name = cell(armour.getDisplayName() + " Enter", Color.WHITE, SwingConstants.LEFT);
			name.setToolTipText("Preparation times of runs that entered with " + armour.getDisplayName());
			addRow(table, row++,
				name,
				count,
				cell(e != null ? TimeFormat.ticks(e.getAverageTicks()) : "-", Color.WHITE, SwingConstants.RIGHT),
				cell(e != null ? TimeFormat.ticks(e.getBestTicks()) : "-", config.bestColor(), SwingConstants.RIGHT));
		}
	}

	/** paceman-style rows: how many runs reached each split, and the average/best time. */
	private int addMilestoneRows(JPanel table, int row, List<Milestone> milestones, RunStats stats)
	{
		for (Milestone milestone : milestones)
		{
			RunStats.MilestoneStats m = stats.getMilestones().get(milestone);
			JLabel count = cell(m != null ? String.valueOf(m.getCount()) : "0", Color.WHITE, SwingConstants.RIGHT);
			count.setToolTipText(stats.percentReached(milestone) + "% of runs reached this split");
			addRow(table, row++,
				splitName(milestone),
				count,
				cell(m != null ? formatSplit(milestone, m.getAverageTicks()) : "-", Color.WHITE, SwingConstants.RIGHT),
				cell(m != null ? formatSplit(milestone, m.getBestTicks()) : "-", config.bestColor(), SwingConstants.RIGHT));
		}
		return row;
	}

	private static JLabel[] headerCells(String first)
	{
		return new JLabel[]{
			cell(first, MUTED, SwingConstants.LEFT),
			cell("Count", MUTED, SwingConstants.RIGHT),
			cell("Avg", MUTED, SwingConstants.RIGHT),
			cell("Best", MUTED, SwingConstants.RIGHT),
		};
	}

	/**
	 * Adds a table row where the first (name) column takes all spare width and the number
	 * columns are only as wide as their contents, so names like "1st weapon" aren't cut off.
	 */
	private static void addRow(JPanel table, int row, JLabel... cells)
	{
		addRow(table, row, 8, cells);
	}

	/** The run box's splits sit beside the gear, so their columns are closer together. */
	private static final int RUN_GAP = 4;

	/** {@link #addRow(JPanel, int, JLabel...)} with {@code gap} pixels between columns. */
	private static void addRow(JPanel table, int row, int gap, JLabel... cells)
	{
		for (int col = 0; col < cells.length; col++)
		{
			GridBagConstraints c = new GridBagConstraints();
			c.gridx = col;
			c.gridy = row;
			c.weightx = col == 0 ? 1 : 0;
			c.fill = GridBagConstraints.HORIZONTAL;
			c.anchor = col == 0 ? GridBagConstraints.WEST : GridBagConstraints.EAST;
			c.insets = new Insets(1, col == 0 ? 0 : gap, 1, 0);
			table.add(cells[col], c);
		}
	}

	/**
	 * A clickable run: click to show its splits in the Selected Run box, right-click to pin or
	 * delete it. {@code timeColor} overrides the result colour, e.g. gold for the PB.
	 */
	/** Client property on each run row holding its run, to re-highlight rows on selection. */
	private static final String ROW_RUN = "cgsplits.run";

	private Color rowBackground(Run run)
	{
		return run == selected ? ColorScheme.DARKER_GRAY_HOVER_COLOR : ColorScheme.DARKER_GRAY_COLOR;
	}

	/**
	 * Shows {@code run} in the run box. Only the box and its title are swapped and the rows
	 * re-highlighted: rebuilding the whole panel for a click made it flicker. Clicking the run
	 * that's already shown does nothing.
	 */
	private void selectRun(Run run)
	{
		if (run == selected)
		{
			return;
		}
		selected = run;
		int titleIndex = runBoxTitle == null ? -1 : content.getComponentZOrder(runBoxTitle);
		int boxIndex = runBox == null ? -1 : content.getComponentZOrder(runBox);
		if (titleIndex < 0 || boxIndex < 0)
		{
			refresh();
			return;
		}

		List<Run> runs = runStore.getRuns();
		content.remove(runBox);
		content.remove(runBoxTitle);
		runBoxTitle = runHeader(runs.isEmpty() || run == runs.get(0) ? "Last Run" : "Selected Run", run);
		runBox = lastRunCard(run);
		content.add(runBoxTitle, titleIndex);
		content.add(runBox, boxIndex);
		highlightRows(content);
		content.revalidate();
		content.repaint();
	}

	/** Marks the selected run's rows, wherever they are (Personal Best, Pinned, Logged Runs). */
	private void highlightRows(Container container)
	{
		for (Component child : container.getComponents())
		{
			if (child instanceof JComponent && ((JComponent) child).getClientProperty(ROW_RUN) instanceof Run)
			{
				// The clicked row is under the mouse, and its hover colour is the selected colour
				child.setBackground(rowBackground((Run) ((JComponent) child).getClientProperty(ROW_RUN)));
			}
			else if (child instanceof Container)
			{
				highlightRows((Container) child);
			}
		}
	}

	private JPanel historyRow(Run run, Color timeColor)
	{
		Color background = rowBackground(run);
		// e.g. "2:18.6  T1" on the left, the finish time (or Died / Left) on the right
		Integer enterTicks = run.getSplits().get(Milestone.BOSS_ROOM);
		String enter = enterTicks != null ? TimeFormat.ticks(enterTicks) : "-";
		Armour armour = run.getArmourAtEnter();
		String left = armour != null ? enter + "  " + armour.getTag() : enter;
		JPanel line = row(left, Color.WHITE,
			run.isCompleted() ? finalTime(run) : resultText(run), timeColor != null ? timeColor : resultColor(run),
			FontManager.getRunescapeSmallFont());
		// When it happened underneath, e.g. "Today 14:32", so the order is easy to follow
		JPanel row = new JPanel(new DynamicGridLayout(0, 1, 0, 1));
		row.add(line);
		row.add(label(when(run.getStartedAt()), MUTED, FontManager.getRunescapeSmallFont()));
		// A pinned run's note, wrapped to the row's width
		if (run.isPinned() && run.getNote() != null)
		{
			row.add(label("<html><body style='width:" + NOTE_WIDTH + "px'>" + escapeHtml(run.getNote()) + "</body></html>",
				ColorScheme.LIGHT_GRAY_COLOR, FontManager.getRunescapeSmallFont()));
		}
		row.setBackground(background);
		row.putClientProperty(ROW_RUN, run);
		row.setBorder(new EmptyBorder(4, 6, 4, 6));
		row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		row.setToolTipText(run.isPinned()
			? "Show this run's splits. Right-click to edit its note, unpin or delete it."
			: "Show this run's splits. Right-click to pin or delete it.");

		// Right-click > Pin Run keeps it in Pinned, where it can have a note; Delete Run is e.g.
		// for a test kill that shouldn't count towards averages
		JPopupMenu menu = new JPopupMenu();
		if (run.isPinned())
		{
			JMenuItem note = new JMenuItem(run.getNote() == null ? "Add Note" : "Edit Note");
			note.addActionListener(e -> editNote(run));
			menu.add(note);
		}
		JMenuItem pin = new JMenuItem(run.isPinned() ? "Unpin Run" : "Pin Run");
		pin.addActionListener(e -> runStore.setPinned(run, !run.isPinned()));
		menu.add(pin);
		JMenuItem delete = new JMenuItem("Delete Run");
		delete.addActionListener(e -> confirmDelete(run));
		menu.add(delete);
		row.setComponentPopupMenu(menu);
		inheritPopupMenu(row);
		row.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				// On press, like the tabs, so a click with a little mouse movement still counts
				if (SwingUtilities.isLeftMouseButton(e))
				{
					selectRun(run);
				}
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				row.setBackground(ColorScheme.DARKER_GRAY_HOVER_COLOR);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				// The selection may have changed since the row was built
				row.setBackground(rowBackground(run));
			}
		});
		return row;
	}

	/** Lets right-clicks anywhere on a row, including its labels, open the row's menu. */
	private static void inheritPopupMenu(Container container)
	{
		for (Component child : container.getComponents())
		{
			if (child instanceof JComponent)
			{
				((JComponent) child).setInheritsPopupMenu(true);
			}
			if (child instanceof Container)
			{
				inheritPopupMenu((Container) child);
			}
		}
	}

	/** Width notes wrap at, inside a run row. */
	private static final int NOTE_WIDTH = 150;

	/** Asks for a pinned run's note; leaving it blank removes it. */
	private void editNote(Run run)
	{
		Object note = JOptionPane.showInputDialog(this,
			"Note for this run (up to " + RunStore.MAX_NOTE_LENGTH + " characters, blank to remove):",
			"Run Note", JOptionPane.PLAIN_MESSAGE, null, null, run.getNote() == null ? "" : run.getNote());
		if (note != null)
		{
			runStore.setNote(run, note.toString());
		}
	}

	/** Notes are typed by the player, so they're shown as text, never as markup. */
	static String escapeHtml(String text)
	{
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}

	/** Asks first, since a deleted run can't be brought back. */
	private void confirmDelete(Run run)
	{
		String what = run.isCompleted() ? "finished in " + finalTime(run) : resultText(run).toLowerCase();
		int choice = JOptionPane.showConfirmDialog(this,
			"<html>Delete this run (" + when(run.getStartedAt()) + ", " + what + ")?<br>"
				+ "It's removed from your PB, splits and averages for good.</html>",
			"Delete Run", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
		if (choice != JOptionPane.YES_OPTION)
		{
			return;
		}
		if (selected == run)
		{
			selected = null; // show the newest run instead
		}
		plugin.deleteRun(run);
		updateStats();
	}

	private static String resultText(Run run)
	{
		// Runs that got into the boss room ended at the Hunllef: "Died at Hunllef", "Reset at Hunllef"
		String where = run.hasSplit(Milestone.BOSS_ROOM) ? " at Hunllef" : "";
		switch (run.resolveEndReason())
		{
			case COMPLETED:
				return "Completed";
			case DIED:
				return "Died" + where;
			case ABANDONED:
				return "Abandoned" + where;
			default:
				return "Reset" + where;
		}
	}

	private static Color resultColor(Run run)
	{
		switch (run.resolveEndReason())
		{
			case COMPLETED:
				return ColorScheme.PROGRESS_COMPLETE_COLOR;
			case DIED:
				return ColorScheme.PROGRESS_ERROR_COLOR;
			default:
				return FAILED;
		}
	}

	private static String finalTime(Run run)
	{
		// Ticks are already snapped to the game's official time, so this matches it
		return TimeFormat.ticks(run.getTicks());
	}

	private static JLabel header(String text)
	{
		JLabel label = new JLabel(text);
		label.setFont(FontManager.getRunescapeBoldFont());
		label.setForeground(Color.WHITE);
		label.setBorder(new EmptyBorder(8, 0, 2, 0));
		return label;
	}

	private static JLabel muted(String text)
	{
		JLabel label = new JLabel("<html>" + text + "</html>");
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(MUTED);
		return label;
	}

	private static JPanel card(java.awt.LayoutManager layout)
	{
		JPanel card = new JPanel(layout);
		card.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		card.setBorder(new EmptyBorder(6, 6, 6, 6));
		return card;
	}

	private static JPanel row(String left, Color leftColor, String right, Color rightColor, Font font)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setOpaque(false);
		JLabel l = new JLabel(left);
		l.setFont(font);
		l.setForeground(leftColor);
		JLabel r = new JLabel(right);
		r.setFont(font);
		r.setForeground(rightColor);
		row.add(l, BorderLayout.WEST);
		row.add(r, BorderLayout.EAST);
		return row;
	}

	/** "Today 14:32", "Yesterday 09:05", or "Nov 12/2026, 21:40" for older runs. */
	private static String when(long epochMs)
	{
		ZonedDateTime time = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault());
		LocalDate today = LocalDate.now(ZoneId.systemDefault());
		if (time.toLocalDate().equals(today))
		{
			return "Today " + CLOCK.format(time);
		}
		if (time.toLocalDate().equals(today.minusDays(1)))
		{
			return "Yesterday " + CLOCK.format(time);
		}
		return DATE.format(time);
	}

	private static JLabel cell(String text, Color color, int alignment)
	{
		JLabel label = new JLabel(text, alignment);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		return label;
	}
}
