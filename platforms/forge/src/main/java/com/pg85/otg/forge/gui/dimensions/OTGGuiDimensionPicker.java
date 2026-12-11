package com.pg85.otg.forge.gui.dimensions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import org.lwjgl.input.Keyboard;

import com.pg85.otg.configuration.dimensions.DimensionConfigGui;
import com.pg85.otg.forge.gui.GuiHandler;

import it.unimi.dsi.fastutil.ints.IntSortedSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.DimensionType;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Lets the player pick the dimension for a layer above or below their world:
 * vanilla's, those of installed mods, modded world types and OTG presets,
 * including ones they made themselves. Type to filter; Up and Down to move,
 * Enter to choose, Escape to go back.
 */
@SideOnly(Side.CLIENT)
public class OTGGuiDimensionPicker extends GuiScreen
{
	/** A dimension to pick, or a heading over a group of them. */
	private static final class Choice
	{
		final String source;
		final String name;
		final String detail;
		final boolean heading;

		Choice(String source, String name, String detail, boolean heading)
		{
			this.source = source;
			this.name = name;
			this.detail = detail;
			this.heading = heading;
		}

		boolean matches(String filter)
		{
			return this.heading || filter.isEmpty() || this.name.toLowerCase(Locale.ROOT).contains(filter)
				|| this.detail.toLowerCase(Locale.ROOT).contains(filter) || this.source.toLowerCase(Locale.ROOT).contains(filter);
		}
	}

	private static final int CANCEL = 0;
	private static final int CHOOSE = 1;

	private final GuiScreen parent;
	private final String title;
	private final String current;
	private final String excludedPreset;
	private final Consumer<String> onChoose;
	private final String emptyName;
	private final String emptyDetail;
	private final List<Choice> all = new ArrayList<Choice>();
	private final List<Choice> shown = new ArrayList<Choice>();
	private int selected = -1;
	private GuiTextField search;
	private ChoiceList list;
	private GuiButton chooseButton;

	/**
	 * @param current        The source picked now ("" for the empty choice).
	 * @param excludedPreset The preset of the world the layer is for, left out of the list.
	 * @param emptyName      The first choice, which stands for "": "None", or "This world" for the middle layer.
	 */
	public OTGGuiDimensionPicker(GuiScreen parent, String title, String current, String excludedPreset, String emptyName, String emptyDetail,
		Consumer<String> onChoose)
	{
		this.parent = parent;
		this.emptyName = emptyName;
		this.emptyDetail = emptyDetail;
		this.title = title;
		this.current = current == null ? "" : current;
		this.excludedPreset = excludedPreset;
		this.onChoose = onChoose;
		collectChoices();
	}

	// What can be picked

	private void collectChoices()
	{
		this.all.add(new Choice("", this.emptyName, this.emptyDetail, false));

		this.all.add(new Choice("", "Vanilla", "", true));
		this.all.add(new Choice("Dimension:-1", "The Nether", "Vanilla dimension", false));
		this.all.add(new Choice("Dimension:1", "The End", "Vanilla dimension", false));
		List<Choice> moddedTypes = new ArrayList<Choice>();
		for (WorldType type : WorldType.WORLD_TYPES)
		{
			if (type == null || !type.canBeCreated() || isUnusableWorldType(type.getName()))
			{
				continue;
			}
			Choice choice = new Choice("WorldType:" + type.getName(), worldTypeName(type), "World type", false);
			if (isVanillaWorldType(type.getName()))
			{
				this.all.add(new Choice(choice.source, choice.name, "Vanilla overworld", false));
			}
			else
			{
				moddedTypes.add(new Choice(choice.source, choice.name, "Modded world type (" + type.getName() + ")", false));
			}
		}

		List<Choice> moddedDimensions = new ArrayList<Choice>();
		for (Map.Entry<DimensionType, IntSortedSet> entry : DimensionManager.getRegisteredDimensions().entrySet())
		{
			DimensionType type = entry.getKey();
			if (type == DimensionType.OVERWORLD || type == DimensionType.NETHER || type == DimensionType.THE_END || "OTG".equals(type.getSuffix()))
			{
				continue;
			}
			for (int id : entry.getValue())
			{
				moddedDimensions.add(new Choice("Dimension:" + id, prettyName(type.getName()), "Modded dimension, id " + id, false));
			}
		}
		if (!moddedDimensions.isEmpty())
		{
			this.all.add(new Choice("", "Modded dimensions", "", true));
			this.all.addAll(moddedDimensions);
		}
		if (!moddedTypes.isEmpty())
		{
			this.all.add(new Choice("", "Modded world types", "", true));
			this.all.addAll(moddedTypes);
		}

		List<Choice> presets = new ArrayList<Choice>();
		for (Map.Entry<String, DimensionConfigGui> preset : GuiHandler.GuiPresets.entrySet())
		{
			if (preset.getKey().equals(this.excludedPreset))
			{
				continue;
			}
			String author = preset.getValue().author;
			presets.add(new Choice("Preset:" + preset.getKey(), preset.getKey(),
				"OTG preset" + (author != null && !author.trim().isEmpty() ? " by " + author.trim() : ""), false));
		}
		if (!presets.isEmpty())
		{
			this.all.add(new Choice("", "OTG presets (including your own)", "", true));
			this.all.addAll(presets);
		}
	}

