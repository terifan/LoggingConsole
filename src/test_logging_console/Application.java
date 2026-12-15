package test_logging_console;

import java.util.Random;
import javax.swing.JFrame;
import javax.swing.UIManager;
import org.terifan.logging_console.LogRow;
import org.terifan.logging_console.LogView;


public class Application
{
	private static LogView mLogView;

	private JFrame mFrame;


	public Application()
	{
		try
		{
			UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());

			mLogView = new LogView(1000);

			mFrame = new JFrame();
			mFrame.add(mLogView);
			mFrame.setSize(1024, 768);
			mFrame.setLocationRelativeTo(null);
			mFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		}
		catch (Exception e)
		{
			e.printStackTrace(System.out);
		}
	}


	public void start()
	{
		mFrame.setVisible(true);
	}


	public static void main(String... args)
	{
		try
		{
			new Thread()
			{
				@Override
				public void run()
				{
					try
					{
						Application app = new Application();
						app.start();
					}
					catch (Throwable e)
					{
						e.printStackTrace(System.out);
					}
				}
			}.start();

			Thread.sleep(1000);

			Random rnd = new Random();
			String[] tags =
			{
				"org.terifan.efs.core.BlockDevice", "org.terifan.efs.core.FileStream", "org.terifan.efs.hashtable.HashTable"
			};

			for (int i = 0, depth = 0; i < 1000; i++)
			{
				String tag = tags[rnd.nextInt(tags.length)];
				mLogView.add(new LogRow(System.currentTimeMillis()-3600000+i*3600, Math.abs((~i) % 6), depth, tag, RandomSentenceGenerator.next()));
				depth = Math.min(Math.max(depth + rnd.nextInt(3) - 1, 0), 5);
			}

			new Thread()
			{
				{
					setDaemon(true);
				}


				@Override
				public void run()
				{
					try
					{
						for (int i = 0, depth = 0;; i++)
						{
							String tag = tags[rnd.nextInt(tags.length)];

							mLogView.add(new LogRow(System.currentTimeMillis(), Math.abs((~i) % 6), depth, tag, RandomSentenceGenerator.next()));

							depth = Math.min(Math.max(depth + rnd.nextInt(3) - 1, 0), 5);

							Thread.sleep(100);
						}
					}
					catch (Throwable e)
					{
						e.printStackTrace(System.out);
					}
				}
			}.start();
		}
		catch (Exception e)
		{
			e.printStackTrace(System.out);
		}
	}
}
