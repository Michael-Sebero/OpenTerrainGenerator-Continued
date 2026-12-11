package com.pg85.otg.forge.gui.settings;

import java.util.function.Supplier;

import org.lwjgl.input.Keyboard;

import net.minecraft.client.gui.GuiButton;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** A setting picked from a list on its own screen: the box shows the choice and opens the list. */
@SideOnly(Side.CLIENT)
public class PickerRow extends SettingRow<String>
{
	private final GuiButton button = new GuiButton(0, 0, 0, 100, 20, "");
	private final Runnable open;

	public PickerRow(String label, String description, Supplier<String> getter, java.util.function.Consumer<String> setter, Runnable open)
	{
		super(label, description, getter, setter);
		this.open = open;
	}

	@Override
	void drawControl(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, boolean focused, float partialTicks)
	{
		this.button.x = x;
		this.button.y = y;
		this.button.width = width;
		this.button.enabled = isEnabled();
		String text = format(value());
		int room = width - 16 - panel.mc.fontRenderer.getStringWidth(" ...");
		if (panel.mc.fontRenderer.getStringWidth(text) > room)
		{
			text = panel.mc.fontRenderer.trimStringToWidth(text, room - panel.mc.fontRenderer.getStringWidth("..")) + "..";
		}
		this.button.displayString = isEnabled() ? text + " ..." : text;
		this.button.drawButton(panel.mc, mouseX, mouseY, partialTicks);
	}

	@Override
	boolean controlClicked(SettingsPanel panel, int x, int y, int mouseX, int mouseY, int button)
	{
		this.button.playPressSound(panel.mc.getSoundHandler());
		panel.commit();
		this.open.run();
		return true;
	}

	@Override
	public boolean keyTyped(SettingsPanel panel, char typedChar, int keyCode)
	{
		if (isEnabled() && (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER || keyCode == Keyboard.KEY_SPACE))
		{
			this.button.playPressSound(panel.mc.getSoundHandler());
			this.open.run();
			return true;
		}
		return false;
	}
}
