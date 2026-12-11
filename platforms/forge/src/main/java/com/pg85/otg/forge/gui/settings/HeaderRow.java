package com.pg85.otg.forge.gui.settings;

import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** The heading of a group of settings. */
@SideOnly(Side.CLIENT)
public class HeaderRow extends Row
{
	private final String text;

	public HeaderRow(String text)
	{
		this.text = text;
	}

	@Override
	public int height(SettingsPanel panel)
	{
		return 20;
	}

	@Override
	public void draw(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, boolean focused, float partialTicks)
	{
		panel.mc.fontRenderer.drawStringWithShadow(TextFormatting.BOLD + this.text, x, y + 7, 0xFFFFAA00);
		drawRect(x, y + 17, x + width, y + 18, 0x60FFAA00);
	}
}