	private static boolean isVanillaWorldType(String name)
	{
		return name.equals("default") || name.equals("largeBiomes") || name.equals("amplified");
	}

	/** World types that can't make a layer: OTG's own, the debug world, flat and customized (they need settings). */
	private static boolean isUnusableWorldType(String name)
	{
		return name.equals("OTG") || name.equals("debug_all_block_states") || name.equals("default_1_1") || name.equals("customized")
			|| name.equals("flat");
	}

	private static String worldTypeName(WorldType type)
	{
		if (type.getName().equals("default"))
		{
			return "Overworld";
		}
		String key = type.getTranslationKey();
		String translated = I18n.hasKey(key) ? I18n.format(key) : prettyName(type.getName());
		return type.getName().equals("largeBiomes") || type.getName().equals("amplified") ? "Overworld (" + translated + ")" : translated;
	}

	/** the_nether, twilight_forest and twilightForest become The Nether, Twilight Forest. */
	static String prettyName(String name)
	{
		String spaced = name.replaceAll("([a-z])([A-Z])", "$1 $2").replace('_', ' ').replace('-', ' ').trim();
		StringBuilder builder = new StringBuilder();
		for (String word : spaced.split(" +"))
		{
			if (!word.isEmpty())
			{
				builder.append(builder.length() == 0 ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
			}
		}
		return builder.toString();
	}

	/** How a layer source is shown in the menus: "The Nether", "Overworld (Amplified)", "Skylands". */
	public static String describe(String source)
	{
		if (source == null || source.trim().isEmpty())
		{
			return "None";
		}
		int colon = source.indexOf(':');
		String type = colon < 0 ? source : source.substring(0, colon);
		String name = colon < 0 ? "" : source.substring(colon + 1);
		if (type.equalsIgnoreCase("Dimension"))
		{
			try
			{
				int id = Integer.parseInt(name.trim());
				if (id == -1)
				{
					return "The Nether";
				}
				if (id == 1)
				{
					return "The End";
				}
				if (id == 0)
				{
					return "Overworld";
				}
				return DimensionManager.isDimensionRegistered(id) ? prettyName(DimensionManager.getProviderType(id).getName()) : "Dimension " + id
					+ " (not installed)";
			}
			catch (NumberFormatException e)
			{
				return prettyName(name);
			}
		}
		if (type.equalsIgnoreCase("WorldType"))
		{
			WorldType worldType = WorldType.byName(name);
			return worldType != null ? worldTypeName(worldType) : prettyName(name) + " (not installed)";
		}
		if (type.equalsIgnoreCase("Preset"))
		{
			return GuiHandler.GuiPresets.containsKey(name) ? name : name + " (not installed)";
		}
		return source;
	}

	// Screen

	@Override
	public void initGui()
	{
		Keyboard.enableRepeatEvents(true);
		int searchWidth = Math.min(300, this.width - 40);
		String oldSearch = this.search != null ? this.search.getText() : "";
		this.search = new GuiTextField(2, this.fontRenderer, (this.width - searchWidth) / 2, 30, searchWidth, 18);
		this.search.setMaxStringLength(64);
		this.search.setText(oldSearch);
		this.search.setFocused(true);

		int buttonWidth = Math.min(150, (this.width - 50) / 2);
		this.buttonList.clear();
		this.buttonList.add(new GuiButton(CANCEL, this.width / 2 - buttonWidth - 5, this.height - 28, buttonWidth, 20, "Cancel"));
		this.chooseButton = new GuiButton(CHOOSE, this.width / 2 + 5, this.height - 28, buttonWidth, 20, "Choose");
		this.buttonList.add(this.chooseButton);

		this.list = new ChoiceList(this.mc);
		filter(true);
	}

	@Override
	public void onGuiClosed()
	{
		Keyboard.enableRepeatEvents(false);
	}

	private void filter(boolean selectCurrent)
	{
		Choice before = this.selected >= 0 && this.selected < this.shown.size() ? this.shown.get(this.selected) : null;
		String filter = this.search.getText().trim().toLowerCase(Locale.ROOT);
		this.shown.clear();
		List<Choice> group = new ArrayList<Choice>();
		Choice heading = null;
		for (Choice choice : this.all)
		{
			if (choice.heading)
			{
				addGroup(heading, group);
				heading = choice;
				group.clear();
			}
			else if (choice.matches(filter))
			{
				group.add(choice);
			}
		}
		addGroup(heading, group);

		this.selected = -1;
		for (int i = 0; i < this.shown.size(); i++)
		{
			Choice choice = this.shown.get(i);
			if (!choice.heading && (selectCurrent ? choice.source.equalsIgnoreCase(this.current) : choice == before))
			{
				this.selected = i;
				break;
			}
		}
		if (this.selected < 0)
		{
			moveSelection(1);
		}
		scrollToSelection();
		this.chooseButton.enabled = this.selected >= 0;
	}

	private void addGroup(Choice heading, List<Choice> group)
	{
		if (group.isEmpty())
		{
			return;
		}
		if (heading != null)
		{
			this.shown.add(heading);
		}
		this.shown.addAll(group);
	}

	private void moveSelection(int direction)
	{
		int index = this.selected;
		for (int i = 0; i < this.shown.size(); i++)
		{
			index += direction;
			if (index < 0 || index >= this.shown.size())
			{
				return;
			}
			if (!this.shown.get(index).heading)
			{
				this.selected = index;
				scrollToSelection();
				return;
			}
		}
	}

	private void scrollToSelection()
	{
		if (this.selected < 0 || this.list == null)
		{
			return;
		}
		int slotTop = this.selected * this.list.getSlotHeight() - this.list.getAmountScrolled();
		int visible = this.list.bottom - this.list.top - 8;
		if (slotTop < 0)
		{
			this.list.scrollBy(slotTop);
		}
		else if (slotTop + this.list.getSlotHeight() > visible)
		{
			this.list.scrollBy(slotTop + this.list.getSlotHeight() - visible);
		}
	}

	private void choose()
	{
		if (this.selected >= 0 && this.selected < this.shown.size() && !this.shown.get(this.selected).heading)
		{
			this.onChoose.accept(this.shown.get(this.selected).source);
			this.mc.displayGuiScreen(this.parent);
		}
	}

	@Override
	protected void actionPerformed(GuiButton button) throws IOException
	{
		if (button.id == CHOOSE)
		{
			choose();
		}
		else if (button.id == CANCEL)
		{
			this.mc.displayGuiScreen(this.parent);
		}
	}

	@Override
	protected void keyTyped(char typedChar, int keyCode) throws IOException
	{
		switch (keyCode)
		{
			case Keyboard.KEY_ESCAPE:
				this.mc.displayGuiScreen(this.parent);
				return;
			case Keyboard.KEY_RETURN:
			case Keyboard.KEY_NUMPADENTER:
				choose();
				return;
			case Keyboard.KEY_UP:
			case Keyboard.KEY_DOWN:
				moveSelection(keyCode == Keyboard.KEY_DOWN ? 1 : -1);
				this.chooseButton.enabled = this.selected >= 0;
				return;
			default:
				if (this.search.textboxKeyTyped(typedChar, keyCode))
				{
					filter(false);
				}
		}
	}

	@Override
	protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException
	{
		super.mouseClicked(mouseX, mouseY, mouseButton);
		this.search.mouseClicked(mouseX, mouseY, mouseButton);
		this.search.setFocused(true);
	}

	@Override
	public void handleMouseInput() throws IOException
	{
		super.handleMouseInput();
		this.list.handleMouseInput();
	}

	@Override
	public void updateScreen()
	{
		this.search.updateCursorCounter();
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks)
	{
		this.list.drawScreen(mouseX, mouseY, partialTicks);
		this.drawCenteredString(this.fontRenderer, this.title, this.width / 2, 12, 0xFFFFFF);
		this.search.drawTextBox();
		if (this.search.getText().isEmpty())
		{
			this.fontRenderer.drawString("Type to search...", this.search.x + 4, this.search.y + 5, 0xFF808080);
		}
		if (this.shown.isEmpty())
		{
			this.drawCenteredString(this.fontRenderer, "Nothing matches \"" + this.search.getText() + "\".", this.width / 2, this.height / 2, 0xFFC8C8C8);
		}
		super.drawScreen(mouseX, mouseY, partialTicks);
	}

	@Override
	public boolean doesGuiPauseGame()
	{
		return false;
	}

	private final class ChoiceList extends GuiSlot
	{
		ChoiceList(Minecraft mc)
		{
			super(mc, OTGGuiDimensionPicker.this.width, OTGGuiDimensionPicker.this.height, 54, OTGGuiDimensionPicker.this.height - 36, 24);
		}

		@Override
		protected int getSize()
		{
			return OTGGuiDimensionPicker.this.shown.size();
		}

		@Override
		protected void elementClicked(int index, boolean doubleClick, int mouseX, int mouseY)
		{
			if (index < 0 || index >= getSize() || OTGGuiDimensionPicker.this.shown.get(index).heading)
			{
				return;
			}
			OTGGuiDimensionPicker.this.selected = index;
			OTGGuiDimensionPicker.this.chooseButton.enabled = true;
			if (doubleClick)
			{
				choose();
			}
		}

		@Override
		protected boolean isSelected(int index)
		{
			return index == OTGGuiDimensionPicker.this.selected;
		}

		@Override
		protected void drawBackground()
		{
			OTGGuiDimensionPicker.this.drawDefaultBackground();
		}

		@Override
		public int getListWidth()
		{
			return Math.min(320, OTGGuiDimensionPicker.this.width - 40);
		}

		@Override
		protected int getScrollBarX()
		{
			return this.width / 2 + getListWidth() / 2 + 4;
		}

		@Override
		protected void drawSlot(int index, int x, int y, int height, int mouseX, int mouseY, float partialTicks)
		{
			Choice choice = OTGGuiDimensionPicker.this.shown.get(index);
			if (choice.heading)
			{
				OTGGuiDimensionPicker.this.fontRenderer.drawStringWithShadow(TextFormatting.BOLD + choice.name, x + 2, y + 8, 0xFFFFAA00);
				return;
			}
			boolean isCurrent = choice.source.equalsIgnoreCase(OTGGuiDimensionPicker.this.current);
			OTGGuiDimensionPicker.this.fontRenderer.drawStringWithShadow(choice.name + (isCurrent ? TextFormatting.GREEN + "  (current)" : ""), x + 6, y + 2,
				0xFFFFFFFF);
			OTGGuiDimensionPicker.this.fontRenderer.drawStringWithShadow(choice.detail, x + 6, y + 12, 0xFFA8A8A8);
		}
	}
}
