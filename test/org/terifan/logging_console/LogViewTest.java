package org.terifan.logging_console;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.MediaTracker;
import java.awt.RenderingHints;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.swing.JCheckBox;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.terifan.logging_console.LogView.FrequencyHistory;


public class LogViewTest
{
	public static void main(String... args) throws Exception
	{
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(100);
			resize(views[0], 85);
		});
		LogView view = views[0];
		JScrollBar scrollBar = scrollBar(view);

		for (int i = 0; i < 10; i++)
		{
			view.add(row(i));
		}
		SwingUtilities.invokeAndWait(() ->
		{
			check(scrollBar.getVisibleAmount() == 5 && scrollBar.getMaximum() == 10, "initial scrollbar bounds");
			scrollBar.setValue(3);
		});

		SwingUtilities.invokeAndWait(() ->
		{
			for (int i = 10; i < 100; i++)
			{
				view.add(row(i));
			}
		});
		SwingUtilities.invokeAndWait(() -> check(scrollBar.getValue() == 3, "adding without eviction must preserve the viewport"));
		view.add(row(100));
		SwingUtilities.invokeAndWait(() ->
		{
			check(scrollBar.getValue() == 0, "eviction clamps the view when its rows are discarded");
			resize(view, 3400);
			check(scrollBar.getValue() == 0 && scrollBar.getVisibleAmount() == 200, "growing the viewport clamps the scroll position");
			resize(view, 85);
			check(scrollBar.getMaximum() == 100 && scrollBar.getVisibleAmount() == 5, "shrinking the viewport restores scrollbar bounds");
			JPanel panel = logPanel(view);
			BufferedImage image = new BufferedImage(800, 85, BufferedImage.TYPE_INT_RGB);
			Graphics graphics = image.getGraphics();
			try
			{
				panel.paint(graphics);
			}
			finally
			{
				graphics.dispose();
			}
		});

		Field rowsField = LogView.class.getDeclaredField("mRows");
		rowsField.setAccessible(true);
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				List<?> rows = (List<?>)rowsField.get(view);
				check(rows.size() == 91, "batch retention limit");
				check(((LogRow)rows.get(0)).getMessage().equals("10"), "oldest ten rows were evicted");
				check(((LogRow)rows.get(90)).getMessage().equals("100"), "newest row was retained");
			}
			catch (IllegalAccessException e)
			{
				throw new AssertionError(e);
			}
		});

		expectFailure(NullPointerException.class, () -> view.add((LogRow)null));
		expectFailure(NullPointerException.class, () -> view.add(new LogRow(0, 0, 0, null, "message")));
		expectFailure(NullPointerException.class, () -> view.add(new LogRow(0, 0, 0, "tag", null)));
		expectFailure(IllegalArgumentException.class, () -> view.add(new LogRow(0, 7, 0, "tag", "message")));
		expectFailure(IllegalArgumentException.class, () -> view.add(new LogRow(0, 0, -1, "tag", "message")));

		LogView[] concurrentView = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			concurrentView[0] = new LogView().setMaxLines(100);
			Thread[] producers = new Thread[4];
			for (int i = 0; i < producers.length; i++)
			{
				final int producer = i;
				producers[i] = new Thread(() ->
				{
					for (int j = 0; j < 75; j++)
					{
						concurrentView[0].add(row(producer * 75 + j));
					}
				});
				producers[i].start();
			}
			for (Thread producer : producers)
			{
				try
				{
					producer.join();
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
					throw new AssertionError(e);
				}
			}
		});
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				List<?> rows = (List<?>)rowsField.get(concurrentView[0]);
				check(rows.size() == 100 && new HashSet<>(rows).size() == 100, "concurrent burst retention");
			}
			catch (IllegalAccessException e)
			{
				throw new AssertionError(e);
			}
		});
		testSubmittedRowSnapshot();
		testConcurrentProducers();
		testGrowingAndFollowing();
		testBottomBatchStability();
		testSelectionAndCopy();
		testFiltersAndDetails();
		testFilteredScrolling();
		testDetailsAfterEviction();
		testFilterLists();
		testFilterAllSelection();
		testSectionLabels();
		testFrequencyHistory();
		testFrequencyGrid();
		testFrequencyGridColors();
		testPaneResizing();
		testPaneResizeInvalidation();
		testScrollbarLayout();
		testPaneButtonsAndFrequencyGraph();
		testFrequencyScaleStability();
		testResizeKeepsFollowState();
		testTimestampOptions();
		testDepthFilter();
	}


	private static void testSubmittedRowSnapshot() throws Exception
	{
		LogView[] views = new LogView[1];
		long time = System.currentTimeMillis() - 60_000;
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(100);
			LogRow row = new LogRow(time, 2, 3, "original tag", "original message");
			views[0].add(row);
			row.mTime = 0;
			row.mSeverity = 7;
			row.mDepth = -1;
			row.mTag = null;
			row.mMessage = null;
		});
		SwingUtilities.invokeAndWait(() ->
		{
			List<?> rows = field(views[0], "mRows", List.class);
			check(rows.size() == 1, "submitted row is retained");
			LogRow row = (LogRow)rows.get(0);
			check(row.getTime() == time && row.getSeverity() == 2 && row.getDepth() == 3 &&
				row.getTag().equals("original tag") && row.getMessage().equals("original message"),
				"row changes after submission do not affect the log");
			LogView.FrequencyHistory history = field(views[0], "mFrequencyHistory", LogView.FrequencyHistory.class);
			check(total(history.counts(System.currentTimeMillis())) == 1, "frequency uses the submitted snapshot");
		});
	}


	private static void testConcurrentProducers() throws Exception
	{
		final int producerCount = 8;
		final int rowsPerProducer = 100;
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() -> views[0] = new LogView().setMaxLines(producerCount * rowsPerProducer + 10));
		LogView view = views[0];
		long time = System.currentTimeMillis() - 60_000;
		CountDownLatch halfway = new CountDownLatch(producerCount);
		CountDownLatch resume = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(producerCount);
		Future<?>[] producers = new Future<?>[producerCount];
		try
		{
			for (int i = 0; i < producerCount; i++)
			{
				final int producer = i;
				producers[i] = executor.submit(() ->
				{
					for (int j = 0; j < rowsPerProducer; j++)
					{
						if (j == rowsPerProducer / 2)
						{
							halfway.countDown();
							if (!resume.await(30, TimeUnit.SECONDS))
							{
								throw new AssertionError("timed out waiting to resume producers");
							}
						}
						String prefix = j % 2 == 0 ? "match" : "other";
						view.add(new LogRow(time, (producer + j) % 7, j % 4, "producer" + producer, prefix + "-" + producer + "-" + j));
					}
					return null;
				});
			}
			check(halfway.await(30, TimeUnit.SECONDS), "producers reached halfway");
			SwingUtilities.invokeAndWait(() ->
			{
				field(view, "mTextFilter", JTextField.class).setText("match");
				field(view, "mMaxDepthSpinner", JSpinner.class).setValue(1);
			});
			resume.countDown();
			for (Future<?> producer : producers)
			{
				producer.get(30, TimeUnit.SECONDS);
			}
			SwingUtilities.invokeAndWait(() ->
			{
				List<?> rows = field(view, "mRows", List.class);
				List<?> visible = field(view, "mVisibleRows", List.class);
				check(rows.size() == producerCount * rowsPerProducer, "all concurrent rows are retained");
				int[] lastSequence = new int[producerCount];
				Arrays.fill(lastSequence, -1);
				int visibleIndex = 0;
				for (int i = 0; i < rows.size(); i++)
				{
					LogRow row = (LogRow)rows.get(i);
					String[] parts = row.getMessage().split("-");
					int producer = Integer.parseInt(parts[1]);
					int sequence = Integer.parseInt(parts[2]);
					check(sequence == ++lastSequence[producer], "each producer's rows arrive once and in order");
					check(row.getTag().equals("producer" + producer) && row.getSeverity() == (producer + sequence) % 7 &&
						row.getDepth() == sequence % 4, "concurrent row contents are intact");
					if (sequence % 4 == 0)
					{
						check(visibleIndex < visible.size() && visible.get(visibleIndex++).equals((long)i), "filtered concurrent row is visible");
					}
				}
				for (int sequence : lastSequence)
				{
					check(sequence == rowsPerProducer - 1, "every producer submitted all rows");
				}
				check(visibleIndex == visible.size(), "no extra rows match concurrent filters");
				LogView.FrequencyHistory history = field(view, "mFrequencyHistory", LogView.FrequencyHistory.class);
				check(total(history.counts(System.currentTimeMillis())) == rows.size(), "frequency includes all concurrent rows");
			});
		}
		finally
		{
			resume.countDown();
			executor.shutdownNow();
		}
	}


	private static LogRow row(int aNumber)
	{
		return new LogRow(0, 0, 0, "tag", Integer.toString(aNumber));
	}


	private static void testGrowingAndFollowing() throws Exception
	{
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(100);
			resize(views[0], 85);
		});
		LogView view = views[0];
		JScrollBar scrollBar = scrollBar(view);
		view.add(row(0));
		SwingUtilities.invokeAndWait(() ->
		{
			check(scrollBar.getMaximum() == 10 && scrollBar.getValue() == 5, "first row allocates ten slots and follows bottom");
			check(logPanel(view).getPreferredSize().height == 170, "empty slots contribute to preferred height");
		});
		for (int i = 1; i < 10; i++)
		{
			view.add(row(i));
		}
		SwingUtilities.invokeAndWait(() -> check(scrollBar.getMaximum() == 10 && scrollBar.getValue() == 5, "rows within a block do not grow it"));
		view.add(row(10));
		SwingUtilities.invokeAndWait(() ->
		{
			check(scrollBar.getMaximum() == 20 && scrollBar.getValue() == 15, "new block follows bottom");
			scrollBar.setValue(2);
		});
		for (int i = 11; i < 21; i++)
		{
			view.add(row(i));
		}
		SwingUtilities.invokeAndWait(() ->
		{
			check(scrollBar.getMaximum() == 30 && scrollBar.getValue() == 2, "scrolling away disables following");
			scrollBar.setValue(25);
		});
		for (int i = 21; i < 102; i++)
		{
			view.add(row(i));
		}
		SwingUtilities.invokeAndWait(() -> check(scrollBar.getMaximum() == 100 && scrollBar.getValue() == 95, "bottom remains pinned during eviction"));
		Field rowsField = LogView.class.getDeclaredField("mRows");
		rowsField.setAccessible(true);
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				List<?> rows = (List<?>)rowsField.get(view);
				check(rows.size() == 92 && ((LogRow)rows.get(0)).getMessage().equals("10"), "rows are evicted in batches");
				scrollBar.setValue(20);
			}
			catch (IllegalAccessException e)
			{
				throw new AssertionError(e);
			}
		});
		for (int i = 102; i < 110; i++)
		{
			view.add(row(i));
		}
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				List<?> rows = (List<?>)rowsField.get(view);
				check(rows.size() == 100 && ((LogRow)rows.get(0)).getMessage().equals("10") && scrollBar.getValue() == 20, "filling the remaining slots keeps the viewport stable");
			}
			catch (IllegalAccessException e)
			{
				throw new AssertionError(e);
			}
		});
		view.add(row(110));
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				List<?> rows = (List<?>)rowsField.get(view);
				check(rows.size() == 91 && ((LogRow)rows.get(0)).getMessage().equals("20") && scrollBar.getValue() == 10, "next batch preserves the visible row");
			}
			catch (IllegalAccessException e)
			{
				throw new AssertionError(e);
			}
		});
	}


	private static void testBottomBatchStability() throws Exception
	{
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(100);
			resize(views[0], 170);
		});
		LogView view = views[0];
		for (int i = 0; i <= 100; i++)
		{
			view.add(row(i));
		}
		Field rowsField = LogView.class.getDeclaredField("mRows");
		rowsField.setAccessible(true);
		SwingUtilities.invokeAndWait(() -> checkFirstVisible(view, rowsField, "100"));
		for (int i = 101; i < 110; i++)
		{
			view.add(row(i));
		}
		SwingUtilities.invokeAndWait(() -> checkFirstVisible(view, rowsField, "100"));
		view.add(row(110));
		SwingUtilities.invokeAndWait(() -> checkFirstVisible(view, rowsField, "110"));
	}


	private static void checkFirstVisible(LogView aView, Field aRowsField, String aMessage)
	{
		try
		{
			JScrollBar scrollBar = scrollBar(aView);
			List<?> rows = (List<?>)aRowsField.get(aView);
			check(scrollBar.getValue() == 90 && ((LogRow)rows.get(scrollBar.getValue())).getMessage().equals(aMessage), "bottom advances only after ten rows");
		}
		catch (IllegalAccessException e)
		{
			throw new AssertionError(e);
		}
	}


	private static void testSelectionAndCopy() throws Exception
	{
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(100);
			resize(views[0], 170);
			for (int i = 0; i < 5; i++)
			{
				views[0].add(new LogRow(0, i, i == 2 ? 1 : 0, "tag", Integer.toString(i)));
			}
		});
		LogView view = views[0];
		Clipboard clipboard = new Clipboard("test");
		SwingUtilities.invokeAndWait(() ->
		{
			JPanel panel = logPanel(view);
			check(panel.isFocusable(), "log panel can receive keyboard focus");
			Object action = view.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(KeyStroke.getKeyStroke(KeyEvent.VK_C, InputEvent.CTRL_DOWN_MASK));
			check(action != null && view.getActionMap().get(action) != null, "Ctrl+C action is bound");
			click(panel, 1, 0);
			click(panel, 3, InputEvent.CTRL_DOWN_MASK);
			click(panel, 4, InputEvent.SHIFT_DOWN_MASK);
			click(panel, 1, InputEvent.CTRL_DOWN_MASK);
			click(panel, 3, InputEvent.CTRL_DOWN_MASK);
			view.copySelection(clipboard);
		});
		String time = new SimpleDateFormat("HH:mm:ss").format(0L);
		String separator = System.lineSeparator();
		check(clipboard.getData(DataFlavor.stringFlavor).equals("1\t" + time + "\tVERBOSE\ttag\t1" + separator + "4\t" + time + "\tERROR\ttag\t4"), "toggle and range selection copy in row order");
		SwingUtilities.invokeAndWait(() ->
		{
			JPanel panel = logPanel(view);
			click(panel, 2, InputEvent.SHIFT_DOWN_MASK);
			click(panel, 9, 0);
			view.setForeground(Color.BLUE);
			BufferedImage image = new BufferedImage(800, 170, BufferedImage.TYPE_INT_RGB);
			Graphics g = image.getGraphics();
			try
			{
				panel.paint(g);
			}
			finally
			{
				g.dispose();
			}
			JList<?> severity = field(view, "mSeverityFilter", JList.class);
			check(image.getRGB(790, 2 * 17 + 1) == severity.getSelectionBackground().getRGB(), "selected row matches list selection color");
			check(image.getRGB(790, 1 * 17 + 1) == panel.getBackground().getRGB(), "unselected row is not highlighted");
			check((image.getRGB(4, 7) & 0xFFFFFF) == color(view, 0), "debug severity square at row start");
			check((image.getRGB(4, 24) & 0xFFFFFF) == color(view, 1), "verbose severity square at row start");
			check((image.getRGB(4, 41) & 0xFFFFFF) == color(view, 2), "selected row severity square at row start");
			check(hasBlueText(image, 0, 14, 104) && hasBlueText(image, 0, 104, 204) &&
				hasBlueText(image, 0, 204, 454) && hasBlueText(image, 0, 454, 800),
				"unselected row text uses the component foreground");
			severity.setSelectionBackground(new javax.swing.plaf.ColorUIResource(60, 60, 60));
			severity.setSelectionForeground(new javax.swing.plaf.ColorUIResource(255, 0, 0));
			g = image.getGraphics();
			try
			{
				panel.paint(g);
				check(image.getRGB(790, 2 * 17 + 1) == severity.getSelectionBackground().getRGB(), "selected row follows list color changes");
				check(hasDominantText(image, 2, 14, 104, 16) && hasDominantText(image, 2, 104, 204, 16) &&
					hasDominantText(image, 2, 204, 454, 16) && hasDominantText(image, 2, 454, 800, 16),
					"all selected row text uses the list selection foreground");
				severity.setSelectionForeground(new javax.swing.plaf.ColorUIResource(0, 255, 0));
				panel.paint(g);
				check(hasDominantText(image, 2, 104, 204, 8), "selected row text follows selection foreground changes");
				severity.updateUI();
				panel.paint(g);
				check(image.getRGB(790, 2 * 17 + 1) == severity.getSelectionBackground().getRGB(), "selected row follows look and feel updates");
			}
			finally
			{
				g.dispose();
			}
			view.copySelection(clipboard);
		});
		check(clipboard.getData(DataFlavor.stringFlavor).equals("2\t" + time + "\tINFO\ttag\t    2" + separator + "3\t" + time + "\tWARN\ttag\t3"), "shift range and indentation");
		SwingUtilities.invokeAndWait(() ->
		{
			for (int i = 5; i <= 10; i++)
			{
				view.add(row(i));
			}
		});
		SwingUtilities.invokeAndWait(() ->
		{
			JPanel panel = logPanel(view);
			JScrollBar scrollBar = scrollBar(view);
			scrollBar.setValue(0);
			click(panel, 0, 0);
			scrollBar.setValue(10);
			click(panel, 0, InputEvent.CTRL_DOWN_MASK);
			for (int i = 11; i <= 100; i++)
			{
				view.add(row(i));
			}
		});
		SwingUtilities.invokeAndWait(() -> view.copySelection(clipboard));
		check(clipboard.getData(DataFlavor.stringFlavor).equals("10\t" + time + "\tDEBUG\ttag\t10"), "eviction removes only the evicted selection");
		SwingUtilities.invokeAndWait(() ->
		{
			check(scrollBar(view).getValue() == 90, "view is at bottom after growth");
			click(logPanel(view), 0, 0);
			view.copySelection(clipboard);
		});
		check(clipboard.getData(DataFlavor.stringFlavor).equals("100\t" + time + "\tDEBUG\ttag\t100"), "clicks select the scrolled row");
	}


	private static boolean hasBlueText(BufferedImage aImage, int aRow, int aStartX, int aEndX)
	{
		for (int y = aRow * 17 + 1; y < (aRow + 1) * 17; y++)
		{
			for (int x = aStartX; x < aEndX; x++)
			{
				int rgb = aImage.getRGB(x, y);
				if ((rgb & 255) - ((rgb >> 16) & 255) > 50)
				{
					return true;
				}
			}
		}
		return false;
	}


	private static boolean hasDominantText(BufferedImage aImage, int aRow, int aStartX, int aEndX, int aShift)
	{
		for (int y = aRow * 17 + 1; y < (aRow + 1) * 17; y++)
		{
			for (int x = aStartX; x < aEndX; x++)
			{
				int rgb = aImage.getRGB(x, y);
				int dominant = (rgb >> aShift) & 255;
				if (dominant - (rgb & 255) > 50 && dominant - ((rgb >> (aShift == 16 ? 8 : 16)) & 255) > 50)
				{
					return true;
				}
			}
		}
		return false;
	}


	private static void testFiltersAndDetails() throws Exception
	{
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(10);
			views[0].setSize(1000, 400);
			resize(views[0], 170);
			views[0].add(new LogRow(0, 0, 0, "Alpha", "start"));
			views[0].add(new LogRow(0, 4, 1, "Beta", "HTTP failure"));
			views[0].add(new LogRow(0, 2, 0, "Alpha", "details"));
			views[0].add(new LogRow(0, 4, 2, "Gamma", "connection lost"));
		});
		LogView view = views[0];
		Clipboard clipboard = new Clipboard("filter test");
		SwingUtilities.invokeAndWait(() ->
		{
			JList<?> severity = field(view, "mSeverityFilter", JList.class);
			JTextField text = field(view, "mTextFilter", JTextField.class);
			JPanel panel = logPanel(view);
			JPanel leftPane = (JPanel)view.getComponent(2);
			JPanel toolbar = (JPanel)((java.awt.BorderLayout)leftPane.getLayout()).getLayoutComponent(java.awt.BorderLayout.NORTH);
			JPanel content = (JPanel)((java.awt.BorderLayout)leftPane.getLayout()).getLayoutComponent(java.awt.BorderLayout.CENTER);
			JPanel controls = (JPanel)((java.awt.BorderLayout)content.getLayout()).getLayoutComponent(java.awt.BorderLayout.NORTH);
			JToggleButton toggle = (JToggleButton)toolbar.getComponent(2);
			JPanel details = field(view, "mDetailsPanel", JPanel.class);
			check(!details.isVisible(), "details initially closed");
			toggle.doClick();
			check(details.isVisible(), "details toggle opens pane");
			view.doLayout();
			leftPane.doLayout();
			toolbar.doLayout();
			content.doLayout();
			controls.doLayout();
			((JPanel)view.getComponent(0)).doLayout();
			((JPanel)view.getComponent(1)).doLayout();
			details.doLayout();
			check(leftPane.getX() == 0 && toolbar.getY() < content.getY(), "controls are arranged in the left pane");
			check(severity.getY() > text.getY() && severity.getHeight() >= severity.getPreferredSize().height, "severity options are expanded below the text filter");
			check(details.getWidth() > 0 &&
				SwingUtilities.convertPoint(details, 0, 0, view).x >= SwingUtilities.convertPoint(scrollBar(view), scrollBar(view).getWidth(), 0, view).x,
				"details pane is laid out to the right of the scrollbar");
			JPanel fields = (JPanel)field(view, "mDetailTag", JTextField.class).getParent();
			fields.doLayout();
			check(field(view, "mDetailTag", JTextField.class).getY() > field(view, "mDetailTime", JTextField.class).getY(), "details fields are vertical");
			click(panel, 0, 0);
			click(panel, 1, InputEvent.CTRL_DOWN_MASK);
			check(field(view, "mDetailSeverity", JTextField.class).getText().equals("ERROR") &&
				field(view, "mDetailDepth", JTextField.class).getText().equals("1") &&
				field(view, "mDetailTag", JTextField.class).getText().equals("Beta") &&
				field(view, "mDetailMessage", JTextArea.class).getText().equals("HTTP failure"),
				"details show latest selected row");
			check(field(view, "mDetailTag", JTextField.class).isEditable() &&
				field(view, "mDetailMessage", JTextArea.class).isEditable(), "details can be edited");
			text.setText("aLpHa");
			checkVisible(view, 0L, 2L);
			text.setText("iNfO");
			checkVisible(view, 2L);
			text.setText("CONNECTION");
			checkVisible(view, 3L);
			selectFilter(severity, "ERROR", false);
			text.setText("error");
			checkVisible(view, 1L, 3L);
			view.copySelection(clipboard);
			check(field(view, "mDetailTag", JTextField.class).getText().equals("Beta"), "details retain hidden selections");
			toggle.doClick();
			check(!details.isVisible(), "details toggle closes pane");
			toggle.doClick();
			views[0].add(new LogRow(0, 4, 0, "Delta", "new"));
			views[0].add(row(5));
		});
		String time = new SimpleDateFormat("HH:mm:ss").format(0L);
		check(clipboard.getData(DataFlavor.stringFlavor).equals("0\t" + time + "\tDEBUG\tAlpha\tstart" + System.lineSeparator() +
			"1\t" + time + "\tERROR\tBeta\t    HTTP failure"), "copy retains hidden selections");
		SwingUtilities.invokeAndWait(() ->
		{
			checkVisible(view, 1L, 3L, 4L);
			JPanel panel = logPanel(view);
			click(panel, 0, 0);
			click(panel, 1, InputEvent.SHIFT_DOWN_MASK);
			view.copySelection(clipboard);
			check(field(view, "mDetailTag", JTextField.class).getText().equals("Gamma"), "range details follow clicked row");
			click(panel, 1, InputEvent.CTRL_DOWN_MASK);
			check(field(view, "mDetailTag", JTextField.class).getText().equals("Beta"), "deselecting latest restores previous selection");
			field(view, "mTextFilter", JTextField.class).setText("no match");
			checkVisible(view);
			check(field(view, "mDetailTag", JTextField.class).getText().equals("Beta"), "filtering does not clear details");
			for (int i = 6; i <= 10; i++)
			{
				view.add(row(i));
			}
		});
		check(clipboard.getData(DataFlavor.stringFlavor).equals("1\t" + time + "\tERROR\tBeta\t    HTTP failure" + System.lineSeparator() +
			"3\t" + time + "\tERROR\tGamma\t        connection lost"), "shift selects only visible rows");
		SwingUtilities.invokeAndWait(() ->
		{
			checkVisible(view);
			check(field(view, "mDetailSeverity", JTextField.class).getText().equals("ERROR") &&
				field(view, "mDetailDepth", JTextField.class).getText().equals("1") &&
				field(view, "mDetailTag", JTextField.class).getText().equals("Beta") &&
				field(view, "mDetailMessage", JTextArea.class).getText().equals("HTTP failure"),
				"details remain after selected row eviction");
			field(view, "mTextFilter", JTextField.class).setText("");
			selectFilter(field(view, "mSeverityFilter", JList.class), "DEBUG", false);
			checkVisible(view, 10L);
			click(logPanel(view), 0, 0);
			check(field(view, "mDetailMessage", JTextArea.class).getText().equals("10"), "a new selection replaces preserved details");
		});
	}


	private static void testDetailsAfterEviction() throws Exception
	{
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(20);
			resize(views[0], 340);
			for (int i = 0; i < 20; i++)
			{
				views[0].add(row(i));
			}
		});
		LogView view = views[0];
		Clipboard clipboard = new Clipboard("eviction test");
		SwingUtilities.invokeAndWait(() ->
		{
			JPanel panel = logPanel(view);
			click(panel, 15, 0);
			click(panel, 0, InputEvent.CTRL_DOWN_MASK);
			check(field(view, "mDetailMessage", JTextArea.class).getText().equals("0"), "latest selection shown before eviction");
			view.add(row(20));
		});
		SwingUtilities.invokeAndWait(() ->
		{
			check(field(view, "mDetailMessage", JTextArea.class).getText().equals("0"), "eviction does not replace details with another selected row");
			view.copySelection(clipboard);
			click(logPanel(view), 5, 0);
			check(field(view, "mDetailMessage", JTextArea.class).getText().equals("15"), "remaining row can replace preserved details");
		});
		String time = new SimpleDateFormat("HH:mm:ss").format(0L);
		check(clipboard.getData(DataFlavor.stringFlavor).equals("15\t" + time + "\tDEBUG\ttag\t15"), "evicted rows are still removed from selection");
	}


	private static void testFilteredScrolling() throws Exception
	{
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(30);
			resize(views[0], 85);
			for (int i = 0; i < 30; i++)
			{
				views[0].add(new LogRow(0, i % 2 == 0 ? 0 : 4, 0, "tag", Integer.toString(i)));
			}
		});
		LogView view = views[0];
		SwingUtilities.invokeAndWait(() ->
		{
			selectFilter(field(view, "mSeverityFilter", JList.class), "ERROR", false);
			checkVisible(view, 1L, 3L, 5L, 7L, 9L, 11L, 13L, 15L, 17L, 19L, 21L, 23L, 25L, 27L, 29L);
			scrollBar(view).setValue(7);
			view.add(row(30));
		});
		SwingUtilities.invokeAndWait(() ->
		{
			checkVisible(view, 11L, 13L, 15L, 17L, 19L, 21L, 23L, 25L, 27L, 29L);
			check(scrollBar(view).getValue() == 2, "filtered eviction preserves the visible row");
			view.add(new LogRow(0, 4, 0, "tag", "31"));
		});
		SwingUtilities.invokeAndWait(() ->
		{
			checkVisible(view, 11L, 13L, 15L, 17L, 19L, 21L, 23L, 25L, 27L, 29L, 31L);
			check(scrollBar(view).getValue() == 2 && scrollBar(view).getMaximum() == 20, "matching rows grow filtered slots without moving a scrolled view");
		});
	}


	private static void testFilterLists() throws Exception
	{
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(10);
			views[0].setSize(1000, 400);
			resize(views[0], 170);
			views[0].add(new LogRow(0, 0, 0, "Alpha", "first"));
			views[0].add(new LogRow(0, 4, 0, "Beta", "second"));
			views[0].add(new LogRow(0, 2, 0, "Alpha", "third"));
			views[0].add(new LogRow(0, 4, 0, "Gamma", "fourth"));
		});
		LogView view = views[0];
		SwingUtilities.invokeAndWait(() ->
		{
			JList<?> severity = field(view, "mSeverityFilter", JList.class);
			JList<?> tags = field(view, "mTagFilter", JList.class);
			check(listValues(severity).equals(Arrays.asList("DEBUG", "VERBOSE", "INFO", "WARN", "ERROR", "SEVERE", "FATAL")), "severity order");
			check(listValues(tags).equals(Arrays.asList("Alpha", "Beta", "Gamma")), "tags are unique and sorted");
			checkAllChecked(severity);
			checkAllChecked(tags);
			selectFilter(severity, "ERROR", false);
			checkVisible(view, 1L, 3L);
			check(isChecked(severity, 4), "name selects only that severity");
			selectFilter(severity, "INFO", true);
			checkVisible(view, 1L, 2L, 3L);
			selectFilter(severity, "ERROR", true);
			checkVisible(view, 2L);
			selectFilter(severity, "INFO", true);
			checkVisible(view, 0L, 1L, 2L, 3L);
			checkAllChecked(severity);
			severity.setSelectedIndex(6);
			severity.getActionMap().get("toggleFilter").actionPerformed(new java.awt.event.ActionEvent(severity, 0, ""));
			checkVisible(view, 0L, 1L, 2L, 3L);
			check(!isChecked(severity, 6), "space unchecks one severity from all");
			severity.getActionMap().get("onlyFilter").actionPerformed(new java.awt.event.ActionEvent(severity, 0, ""));
			checkVisible(view);
			severity.getActionMap().get("toggleFilter").actionPerformed(new java.awt.event.ActionEvent(severity, 0, ""));
			checkVisible(view, 0L, 1L, 2L, 3L);
			checkAllChecked(severity);
			selectFilter(tags, "Alpha", true);
			checkVisible(view, 1L, 3L);
			check(!isChecked(tags, 0), "checkbox unchecks one tag from all");
			selectFilter(tags, "Alpha", false);
			checkVisible(view, 0L, 2L);
			selectFilter(tags, "Beta", true);
			checkVisible(view, 0L, 1L, 2L);
			selectFilter(tags, "Gamma", false);
			checkVisible(view, 3L);
			selectFilter(tags, "Gamma", true);
			checkVisible(view, 0L, 1L, 2L, 3L);
			checkAllChecked(tags);
			selectFilter(severity, "DEBUG", false);
			selectFilter(severity, "INFO", true);
			selectFilter(tags, "Alpha", false);
			field(view, "mTextFilter", JTextField.class).setText("aLp");
			checkVisible(view, 0L, 2L);
			view.add(new LogRow(0, 2, 0, "Aardvark", "alp"));
			view.add(new LogRow(0, 2, 0, "Alpha", "alp"));
		});
		SwingUtilities.invokeAndWait(() ->
		{
			JList<?> tags = field(view, "mTagFilter", JList.class);
			check(listValues(tags).equals(Arrays.asList("Aardvark", "Alpha", "Beta", "Gamma")), "new tags are inserted in sorted order without duplicates");
			check(isChecked(tags, 1), "inserting a sorted tag preserves the checked value");
			checkVisible(view, 0L, 2L, 5L);
			for (int i = 0; i < 50; i++)
			{
				view.add(new LogRow(0, 0, 0, String.format("tag%02d", i), "message"));
			}
		});
		SwingUtilities.invokeAndWait(() ->
		{
			JList<?> tags = field(view, "mTagFilter", JList.class);
			List<?> values = listValues(tags);
			check(values.size() == 54 && values.subList(0, 4).equals(Arrays.asList("Aardvark", "Alpha", "Beta", "Gamma")), "observed tags remain after eviction");
			JPanel leftPane = (JPanel)view.getComponent(2);
			view.doLayout();
			leftPane.doLayout();
			JPanel content = (JPanel)((java.awt.BorderLayout)leftPane.getLayout()).getLayoutComponent(java.awt.BorderLayout.CENTER);
			content.doLayout();
			JPanel tagsPanel = (JPanel)((java.awt.BorderLayout)content.getLayout()).getLayoutComponent(java.awt.BorderLayout.CENTER);
			tagsPanel.doLayout();
			JScrollPane scroll = (JScrollPane)SwingUtilities.getAncestorOfClass(JScrollPane.class, tags);
			scroll.doLayout();
			check(scroll.getViewport().getView() == tags && tags.getPreferredSize().height > scroll.getViewport().getHeight(), "long tag list is scrollable");
			checkVisible(view);
			view.add(new LogRow(0, 0, 0, "Alpha", "alp"));
		});
		SwingUtilities.invokeAndWait(() -> checkVisible(view, 56L));
	}


	private static void testFilterAllSelection() throws Exception
	{
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(20);
			views[0].add(new LogRow(0, 0, 0, "Alpha", "first"));
			views[0].add(new LogRow(0, 0, 0, "Beta", "second"));
		});
		LogView view = views[0];
		SwingUtilities.invokeAndWait(() ->
		{
			JList<?> tags = field(view, "mTagFilter", JList.class);
			checkAllChecked(tags);
			selectFilter(tags, "Alpha", false);
			view.add(new LogRow(0, 0, 0, "Gamma", "excluded"));
		});
		SwingUtilities.invokeAndWait(() ->
		{
			JList<?> tags = field(view, "mTagFilter", JList.class);
			check(!isChecked(tags, 2), "new tags remain unchecked when a subset is selected");
			checkVisible(view, 0L);
			selectFilter(tags, "Alpha", true);
			checkAllChecked(tags);
			view.add(new LogRow(0, 0, 0, "Delta", "included"));
		});
		SwingUtilities.invokeAndWait(() ->
		{
			JList<?> tags = field(view, "mTagFilter", JList.class);
			checkAllChecked(tags);
			checkVisible(view, 0L, 1L, 2L, 3L);
		});
	}


	private static void checkAllChecked(JList<?> aList)
	{
		for (int i = 0; i < aList.getModel().getSize(); i++)
		{
			check(isChecked(aList, i), "all filter values are checked");
		}
	}


	private static void testSectionLabels() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			LogView view = new LogView();
			checkSectionLabel(field(view, "mTagFilter", JList.class), "Tags:");
			checkSectionLabel(field(view, "mDetailMessage", JTextArea.class), "Message:");
		});
	}


	private static void checkSectionLabel(JComponent aComponent, String aText)
	{
		JScrollPane scroll = (JScrollPane)SwingUtilities.getAncestorOfClass(JScrollPane.class, aComponent);
		JPanel section = (JPanel)scroll.getParent();
		JLabel label = (JLabel)((java.awt.BorderLayout)section.getLayout()).getLayoutComponent(java.awt.BorderLayout.NORTH);
		check(label.getText().equals(aText) && label.getLabelFor() == aComponent, "section label identifies its control");
		check(!(scroll.getBorder() instanceof javax.swing.border.TitledBorder), "section uses a normal scroll pane border");
	}


	private static void testFrequencyHistory()
	{
		LogView lw = new LogView().setMaxLines(100);
		FrequencyHistory history = lw.new FrequencyHistory(7);
		long now = 10_000_000L;
		long start = (Math.floorDiv(now, 60_000L) - 239) * 60_000L;
		history.add(start - 1, 0, now);
		history.add(start, 0, now);
		history.add(start + 59_999, 1, now);
		history.add(start + 60_000, 2, now);
		history.add(now - 1, 4, now);
		history.add(now, 4, now);
		history.add(now + 1000, 3, now);
		long[][] counts = history.counts(now);
		check(counts.length == 240 && counts[0][0] == 1 && counts[0][1] == 1 && counts[1][2] == 1, "four-hour history uses fixed minute boundaries");
		check(counts[239][4] == 2 && counts[239][3] == 0 && total(counts) == 5, "latest bucket excludes future rows");
		check(history.counts(now + 1000)[239][3] == 1, "future timestamp becomes visible when reached");
		check(total(history.counts(now + 60_001)) == 4, "old events expire from the rolling window");

		FrequencyHistory stable = lw.new FrequencyHistory(7);
		stable.add(now - 45_000, 0, now);
		stable.add(now - 50_000, 0, now);
		check(stable.counts(now)[238][0] == 2 && stable.counts(now + 12_000)[238][0] == 2, "bucket counts remain stable between minute boundaries");
	}


	private static void testFrequencyGrid() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			for (int count : new int[]{0, 1, 2, 5})
			{
				LogView view = new LogView().setMaxLines(10);
				LogView.FrequencyHistory history = field(view, "mFrequencyHistory", LogView.FrequencyHistory.class);
				long now = System.currentTimeMillis();
				for (int i = 0; i < count; i++)
				{
					history.add(now, 1, now);
				}
				JPanel graph = field(view, "mFrequencyPanel", JPanel.class);
				graph.setSize(1000, 200);
				BufferedImage image = paintGraph(graph);
				int lineHeight = graph.getFontMetrics(graph.getFont()).getHeight();
				int bottom = graph.getHeight() - lineHeight - 4;
				int middle = bottom - (bottom - 8) / 2;
				BufferedImage expected = new BufferedImage(1000, 200, BufferedImage.TYPE_INT_RGB);
				Graphics graphics = expected.getGraphics();
				try
				{
					((Graphics2D)graphics).setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
					graphics.setColor(graph.getBackground());
					graphics.fillRect(0, 0, expected.getWidth(), expected.getHeight());
					graphics.setColor(view.getForeground());
					graphics.setFont(graph.getFont());
					if (count > 0)
					{
						String label = count == 1 ? "0.5" : count == 2 ? "1" : "2.5";
						graphics.drawString(label, 2, middle + (graphics.getFontMetrics().getAscent() - graphics.getFontMetrics().getDescent()) / 2);
					}
				}
				finally
				{
					graphics.dispose();
				}
				for (int y = middle - lineHeight / 2; y <= middle + lineHeight / 2; y++)
				{
					for (int x = 0; x < 32; x++)
					{
						check(image.getRGB(x, y) == expected.getRGB(x, y), "frequency midpoint label is accurate");
					}
				}
				int background = graph.getBackground().getRGB();
				int horizontalDots = 0;
				int verticalDots = 0;
				for (int i = 0; i < 20; i++)
				{
					horizontalDots += image.getRGB(100 + i, middle) == background ? 0 : 1;
					verticalDots += image.getRGB(272, 30 + i) == background ? 0 : 1;
				}
				check(horizontalDots > 0 && horizontalDots < 20, "frequency horizontal grid is dotted");
				check(verticalDots > 0 && verticalDots < 20, "frequency vertical grid is dotted");
			}
		});
	}


	private static void testFrequencyGridColors() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			LogView view = new LogView().setMaxLines(10);
			JPanel graph = field(view, "mFrequencyPanel", JPanel.class);
			graph.setSize(1000, 200);
			Color[] backgrounds = {new Color(200, 150, 100), new Color(10, 30, 50), new Color(10, 30, 50)};
			Color[] foregrounds = {new Color(100, 50, 0), new Color(100, 50, 0), new Color(110, 130, 150)};
			Color[] gridColors = {new Color(180, 130, 80), new Color(28, 34, 40), new Color(30, 50, 70)};
			for (int i = 0; i < backgrounds.length; i++)
			{
				view.setBackground(backgrounds[i]);
				view.setForeground(foregrounds[i]);
				JPanel log = logPanel(view);
				log.setSize(800, 85);
				BufferedImage logImage = new BufferedImage(800, 85, BufferedImage.TYPE_INT_RGB);
				Graphics logGraphics = logImage.getGraphics();
				try
				{
					log.paint(logGraphics);
				}
				finally
				{
					logGraphics.dispose();
				}
				check(logImage.getRGB(100, 1) == backgrounds[i].getRGB(), "log uses the updated background");
				check(logImage.getRGB(100, 17) == gridColors[i].getRGB(), "log separators use the updated grid color");
				check(logImage.getRGB(0, 10) == gridColors[i].getRGB(), "log border uses the updated grid color");
				check(graph.getBackground().equals(backgrounds[i]), "frequency graph uses the updated background");
				BufferedImage image = paintGraph(graph);
				int bottom = graph.getHeight() - graph.getFontMetrics(graph.getFont()).getHeight() - 4;
				int middle = bottom - (bottom - 8) / 2;
				int horizontalDots = 0;
				int verticalDots = 0;
				for (int j = 0; j < 20; j++)
				{
					int horizontal = image.getRGB(100 + j, middle);
					int vertical = image.getRGB(272, 30 + j);
					check(horizontal == backgrounds[i].getRGB() || horizontal == gridColors[i].getRGB(), "horizontal grid uses the blended color");
					check(vertical == backgrounds[i].getRGB() || vertical == gridColors[i].getRGB(), "vertical grid uses the blended color");
					horizontalDots += horizontal == gridColors[i].getRGB() ? 1 : 0;
					verticalDots += vertical == gridColors[i].getRGB() ? 1 : 0;
					check(image.getRGB(100 + j, bottom) == gridColors[i].getRGB(), "frequency baseline uses the blended color");
				}
				check(horizontalDots > 0 && verticalDots > 0, "blended grid lines are visible");
			}
		});
	}


	private static void testPaneResizing() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			LogView view = new LogView().setMaxLines(10);
			view.setSize(1100, 400);
			JPanel left = (JPanel)view.getComponent(2);
			JPanel toolbar = (JPanel)((java.awt.BorderLayout)left.getLayout()).getLayoutComponent(java.awt.BorderLayout.NORTH);
			JToggleButton filtersButton = (JToggleButton)toolbar.getComponent(0);
			JToggleButton detailsButton = (JToggleButton)toolbar.getComponent(2);
			JPanel details = field(view, "mDetailsPanel", JPanel.class);
			detailsButton.doClick();
			layoutPanes(view, left, details);

			JComponent leftHandle = (JComponent)((java.awt.BorderLayout)left.getLayout()).getLayoutComponent(java.awt.BorderLayout.EAST);
			JComponent rightHandle = (JComponent)((java.awt.BorderLayout)details.getLayout()).getLayoutComponent(java.awt.BorderLayout.WEST);
			dragHandle(leftHandle, 100);
			layoutPanes(view, left, details);
			check(left.getWidth() == 320, "filter pane resizes by dragging");
			dragHandle(rightHandle, -80);
			layoutPanes(view, left, details);
			check(details.getWidth() == 360, "details pane resizes by dragging");

			filtersButton.doClick();
			layoutPanes(view, left, details);
			check(!leftHandle.isVisible() && left.getWidth() < 320, "collapsed filters hide the resize handle");
			filtersButton.doClick();
			detailsButton.doClick();
			detailsButton.doClick();
			layoutPanes(view, left, details);
			check(leftHandle.isVisible() && left.getWidth() == 320 && details.getWidth() == 360, "pane widths survive collapse and reopen");

			dragHandle(rightHandle, 2000);
			layoutPanes(view, left, details);
			check(details.getWidth() == 80, "details pane has a minimum width");
			dragHandle(rightHandle, -2000);
			layoutPanes(view, left, details);
			check(logPanel(view).getWidth() >= 80, "pane resizing preserves space for the log");
			dragHandle(leftHandle, -2000);
			layoutPanes(view, left, details);
			check(left.getWidth() == 80, "filter pane has a minimum width");
		});
	}


	private static void testPaneResizeInvalidation() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			JPanel host = new JPanel(new java.awt.BorderLayout());
			LogView view = new LogView().setMaxLines(10);
			host.add(view);
			host.setSize(1100, 400);
			host.addNotify();
			try
			{
				JPanel left = (JPanel)view.getComponent(2);
				JPanel toolbar = (JPanel)((java.awt.BorderLayout)left.getLayout()).getLayoutComponent(java.awt.BorderLayout.NORTH);
				((JToggleButton)toolbar.getComponent(2)).doClick();
				host.validate();
				JPanel right = (JPanel)view.getComponent(1);
				JPanel details = field(view, "mDetailsPanel", JPanel.class);
				JComponent leftHandle = (JComponent)((java.awt.BorderLayout)left.getLayout()).getLayoutComponent(java.awt.BorderLayout.EAST);
				JComponent handle = (JComponent)((java.awt.BorderLayout)details.getLayout()).getLayoutComponent(java.awt.BorderLayout.WEST);
				dragHandle(leftHandle, 100);
				host.validate();
				check(left.getWidth() == 320, "validated filter pane reflects the resized width");
				dragHandle(leftHandle, -40);
				host.validate();
				check(left.getWidth() == 280, "filter pane can be resized repeatedly");
				int originalWidth = right.getPreferredSize().width;
				dragHandle(handle, -80);
				check(right.getPreferredSize().width == originalWidth + 80, "resizing invalidates the enclosing pane's preferred size");
				host.validate();
				check(details.getWidth() == 360, "validated details pane reflects the resized width");
				dragHandle(handle, 40);
				host.validate();
				check(details.getWidth() == 320, "details pane can be resized repeatedly");
			}
			finally
			{
				host.removeNotify();
			}
		});
	}


	private static void layoutPanes(LogView aView, JPanel aLeft, JPanel aDetails)
	{
		aView.doLayout();
		aLeft.doLayout();
		((JPanel)aView.getComponent(0)).doLayout();
		((JPanel)aView.getComponent(1)).doLayout();
		aDetails.doLayout();
	}


	private static void testScrollbarLayout() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			LogView view = new LogView();
			view.setSize(1100, 500);
			JPanel left = (JPanel)view.getComponent(2);
			JPanel toolbar = (JPanel)((java.awt.BorderLayout)left.getLayout()).getLayoutComponent(java.awt.BorderLayout.NORTH);
			JToggleButton frequency = (JToggleButton)toolbar.getComponent(1);
			JToggleButton details = (JToggleButton)toolbar.getComponent(2);
			for (int i = 0; i < 4; i++)
			{
				view.doLayout();
				((JPanel)view.getComponent(0)).doLayout();
				((JPanel)view.getComponent(1)).doLayout();
				JPanel log = logPanel(view);
				JScrollBar scroll = scrollBar(view);
				java.awt.Point logPosition = SwingUtilities.convertPoint(log, 0, 0, view);
				java.awt.Point scrollPosition = SwingUtilities.convertPoint(scroll, 0, 0, view);
				check(scrollPosition.y == logPosition.y && scroll.getHeight() == log.getHeight(), "scrollbar matches the log height");
				check(scrollPosition.x == logPosition.x + log.getWidth(), "scrollbar is adjacent to the log");
				if (i == 0 || i == 2)
				{
					frequency.doClick();
				}
				else
				{
					details.doClick();
					view.setSize(1000, 400);
				}
			}
		});
	}


	private static void dragHandle(JComponent aHandle, int aDelta)
	{
		long now = System.currentTimeMillis();
		aHandle.dispatchEvent(new MouseEvent(aHandle, MouseEvent.MOUSE_PRESSED, now, InputEvent.BUTTON1_DOWN_MASK, 3, 10, 3, 10, 1, false, MouseEvent.BUTTON1));
		aHandle.dispatchEvent(new MouseEvent(aHandle, MouseEvent.MOUSE_DRAGGED, now, InputEvent.BUTTON1_DOWN_MASK, 3 + aDelta, 10, 3 + aDelta, 10, 0, false, MouseEvent.NOBUTTON));
		aHandle.dispatchEvent(new MouseEvent(aHandle, MouseEvent.MOUSE_RELEASED, now, 0, 3 + aDelta, 10, 3 + aDelta, 10, 1, false, MouseEvent.BUTTON1));
	}


	private static void testPaneButtonsAndFrequencyGraph() throws Exception
	{
		LogView[] views = new LogView[1];
		long time = System.currentTimeMillis() - 5000;
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(10);
			views[0].setSize(1200, 500);
			field(views[0], "mTextFilter", JTextField.class).setText("no match");
			for (int i = 0; i < 25; i++)
			{
				views[0].add(new LogRow(time, i % 2 + 1, 0, "tag", "message"));
			}
			for (int i = 0; i < 5; i++)
			{
				views[0].add(new LogRow(time - 70_000, 1, 0, "tag", "message"));
			}
		});
		LogView view = views[0];
		SwingUtilities.invokeAndWait(() ->
		{
			checkVisible(view);
			check(field(view, "mRows", List.class).size() <= 10, "log rows are retained separately");
			LogView.FrequencyHistory history = field(view, "mFrequencyHistory", LogView.FrequencyHistory.class);
			check(total(history.counts(System.currentTimeMillis())) == 30, "frequency includes filtered and evicted rows");

			JPanel leftPane = (JPanel)view.getComponent(2);
			JPanel toolbar = (JPanel)((java.awt.BorderLayout)leftPane.getLayout()).getLayoutComponent(java.awt.BorderLayout.NORTH);
			JPanel content = (JPanel)((java.awt.BorderLayout)leftPane.getLayout()).getLayoutComponent(java.awt.BorderLayout.CENTER);
			JToggleButton left = (JToggleButton)toolbar.getComponent(0);
			JToggleButton frequency = (JToggleButton)toolbar.getComponent(1);
			JToggleButton details = (JToggleButton)toolbar.getComponent(2);
			JButton options = (JButton)toolbar.getComponent(3);
			checkIcon(left, 0);
			checkIcon(frequency, 2);
			checkIcon(details, 1);
			checkIcon(options, 3);
			view.doLayout();
			int expandedWidth = leftPane.getWidth();
			left.doClick();
			view.doLayout();
			leftPane.doLayout();
			toolbar.doLayout();
			check(!content.isVisible() && toolbar.isVisible() && leftPane.getWidth() < expandedWidth, "left pane collapses to buttons");
			check(left.getX() == frequency.getX() && frequency.getX() == details.getX() && details.getX() == options.getX() &&
				left.getY() < frequency.getY() && frequency.getY() < details.getY() && details.getY() < options.getY(), "collapsed toolbar buttons are vertical");
			check(field(view, "mTextFilter", JTextField.class).getText().equals("no match"), "collapse preserves filters");
			details.doClick();
			check(field(view, "mDetailsPanel", JPanel.class).isVisible(), "details button works while collapsed");
			frequency.doClick();
			JPanel graph = field(view, "mFrequencyPanel", JPanel.class);
			view.doLayout();
			((JPanel)view.getComponent(0)).doLayout();
			check(graph.isVisible() && graph.getHeight() == 180 && graph.getY() < logPanel(view).getY(), "frequency graph opens above the log");
			graph.setSize(1000, 200);
			BufferedImage image = paintGraph(graph);
			check(image.getRGB(34, 8) == graph.getBackground().getRGB(), "frequency legend is absent");
			int labelTop = graph.getHeight() - graph.getFontMetrics(graph.getFont()).getHeight() - 3;
			for (int tick = 1; tick < 4; tick++)
			{
				int center = 32 + tick * 960 / 4;
				boolean hasLabel = false;
				for (int x = center - 25; x <= center + 25; x++)
				{
					for (int y = labelTop; y < graph.getHeight(); y++)
					{
						hasLabel |= image.getRGB(x, y) != graph.getBackground().getRGB();
					}
				}
				check(hasLabel, "frequency axis has intermediate time labels");
			}
			int recentX = graphBarX(view, time, System.currentTimeMillis());
			int olderX = graphBarX(view, time - 70_000, System.currentTimeMillis());
			int verboseColor = color(view, 1);
			int infoColor = color(view, 2);
			boolean verbose = false;
			boolean info = false;
			int recentHeight = 0;
			int olderHeight = 0;
			for (int y = 8; y < 190; y++)
			{
				int rgb = image.getRGB(recentX, y) & 0xFFFFFF;
				verbose |= rgb == verboseColor;
				info |= rgb == infoColor;
				if (rgb == verboseColor || rgb == infoColor)
				{
					recentHeight++;
				}
				if ((image.getRGB(olderX, y) & 0xFFFFFF) == verboseColor)
				{
					olderHeight++;
				}
			}
			check(verbose && info, "frequency bar stacks severity colors");
			check(Math.abs(olderHeight * 5 - recentHeight) <= 5, "bar height is proportional to the log count");

			JList<?> severity = field(view, "mSeverityFilter", JList.class);
			selectFilter(severity, "VERBOSE", false);
			image = paintGraph(graph);
			check(countGraphColor(image, recentX, verboseColor) > 0 && countGraphColor(image, recentX, infoColor) == 0, "graph shows only selected severity");
			check(countGraphColor(image, olderX, verboseColor) > olderHeight, "graph rescales using selected counts");
			selectFilter(severity, "INFO", true);
			image = paintGraph(graph);
			check(countGraphColor(image, recentX, verboseColor) > 0 && countGraphColor(image, recentX, infoColor) > 0, "graph stacks multiple selected severities");
			selectFilter(severity, "FATAL", false);
			image = paintGraph(graph);
			check(countGraphColor(image, recentX, verboseColor) == 0 && countGraphColor(image, recentX, infoColor) == 0, "selection with no events produces an empty graph");
			selectFilter(severity, "FATAL", true);
			image = paintGraph(graph);
			check(countGraphColor(image, recentX, verboseColor) > 0 && countGraphColor(image, recentX, infoColor) > 0, "no severity selection shows all severities");
			frequency.doClick();
			check(!graph.isVisible(), "frequency graph closes");
			left.doClick();
			view.doLayout();
			leftPane.doLayout();
			toolbar.doLayout();
			check(content.isVisible() && field(view, "mTextFilter", JTextField.class).getText().equals("no match"), "left pane reopens with its state");
			check(left.getY() == frequency.getY() && frequency.getY() == details.getY() && details.getY() == options.getY() &&
				left.getX() < frequency.getX() && frequency.getX() < details.getX() && details.getX() < options.getX(), "expanded toolbar buttons are horizontal");
		});
	}


	private static int graphBarX(LogView aView, long aTime, long aNow)
	{
		long firstMinute = Math.floorDiv(aNow, 60_000L) - aView.mFrequencyMinutes + 1;
		int index = (int)(Math.floorDiv(aTime, 60_000L) - firstMinute);
		int x1 = 32 + index * 960 / aView.mFrequencyMinutes;
		int x2 = 32 + (index + 1) * 960 / aView.mFrequencyMinutes;
		return x1 + (Math.max(1, x2 - x1 - 1) - 1) / 2;
	}


	private static void testFrequencyScaleStability() throws Exception
	{
		LogView[] views = new LogView[1];
		long recent = System.currentTimeMillis() - 5000;
		long older = recent - 70_000;
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(10);
			for (int i = 0; i < 25; i++)
			{
				views[0].add(new LogRow(recent, 1, 0, "tag", "recent"));
			}
			for (int i = 0; i < 5; i++)
			{
				views[0].add(new LogRow(older, 1, 0, "tag", "older"));
			}
		});
		LogView view = views[0];
		int[] before = new int[1];
		SwingUtilities.invokeAndWait(() ->
		{
			JPanel graph = field(view, "mFrequencyPanel", JPanel.class);
			graph.setVisible(true);
			graph.setSize(1000, 200);
			BufferedImage image = paintGraph(graph);
			before[0] = countGraphColor(image, graphBarX(view, older, System.currentTimeMillis()), color(view, 1));
			check(before[0] > 0, "older bar is visible");
			view.add(new LogRow(recent, 1, 0, "tag", "recent"));
		});
		SwingUtilities.invokeAndWait(() ->
		{
			JPanel graph = field(view, "mFrequencyPanel", JPanel.class);
			BufferedImage image = paintGraph(graph);
			int after = countGraphColor(image, graphBarX(view, older, System.currentTimeMillis()), color(view, 1));
			check(after == before[0], "minor peak changes do not rescale unchanged bars");
		});
	}


	private static BufferedImage paintGraph(JPanel aGraph)
	{
		BufferedImage image = new BufferedImage(1000, 200, BufferedImage.TYPE_INT_RGB);
		Graphics graphics = image.getGraphics();
		try
		{
			aGraph.paint(graphics);
		}
		finally
		{
			graphics.dispose();
		}
		return image;
	}


	private static int countGraphColor(BufferedImage aImage, int aX, int aColor)
	{
		int count = 0;
		for (int y = 8; y < 190; y++)
		{
			if ((aImage.getRGB(aX, y) & 0xFFFFFF) == aColor)
			{
				count++;
			}
		}
		return count;
	}


	private static void checkIcon(javax.swing.AbstractButton aButton, int aIndex)
	{
		check((aButton.getText() == null || aButton.getText().isEmpty()) && aButton.getIcon() instanceof ImageIcon, "pane control is icon-only");
		ImageIcon icon = (ImageIcon)aButton.getIcon();
		check(icon.getImageLoadStatus() == MediaTracker.COMPLETE && icon.getIconWidth() == 16 && icon.getIconHeight() == 16, "pane icon is 16x16");
		try
		{
			BufferedImage sprite = ImageIO.read(LogView.class.getResource("icons.png"));
			BufferedImage expected = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
			BufferedImage actual = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
			Graphics expectedGraphics = expected.getGraphics();
			Graphics actualGraphics = actual.getGraphics();
			try
			{
				expectedGraphics.drawImage(sprite, 0, 0, 16, 16, aIndex * 16, 0, (aIndex + 1) * 16, 16, null);
				icon.paintIcon(aButton, actualGraphics, 0, 0);
			}
			finally
			{
				expectedGraphics.dispose();
				actualGraphics.dispose();
			}
			for (int y = 0; y < 16; y++)
			{
				for (int x = 0; x < 16; x++)
				{
					check(actual.getRGB(x, y) == expected.getRGB(x, y), "pane icon matches sprite position " + aIndex);
				}
			}
		}
		catch (IOException e)
		{
			throw new AssertionError(e);
		}
	}


	private static void testResizeKeepsFollowState() throws Exception
	{
		LogView[] views = new LogView[1];
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(100);
			resize(views[0], 170);
			for (int i = 0; i < 50; i++)
			{
				views[0].add(row(i));
			}
		});
		LogView view = views[0];
		SwingUtilities.invokeAndWait(() ->
		{
			check(scrollBar(view).getValue() == 40, "initial view follows bottom");
			resize(view, 85);
			check(scrollBar(view).getValue() == 45, "opening a top pane preserves bottom following");
			scrollBar(view).setValue(20);
			resize(view, 170);
			check(scrollBar(view).getValue() == 20, "resizing preserves a manually scrolled view");
		});
	}


	private static void testDepthFilter() throws Exception
	{
		LogView[] views = new LogView[1];
		long time = System.currentTimeMillis() - 5000;
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(20);
			views[0].setSize(1000, 600);
			resize(views[0], 170);
			views[0].add(new LogRow(time, 2, 0, "Alpha", "alpha zero"));
			views[0].add(new LogRow(time, 4, 1, "Alpha", "alpha one"));
			views[0].add(new LogRow(time, 4, 2, "Alpha", "alpha two"));
			views[0].add(new LogRow(time, 4, 3, "Beta", "beta three"));
			views[0].add(new LogRow(time, 3, 127, "Alpha", "alpha deep"));
		});
		LogView view = views[0];
		Clipboard clipboard = new Clipboard("depth test");
		SwingUtilities.invokeAndWait(() ->
		{
			JSpinner depth = field(view, "mMaxDepthSpinner", JSpinner.class);
			check(depth.getValue().equals(0) && depth.getPreviousValue() == null, "default zero shows all depths");
			checkVisible(view, 0L, 1L, 2L, 3L, 4L);
			view.doLayout();
			JPanel pane = (JPanel)view.getComponent(2);
			pane.doLayout();
			JPanel content = (JPanel)((java.awt.BorderLayout)pane.getLayout()).getLayoutComponent(java.awt.BorderLayout.CENTER);
			content.doLayout();
			JPanel depthPanel = (JPanel)depth.getParent();
			check(((java.awt.BorderLayout)content.getLayout()).getLayoutComponent(java.awt.BorderLayout.SOUTH) == depthPanel &&
				depthPanel.getY() + depthPanel.getHeight() == content.getHeight(), "depth spinner is at the bottom of the filter pane");
			click(logPanel(view), 3, 0);
			depth.setValue(1);
			checkVisible(view, 0L, 1L);
			check(field(view, "mDetailTag", JTextField.class).getText().equals("Beta"), "depth filtering retains hidden selection details");
			view.copySelection(clipboard);
			selectFilter(field(view, "mSeverityFilter", JList.class), "ERROR", false);
			checkVisible(view, 1L);
			depth.setValue(2);
			checkVisible(view, 1L, 2L);
			selectFilter(field(view, "mTagFilter", JList.class), "Beta", false);
			checkVisible(view);
			depth.setValue(3);
			checkVisible(view, 3L);
			JTextField text = field(view, "mTextFilter", JTextField.class);
			text.setText("zero");
			checkVisible(view);
			text.setText("");
			depth.setValue(0);
			checkVisible(view, 3L);
			selectFilter(field(view, "mTagFilter", JList.class), "Beta", true);
			selectFilter(field(view, "mSeverityFilter", JList.class), "ERROR", true);
			depth.setValue(127);
			check(depth.getNextValue() == null, "depth spinner respects LogRow's maximum depth");
			checkVisible(view, 0L, 1L, 2L, 3L, 4L);
			depth.setValue(1);
			JPanel toolbar = (JPanel)((java.awt.BorderLayout)pane.getLayout()).getLayoutComponent(java.awt.BorderLayout.NORTH);
			((JToggleButton)toolbar.getComponent(0)).doClick();
			check(!content.isVisible() && depth.getValue().equals(1), "collapsing retains the depth setting");
			view.add(new LogRow(time, 4, 2, "Alpha", "hidden"));
			view.add(new LogRow(time, 4, 1, "Alpha", "visible"));
		});
		String formatted = new SimpleDateFormat("HH:mm:ss").format(time);
		check(clipboard.getData(DataFlavor.stringFlavor).equals("3\t" + formatted + "\tERROR\tBeta\t            beta three"),
			"copy retains a depth-filtered selection");
		SwingUtilities.invokeAndWait(() ->
		{
			checkVisible(view, 0L, 1L, 6L);
			LogView.FrequencyHistory history = field(view, "mFrequencyHistory", LogView.FrequencyHistory.class);
			check(total(history.counts(System.currentTimeMillis())) == 7, "depth filtering does not affect the frequency graph");
			field(view, "mMaxDepthSpinner", JSpinner.class).setValue(0);
			checkVisible(view, 0L, 1L, 2L, 3L, 4L, 5L, 6L);
		});
	}


	private static void testTimestampOptions() throws Exception
	{
		LogView[] views = new LogView[1];
		long timestamp = 1_700_000_123_456L;
		SwingUtilities.invokeAndWait(() ->
		{
			views[0] = new LogView().setMaxLines(10);
			views[0].mDateFormat.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
			resize(views[0], 170);
			views[0].add(new LogRow(timestamp, 4, 0, "tag", "message"));
		});
		LogView view = views[0];
		Clipboard clipboard = new Clipboard("timestamp test");
		SwingUtilities.invokeAndWait(() ->
		{
			click(logPanel(view), 0, 0);
			JPanel leftPane = (JPanel)view.getComponent(2);
			JPanel toolbar = (JPanel)((java.awt.BorderLayout)leftPane.getLayout()).getLayoutComponent(java.awt.BorderLayout.NORTH);
			JButton button = (JButton)toolbar.getComponent(3);
			checkIcon(button, 3);
			JPopupMenu menu = button.getComponentPopupMenu();
			check(menu != null && menu.getComponentCount() == 2, "options button has a dropdown menu");
			JCheckBoxMenuItem date = (JCheckBoxMenuItem)menu.getComponent(0);
			JCheckBoxMenuItem milliseconds = (JCheckBoxMenuItem)menu.getComponent(1);
			check(date.getText().equals("Show date") && milliseconds.getText().equals("Show milliseconds") &&
				!date.isSelected() && !milliseconds.isSelected(), "options preserve the existing default format");
			checkTimestamp(view, clipboard, timestamp, "HH:mm:ss");
			milliseconds.doClick();
			checkTimestamp(view, clipboard, timestamp, "HH:mm:ss.SSS");
			date.doClick();
			checkTimestamp(view, clipboard, timestamp, "yyyy-MM-dd HH:mm:ss.SSS");
			milliseconds.doClick();
			checkTimestamp(view, clipboard, timestamp, "yyyy-MM-dd HH:mm:ss");

			JPanel panel = logPanel(view);
			view.setForeground(Color.BLUE);
			BufferedImage image = new BufferedImage(800, 170, BufferedImage.TYPE_INT_RGB);
			Graphics g = image.getGraphics();
			try
			{
				panel.paint(g);
			}
			finally
			{
				g.dispose();
			}
			String formatted = timestamp(timestamp, "yyyy-MM-dd HH:mm:ss");
			int timeEnd = 14 + panel.getFontMetrics(panel.getFont()).stringWidth(formatted);
			check(!hasBlueText(image, 0, timeEnd + 2, timeEnd + 7) && hasBlueText(image, 0, timeEnd + 8, timeEnd + 100),
				"date text does not overlap the severity column");

			date.doClick();
			checkTimestamp(view, clipboard, timestamp, "HH:mm:ss");
			date.doClick();
			for (int i = 1; i <= 10; i++)
			{
				view.add(row(i));
			}
		});
		SwingUtilities.invokeAndWait(() ->
		{
			JPanel pane = (JPanel)view.getComponent(2);
			JPanel toolbar = (JPanel)((java.awt.BorderLayout)pane.getLayout()).getLayoutComponent(java.awt.BorderLayout.NORTH);
			JPopupMenu menu = ((JButton)toolbar.getComponent(3)).getComponentPopupMenu();
			((JCheckBoxMenuItem)menu.getComponent(1)).doClick();
			check(field(view, "mDetailTime", JTextField.class).getText().equals(timestamp(timestamp, "yyyy-MM-dd HH:mm:ss.SSS")),
				"timestamp options update details after row eviction");
		});
	}


	private static void checkTimestamp(LogView aView, Clipboard aClipboard, long aTimestamp, String aPattern)
	{
		String expected = timestamp(aTimestamp, aPattern);
		check(field(aView, "mDetailTime", JTextField.class).getText().equals(expected), "details use selected timestamp format");
		aView.copySelection(aClipboard);
		try
		{
			check(aClipboard.getData(DataFlavor.stringFlavor).equals("0\t" + expected + "\tERROR\ttag\tmessage"), "clipboard uses selected timestamp format");
		}
		catch (Exception e)
		{
			throw new AssertionError(e);
		}
	}


	private static String timestamp(long aTimestamp, String aPattern)
	{
		SimpleDateFormat format = new SimpleDateFormat(aPattern);
		format.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
		return format.format(aTimestamp);
	}


	private static int color(LogView aView, int aSeverity)
	{
		return aView.mSeverityColors[aSeverity].getRGB() & 0xFFFFFF;
	}


	private static long total(long[][] aCounts)
	{
		long total = 0;
		for (long[] bucket : aCounts)
		{
			for (long value : bucket)
			{
				total += value;
			}
		}
		return total;
	}


	private static List<?> listValues(JList<?> aList)
	{
		java.util.ArrayList<Object> values = new java.util.ArrayList<>();
		for (int i = 0; i < aList.getModel().getSize(); i++)
		{
			values.add(aList.getModel().getElementAt(i));
		}
		return values;
	}


	private static boolean isChecked(JList<?> aList, int aIndex)
	{
		@SuppressWarnings("unchecked")
		JList<String> list = (JList<String>)aList;
		return ((JCheckBox)list.getCellRenderer().getListCellRendererComponent(list, list.getModel().getElementAt(aIndex), aIndex, false, false)).isSelected();
	}


	private static void selectFilter(JList<?> aList, String aValue, boolean aCheckbox)
	{
		int index = listValues(aList).indexOf(aValue);
		check(index >= 0, "filter value exists: " + aValue);
		aList.setSize(220, Math.max(100, aList.getPreferredSize().height));
		java.awt.Rectangle bounds = aList.getCellBounds(index, index);
		check(bounds != null, "filter cell exists");
		int x = bounds.x + (aCheckbox ? 4 : 40);
		MouseEvent event = new MouseEvent(aList, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0, x, bounds.y + bounds.height / 2, 1, false, MouseEvent.BUTTON1);
		if (GraphicsEnvironment.isHeadless())
		{
			for (MouseListener listener : aList.getMouseListeners())
			{
				if (listener.getClass().getEnclosingClass() == aList.getClass())
				{
					listener.mousePressed(event);
				}
			}
		}
		else
		{
			aList.dispatchEvent(event);
		}
	}


	private static void checkVisible(LogView aView, Long... aRows)
	{
		check(field(aView, "mVisibleRows", List.class).equals(Arrays.asList(aRows)), "unexpected filtered rows");
	}


	private static <T> T field(LogView aView, String aName, Class<T> aType)
	{
		try
		{
			Field field = LogView.class.getDeclaredField(aName);
			field.setAccessible(true);
			return aType.cast(field.get(aView));
		}
		catch (ReflectiveOperationException e)
		{
			throw new AssertionError(e);
		}
	}


	private static JScrollBar scrollBar(LogView aView)
	{
		return field(aView, "mScrollBar", JScrollBar.class);
	}


	private static JPanel logPanel(LogView aView)
	{
		return (JPanel)((JPanel)aView.getComponent(0)).getComponent(0);
	}


	private static void click(JPanel aPanel, int aRow, int aModifiers)
	{
		aPanel.dispatchEvent(new MouseEvent(aPanel, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), aModifiers, 10, aRow * 17 + 3, 1, false, MouseEvent.BUTTON1));
	}


	private static void resize(LogView aView, int aHeight)
	{
		JPanel panel = logPanel(aView);
		panel.setSize(800, aHeight);
		panel.dispatchEvent(new ComponentEvent(panel, ComponentEvent.COMPONENT_RESIZED));
	}


	private static void expectFailure(Class<? extends RuntimeException> aType, Runnable aAction)
	{
		try
		{
			aAction.run();
		}
		catch (RuntimeException e)
		{
			check(aType.isInstance(e), "unexpected exception: " + e);
			return;
		}
		throw new AssertionError("Expected " + aType.getSimpleName());
	}


	private static void check(boolean aCondition, String aMessage)
	{
		if (!aCondition)
		{
			throw new AssertionError(aMessage);
		}
	}
}
