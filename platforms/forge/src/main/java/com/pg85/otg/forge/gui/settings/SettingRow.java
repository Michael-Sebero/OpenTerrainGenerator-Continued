package com.pg85.otg.forge.gui.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A setting: its label on the left, its control on the right, and a Reset
 * button between them while the value differs from the default.
 */
@SideOnly(Side.CLIENT)
public abstract class SettingRow<T> extends Row
{
	private static final int RESET_WIDTH = 38;
	private static final int GAP = 4;

	final String label;
	final String description;
	final Supplier<T> getter;
	final Consumer<T> setter;
	private Supplier<T> defaultValue;
	private BooleanSupplier enabled = () -> true;
	private Supplier<String> disabledReason = () -> null;
	private Function<T, String> formatter = value -> value == null ? "" : String.valueOf(value);
	private final GuiButton resetButton = new GuiButton(0, 0, 0, RESET_WIDTH, 20, "Reset");

	SettingRow(String label, String description, Supplier<T> getter, Consumer<T> setter)
	{
		this.label = label;
		this.description = description;
		this.getter = getter;
		this.setter = setter;
	}

	/** The value Reset goes back to; without one there is no Reset button. */
	@SuppressWarnings("unchecked")
	public <R extends SettingRow<T>> R withDefault(Supplier<T> defaultValue)
	{
		this.defaultValue = defaultValue;
		return (R) this;
	}

	/** When the setting can be changed, and if not, why (shown in its tooltip). */
	@SuppressWarnings("unchecked")
	public <R extends SettingRow<T>> R enabledWhen(BooleanSupplier enabled, Supplier<String> reason)
	{
		this.enabled = enabled;
		this.disabledReason = reason;
		return (R) this;
	}

	@SuppressWarnings("unchecked")
	public <R extends SettingRow<T>> R formattedAs(Function<T, String> formatter)
	{
		this.formatter = formatter;
		return (R) this;
	}

	public boolean isEnabled()
	{
		return this.enabled.getAsBoolean();
	}

	T value()
	{
		return this.getter.get();
	}

	String format(T value)
	{
		return this.formatter.apply(value);
	}

	void set(T value)
	{
		this.setter.accept(value);
	}

	private boolean canReset()
	{
		if (this.defaultValue == null || !isEnabled())
		{
			return false;
		}
		T fallback = this.defaultValue.get();
		return fallback != null && !Objects.equals(fallback, value());
	}

	@Override
	public boolean focusable()
	{
		return true;
	}

	int controlX(SettingsPanel panel, int x, int width)
	{
		return x + width - RESET_WIDTH - GAP - panel.controlWidth();
	}

	@Override
	public void draw(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, boolean focused, float partialTicks)
	{
		int controlX = controlX(panel, x, width);
		int labelWidth = controlX - x - GAP;
		String text = this.label;
		if (panel.mc.fontRenderer.getStringWidth(text) > labelWidth)
		{
			text = panel.mc.fontRenderer.trimStringToWidth(text, labelWidth - panel.mc.fontRenderer.getStringWidth("...")) + "...";
		}
		panel.mc.fontRenderer.drawStringWithShadow(text, x, y + 6, isEnabled() ? 0xFFFFFFFF : 0xFFA0A0A0);
		drawControl(panel, controlX, y, panel.controlWidth(), mouseX, mouseY, focused, partialTicks);
		if (canReset())
		{
			this.resetButton.x = x + width - RESET_WIDTH;
			this.resetButton.y = y;
			this.resetButton.drawButton(panel.mc, mouseX, mouseY, partialTicks);
		}
	}

	abstract void drawControl(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, boolean focused, float partialTicks);

	@Override
	public boolean mouseClicked(SettingsPanel panel, int x, int y, int width, int mouseX, int mouseY, int button)
	{
		if (canReset() && button == 0 && this.resetButton.mousePressed(panel.mc, mouseX, mouseY))
		{
			this.resetButton.playPressSound(panel.mc.getSoundHandler());
			reset(panel);
			return true;
		}
		int controlX = controlX(panel, x, width);
		if (isEnabled() && mouseX >= controlX && mouseX < controlX + panel.controlWidth())
		{
			return controlClicked(panel, controlX, y, mouseX, mouseY, button);
		}
		return true;
	}

	void reset(SettingsPanel panel)
	{
		set(this.defaultValue.get());
	}

	abstract boolean controlClicked(SettingsPanel panel, int x, int y, int mouseX, int mouseY, int button);

	@Override
	public List<String> tooltip(SettingsPanel panel, int relativeX, int width)
	{
		T fallback = this.defaultValue != null ? this.defaultValue.get() : null;
		String reason = isEnabled() ? null : this.disabledReason.get();
		return wrap(panel, this.label, this.description, fallback != null ? "Default: " + format(fallback) : null, reason);
	}

	/** Tooltip lines: the title, the description wrapped, then the default and why it can't be changed, if given. */
	static List<String> wrap(SettingsPanel panel, String title, String description, String defaultLine, String disabledReason)
	{
		List<String> lines = new ArrayList<String>();
		lines.add(TextFormatting.YELLOW + title);
		if (description != null && !description.isEmpty())
		{
			for (String line : panel.mc.fontRenderer.listFormattedStringToWidth(description, 220))
			{
				lines.add(TextFormatting.WHITE + line);
			}
		}
		if (defaultLine != null)
		{
			lines.add(TextFormatting.GRAY + defaultLine);
		}
		if (disabledReason != null)
		{
			for (String line : panel.mc.fontRenderer.listFormattedStringToWidth("Locked: " + disabledReason, 220))
			{
				lines.add(TextFormatting.RED + line);
			}
		}
		return lines;
	}
}
