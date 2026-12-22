package org.terifan.logging_console;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import static java.awt.Component.LEFT_ALIGNMENT;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.AdjustmentListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JCheckBox;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;


public class LogView extends JPanel
{
	private static final long MINUTE_MILLIS = 60_000L;
	private static final int ICON_SIZE = 16;
	private static final int ICON_LEFT_PANE = 0;
	private static final int ICON_RIGHT_PANE = 1;
	private static final int ICON_FREQUENCY = 2;
	private static final int ICON_OPTIONS = 3;
	private static final ImageIcon[] TOOLBAR_ICONS = loadToolbarIcons();

	private transient Stroke mLineStroke;

	protected Color mStrokeColor = new Color(128, 128, 128);
	protected Color mSelectionColor;
	protected DateFormat mDateFormat = new SimpleDateFormat("HH:mm:ss");
	protected Color[] mSeverityColors =
	{
		new Color(193, 193, 193), new Color(114, 159, 193), new Color(63, 94, 204), new Color(213, 170, 69), new Color(184, 58, 62),
		new Color(89, 0, 46), new Color(0, 0, 0)
	};


	public enum LogLevel
	{
		DEBUG, VERBOSE, INFO, WARN, ERROR, SEVERE, FATAL
	}
	protected String[] mSeverity = Stream.of(LogLevel.values()).map(e -> e.name()).toArray(String[]::new);

	protected int mTimeWidth = 90;
	protected int mTypeWidth = 100;
	protected int mTagWidth = 250;
	protected int mIndentWidth = 50;
	protected int mRowHeight = 17;
	protected int mFilterWidth = 220;
	protected int mRowBatchSize = 10;
	protected int mFrequencyMinutes = 240;
	protected int mMaxLines = 10_000;

	private ArrayList<LogRow> mRows;
	private ArrayList<Long> mVisibleRows = new ArrayList<>();
	private LinkedHashSet<Long> mSelectedRows = new LinkedHashSet<>();
	private Long mSelectionAnchor;
	private long mFirstRowNumber;
	private JScrollBar mScrollBar;
	private FilterList mSeverityFilter;
	private FilterList mTagFilter;
	private JTextField mTextFilter;
	private JSpinner mMaxDepthSpinner;
	private JPanel mDetailsPanel;
	private JPanel mFrequencyPanel;
	private Timer mFrequencyTimer;
	private FrequencyHistory mFrequencyHistory;
	private JTextField mDetailTime;
	private Long mDetailTimestamp;
	private JTextField mDetailSeverity;
	private JTextField mDetailDepth;
	private JTextField mDetailTag;
	private JTextArea mDetailMessage;
	private Color mGridColor;


	public LogView()
	{
		super(new BorderLayout());

		buildUI();
		addPropertyChangeListener("background", event -> updateColors());
		addPropertyChangeListener("foreground", event -> updateColors());
	}


	public LogView setMaxLines(int aMaxLines)
	{
		mMaxLines = aMaxLines;
		return this;
	}


