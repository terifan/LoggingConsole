# LoggingConsole

LoggingConsole is a Java Swing component for displaying and exploring log rows in a desktop application.

## Features

- Color-coded severity markers, indentation by depth, and bounded row retention.
- Filters for severity, tag, text, and maximum depth.
- A four-hour frequency graph with stacked severity bars.
- A details pane for the most recently selected row.
- Multi-row selection and clipboard copying.
- Configurable date and millisecond display.

[![LoggingConsole desktop window showing color-coded log rows, filter controls, a frequency graph, and a details pane](screenshot.jxl)]

## Build

The project requires JDK 17 or later and Apache Ant. It has no external runtime dependencies.

```sh
ant jar
```

Run the standalone test suite with `ant test`.

Add `dist/LoggingConsole.jar` to your application's classpath. If compiling the sources manually, include `src/org/terifan/logging_console/icons.png` in the same package as `LogView`.

## Usage

Create and manage the Swing component on the event dispatch thread:

```java
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import org.terifan.logging_console.LogRow;
import org.terifan.logging_console.LogView;

public class Example
{
    public static void main(String[] args)
    {
        SwingUtilities.invokeLater(() ->
        {
            LogView log = new LogView(10_000);

            JFrame frame = new JFrame("Log");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.add(log);
            frame.setSize(1000, 600);
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);

            log.add(new LogRow(System.currentTimeMillis(), 2, 0,
                "Application", "Application started"));
        });
    }
}
```

`LogRow` takes a timestamp in milliseconds since the Unix epoch, a severity index, a depth, a tag, and a message. The tag and message must not be null. Severity indices are:

| Index | Severity |
| --- | --- |
| 0 | DEBUG |
| 1 | VERBOSE |
| 2 | INFO |
| 3 | WARN |
| 4 | ERROR |
| 5 | SEVERE |
| 6 | FATAL |

Depth must be between 0 and 127. `LogView.add` may be called from multiple threads; it snapshots the row and queues the update on the event dispatch thread. Do not modify a row while it is being passed to `add`.

Changing the component's background or foreground updates the log and frequency graph colors.

The constructor's argument is the maximum number of retained rows. When the limit is reached, up to ten of the oldest rows are removed together.

## Controls

- Use the toolbar to collapse the filters, toggle the frequency graph and details pane, or change timestamp display options.
- Drag the vertical edges of the filter and details panes to resize them; their widths are retained when hidden and reopened.
- Text filtering is case-insensitive and searches severity, tag, and message. For severity and tag filters, click a name to select it exclusively, or use checkboxes to combine values. Clearing the last checked value selects all values.
- Set maximum depth to `0` to show all depths, or to a positive value to include rows up to that depth.
- Click rows to select them; use Ctrl-click to toggle rows and Shift-click to select a range. Press Ctrl+C to copy selected rows as tab-separated text.

The frequency graph counts received rows by their timestamps in 240 calendar-aligned one-minute intervals, including the current minute. It follows the severity filter but is independent of the other filters and row retention. The details pane retains its displayed row even if that row is removed from the log.

## License

This project is released under [The Unlicense](LICENSE).
