package com.pg85.otg.forge.gui.settings;

import java.util.List;

import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** One row of a {@link SettingsPanel}. */
@SideOnly(Side.CLIENT)
public abstract class Row extends net.minecraft.client.gui.Gui
{
	static final int HEIGHT = 22;

	public int height(SettingsPanel panel)
	{
		return HEIGHT;
	}

	/** True if the row can get keyboard focus. */
	public boolean focusable()
	{
		return false;
	}

	public abstract void draw(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, boolean focused, float partialTicks);

	public boolean mouseClicked(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, int button)
	{
		return false;
	}

	/** A key pressed while the row has focus; true if it was used. */
	public boolean keyTyped(SettingsPanel panel, char typedChar, int keyCode)
	{
		return false;
	}

	public void onFocus(SettingsPanel panel) { }

	public void onBlur(SettingsPanel panel) { }

	/** What to show when hovering the row (relativeX -1 for keyboard focus), or null. */
	public List<String> tooltip(SettingsPanel panel, int relativeX, int width)
	{
		return null;
	}
}