	public void buildUI()
	{
		mLineStroke = new BasicStroke(1, 0, 0, 1, new float[]
		{
			1f
		}, 0f);

		mRows = new ArrayList<>();
		mFrequencyHistory = new FrequencyHistory(mSeverity.length);

		mScrollBar = new JScrollBar(JScrollBar.VERTICAL, 0, 1, 0, 1);
		mScrollBar.addAdjustmentListener(mAdjustmentListener);

		mLogPanel.setOpaque(true);
		mLogPanel.setFocusable(true);
		mLogPanel.addComponentListener(mComponentAdapter);
		mLogPanel.addMouseListener(mMouseAdapter);
		mLogPanel.addMouseWheelListener(mMouseAdapter);
		JPanel logArea = new JPanel(new BorderLayout());
		logArea.add(mLogPanel, BorderLayout.CENTER);
		mFrequencyPanel = createFrequencyPanel();
		mFrequencyPanel.setVisible(false);
		logArea.add(mFrequencyPanel, BorderLayout.NORTH);
		logArea.add(mScrollBar, BorderLayout.EAST);
		super.add(logArea, BorderLayout.CENTER);
		JPanel rightPanel = new JPanel(new BorderLayout());
		mDetailsPanel = createDetailsPanel();
		mDetailsPanel.setVisible(false);
		rightPanel.add(mDetailsPanel, BorderLayout.CENTER);
		super.add(rightPanel, BorderLayout.EAST);
		super.add(createFilterPane(), BorderLayout.WEST);
		mSelectionColor = mSeverityFilter.getSelectionBackground();
		mSeverityFilter.addPropertyChangeListener("selectionBackground", event ->
		{
			mSelectionColor = mSeverityFilter.getSelectionBackground();
			mLogPanel.repaint();
		});
		mSeverityFilter.addPropertyChangeListener("selectionForeground", event -> mLogPanel.repaint());
		updateColors();

		getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_C, InputEvent.CTRL_DOWN_MASK), "copyRows");
		getActionMap().put("copyRows", new AbstractAction()
		{
			@Override
			public void actionPerformed(ActionEvent aEvent)
			{
				if (!mSelectedRows.isEmpty())
				{
					try
					{
						copySelection(getToolkit().getSystemClipboard());
					}
					catch (IllegalStateException | SecurityException e)
					{
						JOptionPane.showMessageDialog(LogView.this, "Unable to copy rows: " + e.getMessage(), "Clipboard error", JOptionPane.ERROR_MESSAGE);
					}
				}
			}
		});
	}


	private void updateColors()
	{
		mLogPanel.setBackground(getBackground());
		Color background = mLogPanel.getBackground();
		Color foreground = getForeground() == null ? mLogPanel.getForeground() : getForeground();
		mFrequencyPanel.setBackground(background);
		mGridColor = new Color(
			(background.getRed() * 8 + 2 * foreground.getRed() + 5) / 10,
			(background.getGreen() * 8 + 2 * foreground.getGreen() + 5) / 10,
			(background.getBlue() * 8 + 2 * foreground.getBlue() + 5) / 10);
		mLogPanel.setBorder(BorderFactory.createLineBorder(mGridColor));
		mLogPanel.repaint();
		mFrequencyPanel.repaint();
	}


	private JPanel createFilterPane()
	{
		JPanel pane = new JPanel(new BorderLayout(0, 8));
		pane.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
		pane.setPreferredSize(new Dimension(mFilterWidth, 320));
		JComponent resizeHandle = createPaneResizeHandle(pane, true);
		pane.add(resizeHandle, BorderLayout.EAST);
//		pane.setBackground(mBackground);

		JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEADING, 2, 0));
		JToggleButton leftButton = createPaneButton(ICON_LEFT_PANE, "Toggle filters");
		JToggleButton frequencyButton = createPaneButton(ICON_FREQUENCY, "Toggle frequency graph");
		JToggleButton detailsButton = createPaneButton(ICON_RIGHT_PANE, "Toggle details");
		JButton optionsButton = createOptionsButton();
		leftButton.setSelected(true);
		toolbar.add(leftButton);
		toolbar.add(frequencyButton);
		toolbar.add(detailsButton);
		toolbar.add(optionsButton);
		pane.add(toolbar, BorderLayout.NORTH);

		JPanel content = new JPanel(new BorderLayout(0, 8));
		leftButton.addActionListener(event ->
		{
			content.setVisible(leftButton.isSelected());
			resizeHandle.setVisible(leftButton.isSelected());
			toolbar.setLayout(leftButton.isSelected() ? new FlowLayout(FlowLayout.LEADING, 2, 0) : new GridLayout(0, 1, 0, 2));
			pane.setPreferredSize(new Dimension(leftButton.isSelected() ? mFilterWidth : toolbar.getPreferredSize().width + 8, 320));
			revalidate();
			repaint();
		});
		frequencyButton.addActionListener(event ->
		{
			mFrequencyPanel.setVisible(frequencyButton.isSelected());
			revalidate();
			repaint();
		});
		detailsButton.addActionListener(event ->
		{
			mDetailsPanel.setVisible(detailsButton.isSelected());
			revalidate();
			repaint();
		});

		JPanel controls = new JPanel();
		controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
		controls.add(new JLabel("Filter:"));
		mTextFilter = new JTextField();
		mTextFilter.setToolTipText("Filter severity, tag or message");
		mTextFilter.setAlignmentX(LEFT_ALIGNMENT);
		mTextFilter.setMaximumSize(new Dimension(Integer.MAX_VALUE, mTextFilter.getPreferredSize().height));
		controls.add(mTextFilter);
		controls.add(Box.createVerticalStrut(8));
		controls.add(new JLabel("Severity:"));
		mSeverityFilter = new FilterList("Severity filter", false);
		for (String severity : mSeverity)
		{
			mSeverityFilter.addValue(severity);
		}
		mSeverityFilter.setAlignmentX(LEFT_ALIGNMENT);
		mSeverityFilter.setMaximumSize(new Dimension(Integer.MAX_VALUE, mSeverityFilter.getPreferredSize().height));
		controls.add(mSeverityFilter);
		content.add(controls, BorderLayout.NORTH);

		mTagFilter = new FilterList("Tag filter", true);
		JScrollPane tags = new JScrollPane(mTagFilter);
		JLabel tagsLabel = new JLabel("Tags:");
		tagsLabel.setLabelFor(mTagFilter);
		JPanel tagsPanel = new JPanel(new BorderLayout());
		tagsPanel.add(tagsLabel, BorderLayout.NORTH);
		tagsPanel.add(tags, BorderLayout.CENTER);
		content.add(tagsPanel, BorderLayout.CENTER);

		JPanel depthPanel = new JPanel(new BorderLayout(8, 0));
		JLabel depthLabel = new JLabel("Max depth:");
		mMaxDepthSpinner = new JSpinner(new SpinnerNumberModel(0, 0, (int)Byte.MAX_VALUE, 1));
		mMaxDepthSpinner.setToolTipText("0 shows all depths");
		depthLabel.setLabelFor(mMaxDepthSpinner);
		depthPanel.add(depthLabel, BorderLayout.WEST);
		depthPanel.add(mMaxDepthSpinner, BorderLayout.CENTER);
		content.add(depthPanel, BorderLayout.SOUTH);
		pane.add(content, BorderLayout.CENTER);
		mMaxDepthSpinner.addChangeListener(event -> applyFilters());
		mTextFilter.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent aEvent)
			{
				applyFilters();
			}


			@Override
			public void removeUpdate(DocumentEvent aEvent)
			{
				applyFilters();
			}


			@Override
			public void changedUpdate(DocumentEvent aEvent)
			{
				applyFilters();
			}
		});
		return pane;
	}


	private JComponent createPaneResizeHandle(JPanel aPane, boolean aLeft)
	{
		JComponent handle = new JComponent()
		{
			@Override
			protected void paintComponent(Graphics aGraphics)
			{
				aGraphics.setColor(mStrokeColor);
				int x = getWidth() / 2;
				int y = getHeight() / 2;
				aGraphics.drawLine(x - 1, y - 10, x - 1, y + 10);
				aGraphics.drawLine(x + 1, y - 10, x + 1, y + 10);
			}
		};
		handle.setPreferredSize(new Dimension(6, 0));
		handle.setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
		handle.setToolTipText("Drag to resize pane");
		MouseAdapter mouse = new MouseAdapter()
		{
			private int mStartX;
			private int mStartWidth;
			private boolean mDragging;


			@Override
			public void mousePressed(MouseEvent aEvent)
			{
				if (SwingUtilities.isLeftMouseButton(aEvent))
				{
					mStartX = SwingUtilities.convertPoint(handle, aEvent.getPoint(), LogView.this).x;
					mStartWidth = aPane.getWidth();
					mDragging = true;
				}
			}


			@Override
			public void mouseDragged(MouseEvent aEvent)
			{
				if (mDragging)
				{
					int x = SwingUtilities.convertPoint(handle, aEvent.getPoint(), LogView.this).x;
					int requested = mStartWidth + (aLeft ? x - mStartX : mStartX - x);
					int available = Math.max(0, aPane.getWidth() + mLogPanel.getWidth() - 80);
					int width = Math.max(Math.min(80, available), Math.min(available, requested));
					aPane.setPreferredSize(new Dimension(width, aPane.getPreferredSize().height));
					if (aLeft)
					{
						mFilterWidth = width;
					}
					aPane.revalidate();
					LogView.this.repaint();
				}
			}


			@Override
			public void mouseReleased(MouseEvent aEvent)
			{
				mDragging = false;
			}
		};
		handle.addMouseListener(mouse);
		handle.addMouseMotionListener(mouse);
		return handle;
	}


	private static ImageIcon[] loadToolbarIcons()
	{
		URL resource = LogView.class.getResource("icons.png");
		if (resource == null)
		{
			throw new IllegalStateException("Missing toolbar icon resource: icons.png");
		}
		try
		{
			BufferedImage sprite = ImageIO.read(resource);
			if (sprite == null || sprite.getWidth() != 4 * ICON_SIZE || sprite.getHeight() != ICON_SIZE)
			{
				throw new IllegalStateException("Toolbar icon resource must be a 64x16 image: " + resource);
			}
			ImageIcon[] icons = new ImageIcon[4];
			for (int i = 0; i < icons.length; i++)
			{
				icons[i] = new ImageIcon(sprite.getSubimage(i * ICON_SIZE, 0, ICON_SIZE, ICON_SIZE));
			}
			return icons;
		}
		catch (IOException e)
		{
			throw new UncheckedIOException("Unable to load toolbar icon resource: " + resource, e);
		}
	}


	private JToggleButton createPaneButton(int aIcon, String aDescription)
	{
		JToggleButton button = new JToggleButton();
		configurePaneButton(button, aIcon, aDescription);
		return button;
	}


	private JButton createOptionsButton()
	{
		JButton button = new JButton();
		configurePaneButton(button, ICON_OPTIONS, "Display options");
		JPopupMenu menu = new JPopupMenu();
		JCheckBoxMenuItem showDate = new JCheckBoxMenuItem("Show date");
		JCheckBoxMenuItem showMilliseconds = new JCheckBoxMenuItem("Show milliseconds");
		showDate.addActionListener(event -> updateTimestampFormat(showDate.isSelected(), showMilliseconds.isSelected()));
		showMilliseconds.addActionListener(event -> updateTimestampFormat(showDate.isSelected(), showMilliseconds.isSelected()));
		menu.add(showDate);
		menu.add(showMilliseconds);
		button.setComponentPopupMenu(menu);
		button.addActionListener(event -> menu.show(button, 0, button.getHeight()));
		return button;
	}


	private void configurePaneButton(AbstractButton aButton, int aIcon, String aDescription)
	{
		aButton.setIcon(TOOLBAR_ICONS[aIcon]);
		aButton.setToolTipText(aDescription);
		aButton.getAccessibleContext().setAccessibleName(aDescription);
		aButton.setMargin(new Insets(2, 2, 2, 2));
	}


	private void updateTimestampFormat(boolean aShowDate, boolean aShowMilliseconds)
	{
		String pattern = (aShowDate ? "yyyy-MM-dd " : "") + "HH:mm:ss" + (aShowMilliseconds ? ".SSS" : "");
		DateFormat format = new SimpleDateFormat(pattern);
		format.setTimeZone(mDateFormat.getTimeZone());
		mDateFormat = format;
		mDetailTime.setText(mDetailTimestamp == null ? "" : mDateFormat.format(mDetailTimestamp));
		mLogPanel.repaint();
	}


	private long frequencyWindowStart(long aNow)
	{
		return (Math.floorDiv(aNow, MINUTE_MILLIS) - mFrequencyMinutes + 1) * MINUTE_MILLIS;
	}


	int frequencyBarX(int aIndex, int aLeft, int aPlotWidth)
	{
		return aLeft + (int)((long)aIndex * aPlotWidth / mFrequencyMinutes);
	}


	class FrequencyHistory
	{
		private final int mSeverityCount;
		private final NavigableMap<Long, long[]> mEvents = new TreeMap<>();


		FrequencyHistory(int aSeverityCount)
		{
			mSeverityCount = aSeverityCount;
		}


		void add(long aTime, int aSeverity, long aNow)
		{
			prune(aNow);
			if (aTime >= frequencyWindowStart(aNow))
			{
				mEvents.computeIfAbsent(aTime, time -> new long[mSeverityCount])[aSeverity]++;
			}
		}


		long[][] counts(long aNow)
		{
			prune(aNow);
			long start = frequencyWindowStart(aNow);
			long firstMinute = Math.floorDiv(start, MINUTE_MILLIS);
			long[][] counts = new long[mFrequencyMinutes][mSeverityCount];
			mEvents.subMap(start, true, aNow, true).forEach((time, values) ->
			{
				int bucket = (int)(Math.floorDiv(time, MINUTE_MILLIS) - firstMinute);
				for (int severity = 0; severity < mSeverityCount; severity++)
				{
					counts[bucket][severity] += values[severity];
				}
			});
			return counts;
		}


		private void prune(long aNow)
		{
			mEvents.headMap(frequencyWindowStart(aNow), false).clear();
		}
	}


	private static long frequencyAxisMaximum(long aMaximum)
	{
		if (aMaximum == 0)
		{
			return 0;
		}
		long magnitude = 1;
		while (aMaximum / magnitude >= 10 && magnitude <= Long.MAX_VALUE / 10)
		{
			magnitude *= 10;
		}
		long leading = (aMaximum - 1) / magnitude + 1;
		int step = leading <= 1 ? 1 : leading <= 2 ? 2 : leading <= 5 ? 5 : 10;
		return magnitude > Long.MAX_VALUE / step ? Long.MAX_VALUE : magnitude * step;
	}


	private JPanel createFrequencyPanel()
	{
		JPanel panel = new JPanel()
		{
			private DateFormat mAxisTime = new SimpleDateFormat("HH:mm");


			@Override
			protected void paintComponent(Graphics aGraphics)
			{
				super.paintComponent(aGraphics);
				Graphics2D g = (Graphics2D)aGraphics.create();
				g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
				try
				{
					long now = System.currentTimeMillis();
					long[][] counts = mFrequencyHistory.counts(now);
					for (int severity = 0; severity < mSeverity.length; severity++)
					{
						if (!mSeverityFilter.accepts(mSeverity[severity]))
						{
							for (long[] bucket : counts)
							{
								bucket[severity] = 0;
							}
						}
					}
					long maximum = 0;
					for (long[] bucket : counts)
					{
						long total = 0;
						for (long count : bucket)
						{
							total += count;
						}
						maximum = Math.max(maximum, total);
					}

					maximum = frequencyAxisMaximum(maximum);
					int width = getWidth();
					int height = getHeight();
					int lineHeight = g.getFontMetrics().getHeight();
					String middleLabel = Long.toString(maximum / 2) + (maximum % 2 == 0 ? "" : ".5");
					int labelWidth = Math.max(g.getFontMetrics().stringWidth(Long.toString(maximum)), g.getFontMetrics().stringWidth(middleLabel));
					int left = Math.max(32, labelWidth + 8);
					int top = 8;
					int bottom = height - lineHeight - 4;
					int plotWidth = width - left - 8;
					int plotHeight = bottom - top;
					if (plotWidth <= 0 || plotHeight <= 0)
					{
						return;
					}
					int digitWidth = 0;
					for (char digit = '0'; digit <= '9'; digit++)
					{
						digitWidth = Math.max(digitWidth, g.getFontMetrics().charWidth(digit));
					}
					int timeLabelWidth = 4 * digitWidth + g.getFontMetrics().charWidth(':');
					int intervals = Math.max(1, Math.min(4, plotWidth / (timeLabelWidth * 3 / 2 + 8)));
					int middle = bottom - plotHeight / 2;
					Stroke stroke = g.getStroke();
					g.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[]
					{
						1, 3
					}, 0));
					g.setColor(mGridColor);
					g.drawLine(left, middle, width - 8, middle);
					for (int i = 1; i < intervals; i++)
					{
						int x = left + i * plotWidth / intervals;
						g.drawLine(x, top, x, bottom);
					}
					g.setStroke(stroke);
					g.setColor(LogView.this.getForeground());
					g.drawString(Long.toString(maximum), 2, top + g.getFontMetrics().getAscent());
					if (maximum > 0 && plotHeight >= 2 * lineHeight)
					{
						g.drawString(middleLabel, 2, middle + (g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2);
					}
					g.drawString("0", 2, bottom);
					g.setColor(mGridColor);
					g.drawLine(left, bottom, width - 8, bottom);
					g.setColor(getForeground());
					long window = mFrequencyMinutes * MINUTE_MILLIS;
					long start = frequencyWindowStart(now);
					for (int i = 0; i <= intervals; i++)
					{
						String label = mAxisTime.format(start + window * i / intervals);
						int actualWidth = g.getFontMetrics().stringWidth(label);
						int x = left + i * plotWidth / intervals - actualWidth / 2;
						x = Math.max(left, Math.min(width - 8 - actualWidth, x));
						g.drawString(label, x, height - 3);
					}
					if (maximum > 0)
					{
						for (int i = 0; i < counts.length; i++)
						{
							int x1 = frequencyBarX(i, left, plotWidth);
							int x2 = frequencyBarX(i + 1, left, plotWidth);
							long accumulated = 0;
							int previous = bottom;
							for (int severity = 0; severity < mSeverity.length; severity++)
							{
								accumulated += counts[i][severity];
								int next = bottom - (int)Math.round((double)accumulated * plotHeight / maximum);
								g.setColor(mSeverityColors[severity]);
								g.fillRect(x1, next, Math.max(1, x2 - x1 - 1), previous - next);
								previous = next;
							}
						}
					}
				}
				finally
				{
					g.dispose();
				}
			}
		};
