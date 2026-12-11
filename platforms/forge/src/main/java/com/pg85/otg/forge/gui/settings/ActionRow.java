package com.pg85.otg.forge.gui.settings;

import java.util.List;

import org.lwjgl.input.Keyboard;

import net.minecraft.client.gui.GuiButton;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** A button that does something, such as teleporting to the dimension. */
@SideOnly(Side.CLIENT)
public class ActionRow extends Row
{
	private final GuiButton button;
	private final Runnable action;
	private final String description;

	public ActionRow(String label, String description, Runnable action)
	{
		this.button = new GuiButton(0, 0, 0, 150, 20, label);
		this.action = action;
		this.description = description;
	}

	@Override
	public boolean focusable()
	{
		return true;
	}

	@Override
	public void draw(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, boolean focused, float partialTicks)
	{
		this.button.x = x;
		this.button.y = y;
		this.button.width = Math.min(200, width);
		this.button.drawButton(panel.mc, mouseX, mouseY, partialTicks);
	}

	@Override
	public boolean mouseClicked(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, int button)
	{
		if (button == 0 && this.button.mousePressed(panel.mc, mouseX, mouseY))
		{
			this.button.playPressSound(panel.mc.getSoundHandler());
			this.action.run();
			return true;
		}
		return false;
	}

	@Override
	public boolean keyTyped(SettingsPanel panel, char typedChar, int keyCode)
	{
		if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER || keyCode == Keyboard.KEY_SPACE)
		{
			this.button.playPressSound(panel.mc.getSoundHandler());
			this.action.run();
			return true;
		}
		return false;
	}

	@Override
	public List<String> tooltip(SettingsPanel panel, int relativeX, int width)
	{
		return this.description == null ? null : SettingRow.wrap(panel, this.button.displayString, this.description, null, null);
	}
}
