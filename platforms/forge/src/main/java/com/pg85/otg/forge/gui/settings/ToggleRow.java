package com.pg85.otg.forge.gui.settings;

import java.util.function.Consumer;
import java.util.function.Supplier;

import org.lwjgl.input.Keyboard;

import net.minecraft.client.gui.GuiButton;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** An on/off setting. */
@SideOnly(Side.CLIENT)
public class ToggleRow extends SettingRow<Boolean>
{
	private final GuiButton button = new GuiButton(0, 0, 0, 100, 20, "");

	public ToggleRow(String label, String description, Supplier<Boolean> getter, Consumer<Boolean> setter)
	{
		super(label, description, getter, setter);
		formattedAs(value -> value != null && value ? "On" : "Off");
	}

	@Override
	void drawControl(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, boolean focused, float partialTicks)
	{
		this.button.x = x;
		this.button.y = y;
		this.button.width = width;
		this.button.enabled = isEnabled();
		this.button.displayString = format(value());
		this.button.drawButton(panel.mc, mouseX, mouseY, partialTicks);
	}

	private void toggle(SettingsPanel panel)
	{
		this.button.playPressSound(panel.mc.getSoundHandler());
		Boolean value = value();
		set(value == null || !value);
	}

	@Override
	boolean controlClicked(SettingsPanel panel, int x, int y, int mouseX, int mouseY, int button)
	{
		toggle(panel);
		return true;
	}

	@Override
	public boolean keyTyped(SettingsPanel panel, char typedChar, int keyCode)
	{
		if (isEnabled() && (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER || keyCode == Keyboard.KEY_SPACE
			|| keyCode == Keyboard.KEY_LEFT || keyCode == Keyboard.KEY_RIGHT))
		{
			toggle(panel);
			return true;
		}
		return false;
	}
}
