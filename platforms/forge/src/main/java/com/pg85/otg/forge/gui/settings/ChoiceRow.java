package com.pg85.otg.forge.gui.settings;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import org.lwjgl.input.Keyboard;

import net.minecraft.client.gui.GuiButton;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A setting with a few values to pick from: a click (or Right, Space or
 * Enter) goes to the next one, a right click (or Left) to the one before.
 */
@SideOnly(Side.CLIENT)
public class ChoiceRow<T> extends SettingRow<T>
{
	private final GuiButton button = new GuiButton(0, 0, 0, 100, 20, "");
	private final UnaryOperator<T> next;
	private final UnaryOperator<T> previous;

	/** Cycles through a fixed list of values. */
	public ChoiceRow(String label, String description, Supplier<T> getter, Consumer<T> setter, Supplier<List<T>> options)
	{
		this(label, description, getter, setter, value -> step(options.get(), value, 1), value -> step(options.get(), value, -1));
	}

	/** Cycles with the given functions, for values worked out as they go (free portal colours). */
	public ChoiceRow(String label, String description, Supplier<T> getter, Consumer<T> setter, UnaryOperator<T> next, UnaryOperator<T> previous)
	{
		super(label, description, getter, setter);
		this.next = next;
		this.previous = previous;
	}

	private static <T> T step(List<T> options, T value, int direction)
	{
		if (options.isEmpty())
		{
			return value;
		}
		int index = options.indexOf(value);
		index = index < 0 ? 0 : (index + direction + options.size()) % options.size();
		return options.get(index);
	}

	@Override
	void drawControl(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, boolean focused, float partialTicks)
	{
		this.button.x = x;
		this.button.y = y;
		this.button.width = width;
		this.button.enabled = isEnabled();
		String text = format(value());
		// Arrows show that the value can be stepped through.
		this.button.displayString = isEnabled() ? "< " + text + " >" : text;
		this.button.drawButton(panel.mc, mouseX, mouseY, partialTicks);
	}

	private void change(SettingsPanel panel, boolean forward)
	{
		this.button.playPressSound(panel.mc.getSoundHandler());
		set((forward ? this.next : this.previous).apply(value()));
	}

	@Override
	boolean controlClicked(SettingsPanel panel, int x, int y, int mouseX, int mouseY, int button)
	{
		change(panel, button != 1 && mouseX >= x + panel.controlWidth() / 3);
		return true;
	}

	@Override
	public boolean keyTyped(SettingsPanel panel, char typedChar, int keyCode)
	{
		if (!isEnabled())
		{
			return false;
		}
		if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER || keyCode == Keyboard.KEY_SPACE || keyCode == Keyboard.KEY_RIGHT)
		{
			change(panel, true);
			return true;
		}
		if (keyCode == Keyboard.KEY_LEFT)
		{
			change(panel, false);
			return true;
		}
		return false;
	}
}
