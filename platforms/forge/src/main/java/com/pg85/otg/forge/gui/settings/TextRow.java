package com.pg85.otg.forge.gui.settings;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import org.lwjgl.input.Keyboard;

import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A typed-in setting: text, a whole number or a decimal number. What is
 * typed is saved as soon as it is valid, so nothing is lost by clicking
 * elsewhere; numbers out of range are brought into range when the field
 * loses focus, and anything else invalid goes back to the last valid value.
 */
@SideOnly(Side.CLIENT)
public class TextRow<T> extends SettingRow<T>
{
	private final Function<String, T> parser;
	private final Function<T, T> clamp;
	private final String rule;
	private GuiTextField field;
	private boolean invalid;

	private TextRow(String label, String description, Supplier<T> getter, Consumer<T> setter, Function<String, T> parser, Function<T, T> clamp,
		String rule)
	{
		super(label, description, getter, setter);
		this.parser = parser;
		this.clamp = clamp;
		this.rule = rule;
	}

	public static TextRow<String> text(String label, String description, Supplier<String> getter, Consumer<String> setter)
	{
		return new TextRow<String>(label, description, getter, setter, text -> text, value -> value, null);
	}

	public static TextRow<Integer> integer(String label, String description, Supplier<Integer> getter, Consumer<Integer> setter, int min, int max)
	{
		TextRow<Integer> row = new TextRow<Integer>(label, description, getter, setter, text ->
		{
			try
			{
				return Integer.valueOf(text.trim());
			}
			catch (NumberFormatException e)
			{
				return null;
			}
		}, value -> Math.max(min, Math.min(max, value)), "A whole number from " + min + " to " + max + ".");
		return row;
	}

	public static TextRow<Double> decimal(String label, String description, Supplier<Double> getter, Consumer<Double> setter, double min, double max)
	{
		TextRow<Double> row = new TextRow<Double>(label, description, getter, setter, text ->
		{
			try
			{
				return Double.valueOf(text.trim());
			}
			catch (NumberFormatException e)
			{
				return null;
			}
		}, value -> Math.max(min, Math.min(max, value)), "A number from " + formatDecimal(min) + " to " + formatDecimal(max) + ".");
		row.formattedAs(TextRow::formatDecimal);
		return row;
	}

	/** A decimal without trailing zeros or exponents: 0.5, 2, 0.0001. */
	public static String formatDecimal(Double value)
	{
		return value == null ? "" : new BigDecimal(String.valueOf(value)).stripTrailingZeros().toPlainString();
	}

	private GuiTextField field(SettingsPanel panel)
	{
		if (this.field == null)
		{
			this.field = new GuiTextField(0, panel.mc.fontRenderer, 0, 0, 100, 20);
			this.field.setMaxStringLength(1024);
			this.field.setText(format(value()));
		}
		return this.field;
	}

	@Override
	void drawControl(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, boolean focused, float partialTicks)
	{
		GuiTextField field = field(panel);
		if (!field.isFocused())
		{
			String shown = format(value());
			if (!shown.equals(field.getText()))
			{
				field.setText(shown);
				field.setCursorPositionZero();
			}
		}
		// The text box draws a 1 pixel border outside its bounds.
		field.x = x + 1;
		field.y = y + 1;
		field.width = width - 2;
		field.height = 18;
		field.setEnabled(isEnabled());
		field.setTextColor(this.invalid ? 0xFF5555 : 0xE0E0E0);
		field.drawTextBox();
		if (this.invalid)
		{
			panel.mc.fontRenderer.drawStringWithShadow("!", x - 6, y + 6, 0xFFFF5555);
		}
	}

	@Override
	boolean controlClicked(SettingsPanel panel, int x, int y, int mouseX, int mouseY, int button)
	{
		GuiTextField field = field(panel);
		field.setFocused(true);
		field.mouseClicked(mouseX, mouseY, button);
		return true;
	}

	@Override
	public void onFocus(SettingsPanel panel)
	{
		if (isEnabled())
		{
			field(panel).setFocused(true);
			field(panel).setCursorPositionEnd();
		}
	}

	@Override
	public void onBlur(SettingsPanel panel)
	{
		GuiTextField field = field(panel);
		if (field.isFocused())
		{
			T parsed = this.parser.apply(field.getText());
			if (parsed != null)
			{
				T clamped = this.clamp.apply(parsed);
				if (!clamped.equals(value()))
				{
					set(clamped);
				}
			}
			this.invalid = false;
			field.setFocused(false);
			field.setText(format(value()));
			field.setCursorPositionZero();
		}
	}

	@Override
	void reset(SettingsPanel panel)
	{
		super.reset(panel);
		this.invalid = false;
		field(panel).setText(format(value()));
	}

	@Override
	public boolean keyTyped(SettingsPanel panel, char typedChar, int keyCode)
	{
		if (!isEnabled())
		{
			return false;
		}
		if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER)
		{
			panel.setFocus(null);
			return true;
		}
		if (keyCode == Keyboard.KEY_UP || keyCode == Keyboard.KEY_DOWN)
		{
			return false;
		}
		GuiTextField field = field(panel);
		field.setFocused(true);
		if (field.textboxKeyTyped(typedChar, keyCode))
		{
			T parsed = this.parser.apply(field.getText());
			this.invalid = parsed == null || !parsed.equals(this.clamp.apply(parsed));
			if (!this.invalid && !parsed.equals(value()))
			{
				set(parsed);
			}
		}
		// Everything typed goes to the field, so letters don't trigger the screen's shortcuts.
		return true;
	}

	void tick()
	{
		if (this.field != null)
		{
			this.field.updateCursorCounter();
		}
	}

	@Override
	public List<String> tooltip(SettingsPanel panel, int relativeX, int width)
	{
		List<String> lines = super.tooltip(panel, relativeX, width);
		if (this.rule != null)
		{
			lines.add(1, (this.invalid ? TextFormatting.RED : TextFormatting.AQUA) + this.rule);
		}
		return lines;
	}
}
