package org.terifan.logging_console;

import java.io.Serializable;


public class LogRow implements Serializable
{
	private final static long serialVersionUID = 1L;

	protected long mTime;
	protected byte mDepth;
	protected byte mSeverity;
	protected String mTag;
	protected String mMessage;


	public LogRow(long aTime, int aSeverity, int aDepth, String aTag, String aMessage)
	{
		mTime = aTime;
		mSeverity = (byte)aSeverity;
		mDepth = (byte)aDepth;
		mTag = aTag;
		mMessage = aMessage;
	}


	public byte getSeverity()
	{
		return mSeverity;
	}


	public byte getDepth()
	{
		return mDepth;
	}


	public long getTime()
	{
		return mTime;
	}


	public String getTag()
	{
		return mTag;
	}


	public String getMessage()
	{
		return mMessage;
	}
}