//		panel.setOpaque(true);
//		panel.setBackground(mBackground);
		panel.setPreferredSize(new Dimension(0, 180));
		mFrequencyTimer = new Timer(0, event ->
		{
			if (panel.isShowing())
			{
				panel.repaint();
				mFrequencyTimer.setInitialDelay((int)(MINUTE_MILLIS - Math.floorMod(System.currentTimeMillis(), MINUTE_MILLIS)));
				mFrequencyTimer.restart();
			}
		});
		mFrequencyTimer.setRepeats(false);
		panel.addHierarchyListener(event ->
		{
			if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0)
			{
				if (panel.isShowing())
				{
					mFrequencyTimer.setInitialDelay((int)(MINUTE_MILLIS - Math.floorMod(System.currentTimeMillis(), MINUTE_MILLIS)));
					mFrequencyTimer.start();
				}
				else
				{
					mFrequencyTimer.stop();
				}
			}
		});
		return panel;
	}


	private class FilterList extends JList<String>
	{
		private DefaultListModel<String> mValues = new DefaultListModel<>();
		private TreeSet<String> mChecked = new TreeSet<>();
		private boolean mSorted;


		FilterList(String aName, boolean aSorted)
		{
			mSorted = aSorted;
			setModel(mValues);
			setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
			getAccessibleContext().setAccessibleName(aName);
			setToolTipText("Click a name to select only it; click checkboxes to combine filters");
			JCheckBox renderer = new JCheckBox();
			renderer.setOpaque(true);
			setCellRenderer((list, value, index, selected, focused) ->
			{
				renderer.setText(value);
				renderer.setSelected(accepts(value));
				renderer.setBackground(selected ? list.getSelectionBackground() : list.getBackground());
				renderer.setForeground(selected ? list.getSelectionForeground() : list.getForeground());
				return renderer;
			});
			addMouseListener(new MouseAdapter()
			{
				@Override
				public void mousePressed(MouseEvent aEvent)
				{
					if (SwingUtilities.isLeftMouseButton(aEvent))
					{
						int index = locationToIndex(aEvent.getPoint());
						Rectangle bounds = index < 0 ? null : getCellBounds(index, index);
						if (bounds != null && bounds.contains(aEvent.getPoint()))
						{
							boolean checkbox = aEvent.getX() - bounds.x < new JCheckBox().getPreferredSize().width;
							selectValue(index, checkbox);
						}
					}
				}
			});
			getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "toggleFilter");
			getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "onlyFilter");
			getActionMap().put("toggleFilter", new AbstractAction()
			{
				@Override
				public void actionPerformed(ActionEvent aEvent)
				{
					selectValue(getSelectedIndex(), true);
				}
			});
			getActionMap().put("onlyFilter", new AbstractAction()
			{
				@Override
				public void actionPerformed(ActionEvent aEvent)
				{
					selectValue(getSelectedIndex(), false);
				}
			});
		}


		void addValue(String aValue)
		{
			if (!mSorted)
			{
				if (!mValues.contains(aValue))
				{
					mValues.addElement(aValue);
				}
				return;
			}
			int low = 0;
			int high = mValues.size();
			while (low < high)
			{
				int middle = (low + high) >>> 1;
				if (mValues.get(middle).compareTo(aValue) < 0)
				{
					low = middle + 1;
				}
				else
				{
					high = middle;
				}
			}
			if (low == mValues.size() || !mValues.get(low).equals(aValue))
			{
				mValues.add(low, aValue);
			}
		}


		boolean accepts(String aValue)
		{
			return mChecked.isEmpty() || mChecked.contains(aValue);
		}


		private void selectValue(int aIndex, boolean aToggle)
		{
			if (aIndex < 0)
			{
				return;
			}
			String value = mValues.get(aIndex);
			if (aToggle)
			{
				if (mChecked.isEmpty())
				{
					for (int i = 0; i < mValues.size(); i++)
					{
						mChecked.add(mValues.get(i));
					}
				}
				if (!mChecked.add(value))
				{
					mChecked.remove(value);
				}
			}
			else
			{
				mChecked.clear();
				mChecked.add(value);
			}
			repaint();
			applyFilters();
			if (this == mSeverityFilter)
			{
				mFrequencyPanel.repaint();
			}
		}
	}


	private JPanel createDetailsPanel()
	{
		JPanel details = new JPanel(new BorderLayout(0, 8));
		details.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 4));
		details.setPreferredSize(new Dimension(280, 0));
		details.add(createPaneResizeHandle(details, false), BorderLayout.WEST);

		JPanel fields = new JPanel(new GridLayout(0, 1, 0, 2));
		mDetailTime = addDetailField(fields, "Time:");
		mDetailSeverity = addDetailField(fields, "Severity:");
		mDetailDepth = addDetailField(fields, "Depth:");
		mDetailTag = addDetailField(fields, "Tag:");

		mDetailMessage = new JTextArea();
		mDetailMessage.setLineWrap(true);
		mDetailMessage.setWrapStyleWord(true);
