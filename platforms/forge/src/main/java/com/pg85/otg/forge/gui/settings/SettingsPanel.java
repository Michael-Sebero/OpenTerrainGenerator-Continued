package com.pg85.otg.forge.gui.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A scrolling list of setting rows: a heading, a label and its control per
 * row. Works with the mouse (click, wheel, drag the scroll bar) and with the
 * keyboard alone: Tab and Shift+Tab move between controls, Space or Enter
 * uses the one with focus, Left and Right change a choice, and text is typed
 * into the field with focus. Hovering a row, or giving it focus, shows what
 * it does.
 */
@SideOnly(Side.CLIENT)
public class SettingsPanel extends Gui
{
	static final int PADDING = 6;
	private static final int SCROLLBAR_WIDTH = 6;
	private static final int WHEEL_STEP = 22;

	final Minecraft mc;
	private int left;
	private int top;
	private int width;
	private int height;

	private List<Row> rows = Collections.emptyList();
	private float scroll;
	private boolean draggingScrollbar;
	private int dragOffset;
	private Row focused;

	public SettingsPanel(Minecraft mc)
	{
		this.mc = mc;
	}

	public void setBounds(int left, int top, int width, int height)
	{
		this.left = left;
		this.top = top;
		this.width = width;
		this.height = height;
		clampScroll();
	}

	/** Replaces the rows, keeping the scroll position if asked to (when only values changed). */
	public void setRows(List<Row> rows, boolean keepScroll)
	{
		commit();
		this.rows = new ArrayList<Row>(rows);
		this.focused = null;
		if (!keepScroll)
		{
			this.scroll = 0;
		}
		clampScroll();
	}

	public float getScroll()
	{
		return this.scroll;
	}

	public void setScroll(float scroll)
	{
		this.scroll = scroll;
		clampScroll();
	}

	/** Saves what was typed in the field with focus. */
	public void commit()
	{
		if (this.focused != null)
		{
			this.focused.onBlur(this);
		}
	}

	public boolean hasTextFocus()
	{
		return this.focused instanceof TextRow;
	}

	// Layout

	int controlWidth()
	{
		return Math.max(80, Math.min(150, (rowWidth() * 9) / 20));
	}

	int rowWidth()
	{
		return this.width - PADDING * 2 - SCROLLBAR_WIDTH;
	}

	private int contentHeight()
	{
		int total = PADDING;
		for (Row row : this.rows)
		{
			total += row.height(this);
		}
		return total + PADDING;
	}

	private int maxScroll()
	{
		return Math.max(0, contentHeight() - this.height);
	}

	private void clampScroll()
	{
		this.scroll = Math.max(0, Math.min(this.scroll, maxScroll()));
	}

	private int rowTop(Row target)
	{
		int y = this.top + PADDING - (int) this.scroll;
		for (Row row : this.rows)
		{
			if (row == target)
			{
				return y;
			}
			y += row.height(this);
		}
		return y;
	}

	private boolean isInside(int mouseX, int mouseY)
	{
		return mouseX >= this.left && mouseX < this.left + this.width && mouseY >= this.top && mouseY < this.top + this.height;
	}

	// Drawing

	/** Draws the rows; returns the tooltip of the row under the mouse or with focus, if any, for the screen to draw on top. */
	public List<String> draw(int mouseX, int mouseY, float partialTicks)
	{
		drawRect(this.left, this.top, this.left + this.width, this.top + this.height, 0xB0000000);
		boolean inside = isInside(mouseX, mouseY) && !this.draggingScrollbar;
		int innerMouseX = inside ? mouseX : -1000;
		int innerMouseY = inside ? mouseY : -1000;

		ScaledResolution resolution = new ScaledResolution(this.mc);
		int scale = resolution.getScaleFactor();
		GL11.glEnable(GL11.GL_SCISSOR_TEST);
		GL11.glScissor(this.left * scale, this.mc.displayHeight - (this.top + this.height) * scale, this.width * scale, this.height * scale);

		List<String> tooltip = null;
		int x = this.left + PADDING;
		int y = this.top + PADDING - (int) this.scroll;
		int rowWidth = rowWidth();
		for (Row row : this.rows)
		{
			int rowHeight = row.height(this);
			if (y + rowHeight > this.top && y < this.top + this.height)
			{
				boolean hasFocus = row == this.focused;
				row.draw(this, x, y, rowWidth, innerMouseX, innerMouseY, hasFocus, partialTicks);
				if (hasFocus && row.focusable())
				{
					drawOutline(x - 2, y - 1, x + rowWidth + 2, y + rowHeight - 1, 0xFFFFFF55);
				}
				if (innerMouseY >= y && innerMouseY < y + rowHeight && innerMouseX >= x && innerMouseX < x + rowWidth)
				{
					tooltip = row.tooltip(this, innerMouseX - x, rowWidth);
				}
			}
			y += rowHeight;
		}
		GL11.glDisable(GL11.GL_SCISSOR_TEST);

		drawScrollbar();
		return tooltip;
	}

	static void drawOutline(int left, int top, int right, int bottom, int color)
	{
		drawRect(left, top, right, top + 1, color);
		drawRect(left, bottom - 1, right, bottom, color);
		drawRect(left, top, left + 1, bottom, color);
		drawRect(right - 1, top, right, bottom, color);
	}

