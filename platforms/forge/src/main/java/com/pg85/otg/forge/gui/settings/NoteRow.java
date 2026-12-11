package com.pg85.otg.forge.gui.settings;

import java.util.List;
import java.util.function.Supplier;

import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** A few lines of explanation, wrapped to the panel's width. */
@SideOnly(Side.CLIENT)
public class NoteRow extends Row
{
	private final Supplier<String> text;
	private final int color;
	private List<String> lines;
	private String wrappedText;
	private int wrappedWidth = -1;

	public NoteRow(String text)
	{
		this(() -> text, 0xFFC8C8C8);
	}

	public NoteRow(String text, int color)
	{
		this(() -> text, color);
	}

	/** A note whose text is worked out each time it is drawn, such as a summary of other settings. */
	public NoteRow(Supplier<String> text, int color)
	{
		this.text = text;
		this.color = color;
	}

	private List<String> lines(SettingsPanel panel, int width)
	{
		String text = this.text.get();
		if (this.lines == null || this.wrappedWidth != width || !text.equals(this.wrappedText))
		{
			this.lines = panel.mc.fontRenderer.listFormattedStringToWidth(text, width);
			this.wrappedWidth = width;
			this.wrappedText = text;
		}
		return this.lines;
	}

	@Override
	public int height(SettingsPanel panel)
	{
		return lines(panel, panel.rowWidth()).size() * 10 + 6;
	}

	@Override
	public void draw(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, boolean focused, float partialTicks)
	{
		int lineY = y + 3;
		for (String line : lines(panel, width))
		{
			panel.mc.fontRenderer.drawStringWithShadow(line, x, lineY, this.color);
			lineY += 10;
		}
	}
}