//		mDetailMessage.setBackground(mBackground);
		JScrollPane message = new JScrollPane(mDetailMessage);
		JLabel messageLabel = new JLabel("Message:");
		messageLabel.setLabelFor(mDetailMessage);
		JPanel messagePanel = new JPanel(new BorderLayout());
		messagePanel.add(messageLabel, BorderLayout.NORTH);
		messagePanel.add(message, BorderLayout.CENTER);

		JPanel content = new JPanel(new BorderLayout());
		content.add(fields, BorderLayout.NORTH);
		content.add(messagePanel, BorderLayout.CENTER);
		details.add(content, BorderLayout.CENTER);

		return details;
	}


	private JTextField addDetailField(JPanel aPanel, String aLabel)
	{
		aPanel.add(new JLabel(aLabel));
		JTextField field = new JTextField();
//		field.setBackground(mBackground);
		aPanel.add(field);
		return field;
	}


	private boolean matchesFilter(LogRow aRow)
	{
		int maxDepth = (Integer)mMaxDepthSpinner.getValue();
		if ((maxDepth != 0 && aRow.getDepth() > maxDepth)
			|| !mSeverityFilter.accepts(mSeverity[aRow.getSeverity()]) || !mTagFilter.accepts(aRow.getTag()))
		{
			return false;
		}
		String text = mTextFilter.getText().toLowerCase(Locale.ROOT);
		return mSeverity[aRow.getSeverity()].toLowerCase(Locale.ROOT).contains(text)
			|| aRow.getTag().toLowerCase(Locale.ROOT).contains(text)
			|| aRow.getMessage().toLowerCase(Locale.ROOT).contains(text);
	}


	private void applyFilters()
	{
		int oldRowSlots = getRowSlots();
		mVisibleRows.clear();
		for (int i = 0; i < mRows.size(); i++)
		{
			if (matchesFilter(mRows.get(i)))
			{
				mVisibleRows.add(mFirstRowNumber + i);
			}
		}
		updateScrollBar(0);
		if (oldRowSlots != getRowSlots())
		{
			mLogPanel.revalidate();
		}
		mLogPanel.repaint();
	}


	private void updateDetails()
	{
		Long selected = null;
		for (Long rowNumber : mSelectedRows)
		{
			selected = rowNumber;
		}
		LogRow row = selected == null ? null : mRows.get((int)(selected - mFirstRowNumber));
		mDetailTimestamp = row == null ? null : row.getTime();
		mDetailTime.setText(mDetailTimestamp == null ? "" : mDateFormat.format(mDetailTimestamp));
		mDetailSeverity.setText(row == null ? "" : mSeverity[row.getSeverity()]);
		mDetailDepth.setText(row == null ? "" : Integer.toString(row.getDepth()));
		mDetailTag.setText(row == null ? "" : row.getTag());
		mDetailMessage.setText(row == null ? "" : row.getMessage());
		mDetailMessage.setCaretPosition(0);
	}


	/**
	 * Adds a snapshot of a row asynchronously. This method can be called from multiple threads; calls from the same thread retain their
	 * order. The caller must not modify the row while this method is reading it. Severity must be a valid palette index, depth must be
	 * nonnegative, and the row, tag and message must not be null. When the retention limit is reached, up to ten oldest rows are discarded
	 * together. Severity and tag filters match checked values; clearing the last checked value selects all. Text matching is
	 * case-insensitive; a maximum depth of zero shows all depths. Hidden selections are retained, and displayed details remain when their
	 * row is discarded. The frequency graph counts received rows by timestamp and selected severity, regardless of text, tag or depth
	 * filters or retention.
	 */
	public void add(LogRow aLogRow)
	{
		Objects.requireNonNull(aLogRow, "row");
		long time = aLogRow.getTime();
		int severity = aLogRow.getSeverity();
		int depth = aLogRow.getDepth();
		String tag = Objects.requireNonNull(aLogRow.getTag(), "tag");
		String message = Objects.requireNonNull(aLogRow.getMessage(), "message");
		if (severity < 0 || severity >= mSeverity.length || depth < 0)
		{
			throw new IllegalArgumentException("Invalid row severity or depth");
		}
		LogRow row = new LogRow(time, severity, depth, tag, message);

		SwingUtilities.invokeLater(() ->
		{
			mFrequencyHistory.add(row.getTime(), row.getSeverity(), System.currentTimeMillis());
			if (mFrequencyPanel.isVisible())
			{
				mFrequencyPanel.repaint();
			}
			int value = mScrollBar.getValue();
			boolean atBottom = value == mScrollBar.getMaximum() - mScrollBar.getVisibleAmount();
			int oldRowSlots = getRowSlots();
			boolean evicted = false;
			if (mRows.size() >= mMaxLines)
			{
				int count = Math.min(mRowBatchSize, mRows.size());
				mRows.subList(0, count).clear();
				long firstRemaining = mFirstRowNumber + count;
				int removedVisible = 0;
				while (removedVisible < mVisibleRows.size() && mVisibleRows.get(removedVisible) < firstRemaining)
				{
					removedVisible++;
				}
				mVisibleRows.subList(0, removedVisible).clear();
				mSelectedRows.removeIf(rowNumber -> rowNumber < firstRemaining);
				if (mSelectionAnchor != null && mSelectionAnchor < firstRemaining)
				{
					mSelectionAnchor = null;
				}
				mFirstRowNumber = firstRemaining;
				value = Math.max(0, value - removedVisible);
				evicted = removedVisible > 0;
			}
			mRows.add(row);
			mTagFilter.addValue(row.getTag());
			if (matchesFilter(row))
			{
				mVisibleRows.add(mFirstRowNumber + mRows.size() - 1);
			}
			if (oldRowSlots != getRowSlots() || evicted)
			{
				updateScrollBar(atBottom ? Integer.MAX_VALUE : value);
			}
			if (oldRowSlots != getRowSlots())
			{
				mLogPanel.revalidate();
			}
			mLogPanel.repaint();
		});
	}


	private void updateScrollBar(int aValue)
	{
		int visibleRows = Math.max(1, mLogPanel.getHeight() / mRowHeight);
		int maximum = Math.max(visibleRows, getRowSlots());
		mScrollBar.setValues(Math.min(aValue, maximum - visibleRows), visibleRows, 0, maximum);
	}


	private int getRowSlots()
	{
		return ((mVisibleRows.size() + mRowBatchSize - 1) / mRowBatchSize) * mRowBatchSize;
	}


	/**
	 * Copies selected rows in display order as tab-separated number, displayed time, severity, tag and indented message.
	 */
	void copySelection(Clipboard aClipboard)
	{
		StringBuilder text = new StringBuilder();
		for (long rowNumber : new TreeSet<>(mSelectedRows))
		{
			LogRow row = mRows.get((int)(rowNumber - mFirstRowNumber));
			if (text.length() > 0)
			{
				text.append(System.lineSeparator());
			}
			text.append(rowNumber).append('\t')
				.append(mDateFormat.format(row.getTime())).append('\t')
				.append(mSeverity[row.getSeverity()]).append('\t')
				.append(row.getTag()).append('\t');
			for (int i = 0; i < row.getDepth(); i++)
			{
				text.append("    ");
			}
			text.append(row.getMessage());
		}
		if (text.length() > 0)
		{
			aClipboard.setContents(new StringSelection(text.toString()), null);
		}
	}

	private JPanel mLogPanel = new JPanel()
	{
		@Override
		protected void paintComponent(Graphics aGraphics)
		{
			super.paintComponent(aGraphics);
			Graphics2D g = (Graphics2D)aGraphics.create();
			try
			{
				g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);

				int w = getWidth();
				int h = getHeight();
				int y = 0;

				Stroke oldStroke = g.getStroke();
				int timeX = 14;
				FontMetrics metrics = g.getFontMetrics();
				String example = mDateFormat.format(0L);
				int digitWidth = 0;
				for (int i = 0; i < example.length(); i++)
				{
					char c = example.charAt(i);
					int digit = Character.digit(c, 10);
					if (digit >= 0)
					{
						for (int j = 0; j < 10; j++)
						{
							digitWidth = Math.max(digitWidth, metrics.charWidth(c - digit + j));
						}
					}
				}
				int formattedWidth = 0;
				for (int i = 0; i < example.length(); i++)
				{
					char c = example.charAt(i);
					formattedWidth += Character.digit(c, 10) >= 0 ? digitWidth : metrics.charWidth(c);
				}
				int timeWidth = Math.max(mTimeWidth, formattedWidth + 8);

				for (int rowIndex = mScrollBar.getValue(); y < h; rowIndex++)
				{
					y += mRowHeight;

					if (rowIndex < mVisibleRows.size())
					{
						long rowNumber = mVisibleRows.get(rowIndex);
						LogRow row = mRows.get((int)(rowNumber - mFirstRowNumber));
						boolean selected = mSelectedRows.contains(rowNumber);
						if (selected)
						{
							g.setColor(mSelectionColor);
							g.fillRect(0, y - mRowHeight, w, mRowHeight);
						}

						g.setColor(mSeverityColors[row.getSeverity()]);
						g.fillRect(4, y - mRowHeight, 6, mRowHeight - 1);

						g.setColor(selected ? mSeverityFilter.getSelectionForeground() : LogView.this.getForeground());
						g.drawString(mDateFormat.format(row.getTime()), timeX, y - 4);
						g.drawString(mSeverity[row.getSeverity()], timeX + timeWidth, y - 4);
						int tagX = timeX + timeWidth + mTypeWidth;
						Shape oldClip = g.getClip();
						g.clipRect(tagX, 0, mTagWidth, h);
						g.drawString(row.getTag(), tagX, y - 4);
						g.setClip(oldClip);
						g.drawString(row.getMessage(), timeX + timeWidth + mTypeWidth + mTagWidth + 20 + mIndentWidth * row.getDepth(), y - 4);

						g.setColor(mStrokeColor);
						g.setStroke(mLineStroke);
						for (int i = 0; i < row.getDepth(); i++)
						{
							int x = timeX + timeWidth + mTypeWidth + mTagWidth + 20 + mIndentWidth * i;
							g.drawLine(x, y - mRowHeight + 2, x, y - 1);
						}
						g.setStroke(oldStroke);
					}

					g.setColor(mGridColor);
					g.drawLine(0, y, w, y);
				}
			}
			finally
			{
				g.dispose();
			}
		}


		@Override
		public Dimension getPreferredSize()
		{
			Dimension dim = super.getPreferredSize();
			dim.height = getRowSlots() * mRowHeight;
			return dim;
		}
	};

	private transient AdjustmentListener mAdjustmentListener = aEvent ->
	{
		mLogPanel.repaint();
	};

	private ComponentAdapter mComponentAdapter = new ComponentAdapter()
	{
		@Override
		public void componentResized(ComponentEvent aEvent)
		{
			int value = mScrollBar.getValue();
			boolean atBottom = value == mScrollBar.getMaximum() - mScrollBar.getVisibleAmount();
			updateScrollBar(atBottom ? Integer.MAX_VALUE : value);
		}
	};

	private MouseAdapter mMouseAdapter = new MouseAdapter()
	{
		@Override
		public void mousePressed(MouseEvent aEvent)
		{
			if (!SwingUtilities.isLeftMouseButton(aEvent))
			{
				return;
			}
			mLogPanel.requestFocusInWindow();
			int rowIndex = mScrollBar.getValue() + aEvent.getY() / mRowHeight;
			if (aEvent.getY() < 0 || rowIndex >= mVisibleRows.size())
			{
				return;
			}

			long rowNumber = mVisibleRows.get(rowIndex);
			int anchorIndex = mSelectionAnchor == null ? -1 : mVisibleRows.indexOf(mSelectionAnchor);
			if (aEvent.isShiftDown() && anchorIndex >= 0)
			{
				if (!aEvent.isControlDown())
				{
					mSelectedRows.clear();
				}
				int first = Math.min(anchorIndex, rowIndex);
				int last = Math.max(anchorIndex, rowIndex);
				for (int i = first; i <= last; i++)
				{
					mSelectedRows.add(mVisibleRows.get(i));
				}
				mSelectedRows.remove(rowNumber);
				mSelectedRows.add(rowNumber);
			}
			else
			{
				if (!aEvent.isControlDown())
				{
					mSelectedRows.clear();
				}
				if (!mSelectedRows.add(rowNumber))
				{
					mSelectedRows.remove(rowNumber);
				}
				mSelectionAnchor = rowNumber;
			}
			updateDetails();
			mLogPanel.repaint();
		}


		@Override
		public void mouseWheelMoved(MouseWheelEvent aEvent)
		{
			mScrollBar.setValue(mScrollBar.getValue() + aEvent.getWheelRotation() * aEvent.getScrollAmount());
		}
	};
}