	private void drawScrollbar()
	{
		int max = maxScroll();
		if (max <= 0)
		{
			return;
		}
		int barLeft = this.left + this.width - SCROLLBAR_WIDTH;
		int contentHeight = contentHeight();
		int thumbHeight = Math.max(16, this.height * this.height / contentHeight);
		int thumbTop = this.top + (int) ((this.height - thumbHeight) * (this.scroll / max));
		drawRect(barLeft, this.top, barLeft + SCROLLBAR_WIDTH, this.top + this.height, 0xFF000000);
		drawRect(barLeft, thumbTop, barLeft + SCROLLBAR_WIDTH, thumbTop + thumbHeight, 0xFF909090);
		drawRect(barLeft, thumbTop, barLeft + SCROLLBAR_WIDTH - 1, thumbTop + thumbHeight - 1, 0xFFD0D0D0);
	}

	// Mouse

	public boolean mouseClicked(int mouseX, int mouseY, int button)
	{
		if (!isInside(mouseX, mouseY))
		{
			setFocus(null);
			return false;
		}
		if (mouseX >= this.left + this.width - SCROLLBAR_WIDTH && maxScroll() > 0)
		{
			setFocus(null);
			this.draggingScrollbar = true;
			int thumbHeight = Math.max(16, this.height * this.height / contentHeight());
			int thumbTop = this.top + (int) ((this.height - thumbHeight) * (this.scroll / maxScroll()));
			this.dragOffset = mouseY >= thumbTop && mouseY < thumbTop + thumbHeight ? mouseY - thumbTop : thumbHeight / 2;
			mouseDragged(mouseY);
			return true;
		}
		int x = this.left + PADDING;
		int y = this.top + PADDING - (int) this.scroll;
		for (Row row : new ArrayList<Row>(this.rows))
		{
			int rowHeight = row.height(this);
			if (mouseY >= y && mouseY < y + rowHeight)
			{
				if (row.focusable())
				{
					setFocus(row);
				}
				else
				{
					setFocus(null);
				}
				return row.mouseClicked(this, x, y, rowWidth(), mouseX, mouseY, button);
			}
			y += rowHeight;
		}
		setFocus(null);
		return true;
	}

	/** Called with the mouse position while a button is held, to drag the scroll bar. */
	public void mouseDragged(int mouseY)
	{
		if (!this.draggingScrollbar)
		{
			return;
		}
		int thumbHeight = Math.max(16, this.height * this.height / contentHeight());
		int track = this.height - thumbHeight;
		if (track > 0)
		{
			this.scroll = (float) (mouseY - this.dragOffset - this.top) / track * maxScroll();
			clampScroll();
		}
	}

	public void mouseReleased()
	{
		this.draggingScrollbar = false;
	}

	public void mouseWheel(int mouseX, int mouseY, int wheel)
	{
		if (wheel != 0 && isInside(mouseX, mouseY))
		{
			this.scroll -= Integer.signum(wheel) * WHEEL_STEP;
			clampScroll();
		}
	}

	// Keyboard

	/** Handles a key; false if the panel didn't use it (so the screen may, e.g. Escape). */
	public boolean keyTyped(char typedChar, int keyCode)
	{
		if (keyCode == Keyboard.KEY_TAB)
		{
			moveFocus(GuiScreen.isShiftKeyDown() ? -1 : 1);
			return true;
		}
		if (this.focused == null)
		{
			if (keyCode == Keyboard.KEY_DOWN || keyCode == Keyboard.KEY_UP)
			{
				moveFocus(keyCode == Keyboard.KEY_DOWN ? 1 : -1);
				return true;
			}
			return false;
		}
		if (keyCode == Keyboard.KEY_ESCAPE)
		{
			// Escape leaves a text field first; otherwise it is the screen's (to go back).
			boolean wasTyping = this.focused instanceof TextRow;
			setFocus(null);
			return wasTyping;
		}
		if (this.focused.keyTyped(this, typedChar, keyCode))
		{
			return true;
		}
		if (keyCode == Keyboard.KEY_DOWN || keyCode == Keyboard.KEY_UP)
		{
			moveFocus(keyCode == Keyboard.KEY_DOWN ? 1 : -1);
			return true;
		}
		return false;
	}

	private void moveFocus(int direction)
	{
		List<Row> focusable = new ArrayList<Row>();
		for (Row row : this.rows)
		{
			if (row.focusable())
			{
				focusable.add(row);
			}
		}
		if (focusable.isEmpty())
		{
			return;
		}
		int index = focusable.indexOf(this.focused);
		index = index < 0 ? (direction > 0 ? 0 : focusable.size() - 1) : (index + direction + focusable.size()) % focusable.size();
		setFocus(focusable.get(index));
		scrollIntoView(this.focused);
	}

	void setFocus(Row row)
	{
		if (this.focused == row)
		{
			return;
		}
		if (this.focused != null)
		{
			this.focused.onBlur(this);
		}
		this.focused = row;
		if (row != null)
		{
			row.onFocus(this);
		}
	}

	private void scrollIntoView(Row row)
	{
		int rowTop = rowTop(row);
		int rowBottom = rowTop + row.height(this);
		if (rowTop < this.top)
		{
			this.scroll -= this.top - rowTop + PADDING;
		}
		else if (rowBottom > this.top + this.height)
		{
			this.scroll += rowBottom - (this.top + this.height) + PADDING;
		}
		clampScroll();
	}

	/** The tooltip of the row with keyboard focus, shown next to it, so keyboard users get it too. */
	public List<String> focusTooltip()
	{
		return this.focused != null ? this.focused.tooltip(this, -1, rowWidth()) : null;
	}

	public int focusTooltipY()
	{
		return this.focused != null ? rowTop(this.focused) + this.focused.height(this) : 0;
	}

	public void updateScreen()
	{
		if (this.focused instanceof TextRow)
		{
			((TextRow) this.focused).tick();
		}
	}
}
