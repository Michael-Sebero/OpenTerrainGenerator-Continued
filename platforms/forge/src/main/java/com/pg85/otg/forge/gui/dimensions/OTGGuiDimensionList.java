package com.pg85.otg.forge.gui.dimensions;

import static com.pg85.otg.forge.biomes.ForgeBiomeRegistryManager.JEID;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.pg85.otg.OTG;
import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.configuration.dimensions.DimensionConfig;
import com.pg85.otg.configuration.dimensions.DimensionConfigGui;
import com.pg85.otg.configuration.dimensions.DimensionsConfig;
import com.pg85.otg.configuration.standard.PluginStandardValues;
import com.pg85.otg.forge.ForgeEngine;
import com.pg85.otg.forge.blocks.portal.PortalColors;
import com.pg85.otg.forge.dimensions.OTGDimensionManager;
import com.pg85.otg.forge.dimensions.OTGWorldProvider;
import com.pg85.otg.forge.gui.GuiHandler;
import com.pg85.otg.forge.gui.OTGGuiEnterWorldName;
import com.pg85.otg.forge.gui.dimensions.DimensionSettingsPages.Page;
import com.pg85.otg.forge.gui.dimensions.base.OTGGuiSlotDimensionList;
import com.pg85.otg.forge.gui.presets.OTGGuiPresetList;
import com.pg85.otg.forge.gui.settings.SettingsPanel;
import com.pg85.otg.forge.network.client.ClientPacketManager;
import com.pg85.otg.forge.pregenerator.Pregenerator;
import com.pg85.otg.forge.world.ForgeWorld;
import com.pg85.otg.forge.world.ForgeWorldSession;
import com.pg85.otg.util.ChunkCoordinate;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiErrorScreen;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiYesNo;
import net.minecraft.client.gui.GuiYesNoCallback;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.DimensionType;
import net.minecraft.world.GameType;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.storage.ISaveFormat;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * The world's dimensions and their settings: the list of dimensions on the
 * left, the chosen dimension's settings on the right, page by page (World,
 * Layers, Game rules, Advanced). Used to create a world from the main menu,
 * and in game (the O key) to change it and add dimensions.
 *
 * Keyboard: Tab and Shift+Tab move between settings, Ctrl+Tab between pages,
 * Page Up and Page Down between dimensions, Escape leaves the screen.
 */
@SideOnly(Side.CLIENT)
public class OTGGuiDimensionList extends GuiScreen implements GuiYesNoCallback
{
	static
	{
		DimensionType.register("overworld", "OTG", 0, OTGWorldProvider.class, false);
	}

	private static final int PRIMARY = 0;
	private static final int SECONDARY = 1;
	private static final int ADD = 2;
	private static final int REMOVE = 3;
	private static final int TAB = 100;

	/** The id confirmClicked gets from the world name screen. */
	private static final int CONFIRM_WORLD_NAME = 0;
	private static final int CONFIRM_DELETE = 1;

	private final OTGGuiPresetList presetPicker = new OTGGuiPresetList(this, true);
	/** Read by the preset list: it lists every preset when picking one for a dimension. */
	public boolean selectingPresetForDimension = false;
	private boolean creatingNewDimension = false;

	public final OTGGuiPresetList previousMenu;
	private OTGGuiSlotDimensionList dimensionsList;
	public int selectedDimensionIndex = -1;
	public String worldName;
	public String modPackConfigName;
	public int modPackConfigVersion;
	public final ArrayList<DimensionConfig> dimensions;
	/** Copies of the configs as last saved, to tell whether anything changed (multiplayer). */
	private final ArrayList<DimensionConfig> originalDimensions;
	public DimensionConfig selectedDimension;

	// Read by the dimension list.
	public int listWidth = 130;
	public int topMargin = 32;
	public int bottomMargin = 34;
	public int leftMargin = 10;
	public int slotHeight = 18;

	private SettingsPanel panel;
	private DimensionSettingsPages pages;
	private Page page = Page.WORLD;
	private float restoreScroll = -1;
	private final List<GuiButton> tabButtons = new ArrayList<GuiButton>();
	private GuiButton btnPrimary;
	private GuiButton btnSecondary;
	private GuiButton btnRemove;
	private boolean settingsChanged = false;
	/** True after keyboard navigation, so the focused setting's description is shown. */
	private boolean keyboardMode = false;
	private long lastPregeneratorCheck = 0;
	private boolean pregeneratorShown = false;

	public OTGGuiDimensionList(OTGGuiPresetList previousMenu)
	{
		this.previousMenu = previousMenu;
		this.dimensions = new ArrayList<DimensionConfig>();

		if (!GuiHandler.IsInMainMenu)
		{
			this.modPackConfigName = OTG.getDimensionsConfig().ModPackConfigName;
			this.modPackConfigVersion = OTG.getDimensionsConfig().ModPackConfigVersion;
			// In single player changes apply to the configs right away; in multiplayer copies are edited and sent to the server.
			boolean copy = !Minecraft.getMinecraft().isSingleplayer();
			this.dimensions.add(copy ? OTG.getDimensionsConfig().Overworld.clone() : OTG.getDimensionsConfig().Overworld);
			for (DimensionConfig dimConfig : OTG.getDimensionsConfig().Dimensions)
			{
				this.dimensions.add(copy ? dimConfig.clone() : dimConfig);
			}
		} else {
			// Use the modpack's config for the preset if it has one, otherwise the preset's own settings.
			DimensionsConfig modPackConfig = OTG.getEngine().getModPackConfigManager().getModPackConfig(previousMenu.selectedPreset.getFirst());
			if (modPackConfig != null)
			{
				this.modPackConfigName = modPackConfig.ModPackConfigName;
				this.modPackConfigVersion = modPackConfig.ModPackConfigVersion;
				this.dimensions.add(modPackConfig.Overworld.clone());
				for (DimensionConfig dimConfig : modPackConfig.Dimensions)
				{
					DimensionConfig newConfig = dimConfig.clone();
					PortalColors.correctPortalColor(newConfig, this.dimensions);
					this.dimensions.add(newConfig);
				}
			} else {
				this.dimensions.add(new DimensionConfig(previousMenu.selectedPreset.getSecond()));
				// The dimensions the preset asks for, if they are installed.
				for (String dimName : previousMenu.selectedPreset.getSecond().dimensions)
				{
					DimensionConfigGui preset = GuiHandler.GuiPresets.get(dimName);
					if (preset != null)
					{
						DimensionConfig dimConfig = new DimensionConfig(preset);
						PortalColors.correctPortalColor(dimConfig, this.dimensions);
						this.dimensions.add(dimConfig);
					}
				}
			}
		}

		this.selectedDimension = this.dimensions.get(0);
		this.selectedDimensionIndex = 0;
		this.originalDimensions = copyOf(this.dimensions);
	}

	/** Reopens the screen in multiplayer after the server sent new settings, on the same dimension, page and scroll position. */
	public OTGGuiDimensionList(int previouslySelectedIndex, String pageName, float scroll)
	{
		this.previousMenu = null;
		this.dimensions = new ArrayList<DimensionConfig>();
		this.modPackConfigName = OTG.getDimensionsConfig().ModPackConfigName;
		this.modPackConfigVersion = OTG.getDimensionsConfig().ModPackConfigVersion;
		this.dimensions.add(OTG.getDimensionsConfig().Overworld.clone());
		for (DimensionConfig dimConfig : OTG.getDimensionsConfig().Dimensions)
		{
			this.dimensions.add(dimConfig.clone());
		}
		int index = Math.max(0, Math.min(previouslySelectedIndex, this.dimensions.size() - 1));
		this.selectedDimension = this.dimensions.get(index);
		this.selectedDimensionIndex = index;
		this.originalDimensions = copyOf(this.dimensions);
		for (Page candidate : Page.values())
		{
			if (candidate.name().equals(pageName))
			{
				this.page = candidate;
			}
		}
		this.restoreScroll = scroll;
	}

	private static ArrayList<DimensionConfig> copyOf(List<DimensionConfig> dimensions)
	{
		ArrayList<DimensionConfig> copies = new ArrayList<DimensionConfig>();
		for (DimensionConfig dimConfig : dimensions)
		{
			copies.add(dimConfig.clone());
		}
		return copies;
	}

	public Minecraft getMinecraftInstance()
	{
		return this.mc;
	}

	public FontRenderer getFontRenderer()
	{
		return this.fontRenderer;
	}

	public String getPageName()
	{
		return this.page.name();
	}

	public float getScroll()
	{
		return this.panel != null ? this.panel.getScroll() : 0;
	}

	@Override
	public boolean doesGuiPauseGame()
	{
		return false;
	}

	private boolean isIngame()
	{
		return !GuiHandler.IsInMainMenu;
	}

	// Layout

	@Override
	public void initGui()
	{
		Keyboard.enableRepeatEvents(true);
		if (this.selectingPresetForDimension)
		{
			this.selectingPresetForDimension = false;
			if (this.presetPicker.selectedPreset != null)
			{
				if (this.creatingNewDimension)
				{
					addDimension(this.presetPicker.selectedPreset.getFirst(), this.presetPicker.selectedPreset.getSecond());
				} else {
					this.selectedDimension.PresetName = this.presetPicker.selectedPreset.getFirst();
					settingChanged();
				}
			}
			this.creatingNewDimension = false;
		}

		this.listWidth = Math.max(100, Math.min(150, this.width / 4));
		int panelLeft = this.leftMargin + this.listWidth + 10;
		int panelWidth = this.width - panelLeft - 10;
		int buttonsY = this.height - 26;

		this.buttonList.clear();
		int half = (this.listWidth - 4) / 2;
		this.buttonList.add(new GuiButton(ADD, this.leftMargin, buttonsY, half, 20, "Add..."));
		this.btnRemove = new GuiButton(REMOVE, this.leftMargin + half + 4, buttonsY, this.listWidth - half - 4, 20, "Remove");
		this.buttonList.add(this.btnRemove);

		int actionWidth = Math.min(150, (panelWidth - 4) / 2);
		this.btnPrimary = new GuiButton(PRIMARY, panelLeft + panelWidth - actionWidth, buttonsY, actionWidth, 20, "");
		this.btnSecondary = new GuiButton(SECONDARY, panelLeft + panelWidth - actionWidth * 2 - 4, buttonsY, actionWidth, 20, "");
		this.buttonList.add(this.btnPrimary);
		this.buttonList.add(this.btnSecondary);

		if (this.panel == null)
		{
			this.panel = new SettingsPanel(this.mc);
			this.dimensionsList = new OTGGuiSlotDimensionList(this, this, this.dimensions);
		} else {
			this.dimensionsList.resize();
		}
		this.dimensionsList.selectedIndex = this.selectedDimensionIndex;
		this.panel.setBounds(panelLeft, this.topMargin + 24, panelWidth, this.height - this.topMargin - 24 - this.bottomMargin);
		rebuild(true);
		if (this.restoreScroll >= 0)
		{
			this.panel.setScroll(this.restoreScroll);
			this.restoreScroll = -1;
		}
	}

	/** Builds the tabs and rows for the selected dimension and page. */
	private void rebuild(boolean keepScroll)
	{
		this.pages = new DimensionSettingsPages(this);
		List<Page> available = this.pages.pages();
		if (!available.contains(this.page))
		{
			this.page = available.get(0);
		}

		this.buttonList.removeAll(this.tabButtons);
		this.tabButtons.clear();
		if (available.size() > 1)
		{
			int panelLeft = this.leftMargin + this.listWidth + 10;
			int panelWidth = this.width - panelLeft - 10;
			int tabWidth = Math.min(100, (panelWidth - (available.size() - 1) * 2) / available.size());
			for (int i = 0; i < available.size(); i++)
			{
				GuiButton tab = new GuiButton(TAB + available.get(i).ordinal(), panelLeft + i * (tabWidth + 2), this.topMargin, tabWidth, 20, available.get(i).title);
				this.tabButtons.add(tab);
			}
			this.buttonList.addAll(this.tabButtons);
		}

		this.pregeneratorShown = pregeneratorStatus() != null;
		this.panel.setRows(this.pages.rows(this.page), keepScroll);
		updateButtons();
	}

	private void updateButtons()
	{
		if (this.btnPrimary == null)
		{
			return;
		}
		this.btnRemove.enabled = canRemoveSelected();
		if (!isIngame())
		{
			this.btnPrimary.displayString = "Create world";
			this.btnPrimary.enabled = true;
			this.btnSecondary.displayString = "Back";
		}
		else if (this.mc.isSingleplayer())
		{
			this.btnPrimary.displayString = hasNewDimensions() ? "Create dimensions" : "Done";
			this.btnPrimary.enabled = true;
			this.btnSecondary.displayString = "Discard new dimensions";
			this.btnSecondary.visible = hasNewDimensions();
		} else {
			this.btnPrimary.displayString = "Apply";
			this.btnPrimary.enabled = this.settingsChanged;
			this.btnSecondary.displayString = this.settingsChanged ? "Discard changes" : "Close";
		}
	}

	private boolean hasNewDimensions()
	{
		for (DimensionConfig dimConfig : this.dimensions)
		{
			if (dimConfig.isNewConfig)
			{
				return true;
			}
		}
		return false;
	}

	// Drawing

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks)
	{
		if (this.dimensionsList == null)
		{
			return;
		}
		checkPregenerator();
		if (this.mc.world != null)
		{
			this.drawDefaultBackground();
		}
		this.dimensionsList.drawScreen(mouseX, mouseY, partialTicks, this.zLevel);
		this.drawCenteredString(this.fontRenderer, title(), this.width / 2, 10, 0xFFFFFF);
		this.fontRenderer.drawStringWithShadow("Dimensions", this.leftMargin, this.topMargin - 11, 0xFFA8A8A8);

		List<String> tooltip = this.panel.draw(mouseX, mouseY, partialTicks);
		super.drawScreen(mouseX, mouseY, partialTicks);

		// Underline the page being shown.
		for (GuiButton tab : this.tabButtons)
		{
			if (tab.id - TAB == this.page.ordinal())
			{
				drawRect(tab.x + 2, tab.y + tab.height, tab.x + tab.width - 2, tab.y + tab.height + 2, 0xFFFFFF55);
			}
		}

		if (tooltip == null && this.keyboardMode)
		{
			tooltip = this.panel.focusTooltip();
			if (tooltip != null)
			{
				int panelLeft = this.leftMargin + this.listWidth + 10;
				this.drawHoveringText(tooltip, panelLeft, Math.min(this.panel.focusTooltipY() + 8, this.height - 10 * tooltip.size() - 10));
				return;
			}
		}
		if (tooltip == null)
		{
			tooltip = buttonTooltip(mouseX, mouseY);
		}
		if (tooltip != null)
		{
			this.drawHoveringText(tooltip, mouseX, mouseY);
		}
	}

	private String title()
	{
		if (!isIngame())
		{
			return "New world: " + this.dimensions.get(0).PresetName;
		}
		String name = this.selectedDimensionIndex == 0 ? "Overworld" : this.selectedDimension.PresetName;
		return "Dimensions" + TextFormatting.GRAY + "  -  " + TextFormatting.RESET + name;
	}

	private List<String> buttonTooltip(int mouseX, int mouseY)
	{
		for (GuiButton button : this.buttonList)
		{
			if (!button.visible || !button.isMouseOver())
			{
				continue;
			}
			String text = null;
			switch (button.id)
			{
				case ADD:
					text = "Adds a dimension made from an OTG preset. Players reach it through a portal.";
					break;
				case REMOVE:
					text = this.btnRemove.enabled ? (this.selectedDimension.isNewConfig || !isIngame() ? "Takes the selected dimension off the list."
						: "Deletes the selected dimension and its world files.") : this.selectedDimensionIndex == 0 ? "The overworld can't be removed."
						: "A dimension can only be deleted while nobody is in it and it isn't loaded.";
					break;
				case PRIMARY:
					text = !isIngame() ? "Choose a name and create the world." : this.mc.isSingleplayer() ? (hasNewDimensions()
						? "Creates the new dimensions, saves and closes." : "Saves and closes.") : this.settingsChanged
						? "Sends the changes to the server." : "Nothing has changed.";
					break;
				case SECONDARY:
					text = !isIngame() ? "Back to the list of presets." : this.mc.isSingleplayer() ? "Closes without creating the new dimensions."
						: this.settingsChanged ? "Closes without sending the changes." : "Closes this screen.";
					break;
				default:
					if (button.id >= TAB)
					{
						text = "Ctrl+Tab goes to the next page.";
					}
			}
			if (text != null)
			{
				List<String> lines = new ArrayList<String>();
				lines.add(TextFormatting.YELLOW + button.displayString);
				lines.addAll(this.fontRenderer.listFormattedStringToWidth(text, 200));
				return lines;
			}
		}
		return null;
	}

	// Input

	@Override
	protected void actionPerformed(GuiButton button) throws IOException
	{
		if (!button.enabled)
		{
			return;
		}
		this.panel.commit();
		if (button.id >= TAB)
		{
			showPage(Page.values()[button.id - TAB]);
			return;
		}
		switch (button.id)
		{
			case PRIMARY:
				if (!isIngame())
				{
					createWorld();
				}
				else if (this.mc.isSingleplayer())
				{
					applySingleplayer();
				} else {
					applyMultiplayer();
				}
				return;
			case SECONDARY:
				close();
				return;
			case ADD:
				this.creatingNewDimension = true;
				this.selectingPresetForDimension = true;
				this.presetPicker.selectedPreset = null;
				this.mc.displayGuiScreen(this.presetPicker);
				return;
			case REMOVE:
				removeSelected();
				return;
		}
	}

	private void showPage(Page newPage)
	{
		if (this.page != newPage)
		{
			this.page = newPage;
			rebuild(false);
		}
	}

	@Override
	protected void keyTyped(char typedChar, int keyCode) throws IOException
	{
		boolean ctrl = isCtrlKeyDown();
		if (keyCode == Keyboard.KEY_TAB && ctrl)
		{
			this.panel.commit();
			List<Page> available = this.pages.pages();
			int index = available.indexOf(this.page) + (isShiftKeyDown() ? -1 : 1);
			showPage(available.get((index + available.size()) % available.size()));
			this.keyboardMode = true;
			return;
		}
		if (keyCode == Keyboard.KEY_PRIOR || keyCode == Keyboard.KEY_NEXT)
		{
			this.panel.commit();
			int index = this.selectedDimensionIndex + (keyCode == Keyboard.KEY_NEXT ? 1 : -1);
			if (index >= 0 && index < this.dimensions.size())
			{
				this.dimensionsList.selectedIndex = index;
				selectDimensionIndex(index);
			}
			return;
		}
		if (this.panel.keyTyped(typedChar, keyCode))
		{
			this.keyboardMode = true;
			return;
		}
		if (keyCode == Keyboard.KEY_ESCAPE)
		{
			close();
		}
	}

	@Override
	public void handleMouseInput() throws IOException
	{
		if (this.mc == null || this.dimensionsList == null)
		{
			return;
		}
		int mouseX = Mouse.getEventX() * this.width / this.mc.displayWidth;
		int mouseY = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
		super.handleMouseInput();
		this.dimensionsList.handleMouseInput(mouseX, mouseY);
		this.panel.mouseWheel(mouseX, mouseY, Mouse.getEventDWheel());
	}

	@Override
	protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException
	{
		this.keyboardMode = false;
		if (!this.panel.mouseClicked(mouseX, mouseY, mouseButton))
		{
			super.mouseClicked(mouseX, mouseY, mouseButton);
		}
	}

	@Override
	protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick)
	{
		this.panel.mouseDragged(mouseY);
	}

	@Override
	protected void mouseReleased(int mouseX, int mouseY, int state)
	{
		this.panel.mouseReleased();
		super.mouseReleased(mouseX, mouseY, state);
	}

	@Override
	public void updateScreen()
	{
		if (this.panel != null)
		{
			this.panel.updateScreen();
		}
	}

	@Override
	public void onGuiClosed()
	{
		Keyboard.enableRepeatEvents(false);
	}

	// Called by the dimension list and the settings

	/** Saves what was typed in the field with focus, before switching dimension or leaving. */
	public void commitSettings()
	{
		if (this.panel != null)
		{
			this.panel.commit();
		}
	}

	public void selectDimensionIndex(int index)
	{
		if (index < 0 || index >= this.dimensions.size())
		{
			return;
		}
		commitSettings();
		boolean changed = index != this.selectedDimensionIndex;
		this.selectedDimensionIndex = index;
		this.selectedDimension = this.dimensions.get(index);
		rebuild(!changed);
	}

	public boolean isDimensionIndexSelected(int index)
	{
		return index == this.selectedDimensionIndex;
	}

	/** A setting changed: refresh whether there is something to apply. */
	void settingChanged()
	{
		compareSettingsToOriginal();
		updateButtons();
	}

	void openPresetPickerForSelected()
	{
		this.creatingNewDimension = false;
		this.selectingPresetForDimension = true;
		this.presetPicker.selectedPreset = null;
		this.mc.displayGuiScreen(this.presetPicker);
	}

	/** True in multiplayer while the server is still creating the selected dimension. */
	boolean isBeingCreatedOnServer()
	{
		if (this.selectedDimension.isNewConfig || this.mc.world == null || this.mc.isSingleplayer() || this.selectedDimensionIndex == 0)
		{
			return false;
		}
		return ((ForgeEngine) OTG.getEngine()).getWorld(this.selectedDimension.PresetName) == null;
	}

	/** True if the player is in the selected dimension. */
	boolean isCurrentWorld()
	{
		if (this.mc.world == null)
		{
			return false;
		}
		if (this.selectedDimensionIndex == 0)
		{
			return this.mc.world.provider.getDimension() == 0;
		}
		ForgeWorld loadedWorld = (ForgeWorld) ((ForgeEngine) OTG.getEngine()).getWorld(this.mc.world);
		return this.mc.world.provider.getDimension() != 0 && loadedWorld != null && this.selectedDimension.PresetName.equals(loadedWorld.getName());
	}

	/** The selected dimension's world, if it exists and runs on this machine (single player). */
	private ForgeWorld liveWorld()
	{
		if (this.selectedDimension.isNewConfig || !this.mc.isSingleplayer() || this.mc.world == null)
		{
			return null;
		}
		ForgeWorld forgeWorld = DimensionSettingsPages.findWorld(this.selectedDimensionIndex == 0 ? "overworld" : this.selectedDimension.PresetName);
		return forgeWorld != null && forgeWorld.getWorldSession() != null ? forgeWorld : null;
	}

	/** Moves the world border right away in single player. */
	void applyWorldBorderNow(int radius)
	{
		ForgeWorld forgeWorld = liveWorld();
		if (forgeWorld == null || forgeWorld.getWorld() == null)
		{
			return;
		}
		ChunkCoordinate center = ChunkCoordinate.fromBlockCoords(forgeWorld.getWorld().getWorldInfo().getSpawnX(),
			forgeWorld.getWorld().getWorldInfo().getSpawnZ());
		// 0 is no border, 1 is 1 chunk, 2 is 3 chunks, 3 is 5 chunks and so on.
		double diameter = radius == 0 ? 6.0E7D : radius == 1 ? 16 : ((radius - 1) * 2 + 1) * 16;
		forgeWorld.getWorld().getWorldBorder().setCenter(center.getBlockX() + 8, center.getBlockZ() + 8);
		forgeWorld.getWorld().getWorldBorder().setTransition(diameter);
	}

	/** Starts or changes pre-generation right away in single player; returns the radius it actually uses. */
	int applyPregenerationRadiusNow(int radius)
	{
		ForgeWorld forgeWorld = liveWorld();
		if (forgeWorld == null)
		{
			return radius;
		}
		forgeWorld.getWorldSession().setPregenerationRadius(radius);
		return forgeWorld.getWorldSession().getPregenerationRadius();
	}

	/** Progress of pre-generation for the selected dimension, or null if it isn't running. */
	String pregeneratorStatus()
	{
		if (this.mc == null || this.mc.world == null)
		{
			return null;
		}
		String name = this.selectedDimensionIndex == 0 ? "overworld" : this.selectedDimension.PresetName;
		for (LocalWorld world : OTG.getEngine().getAllWorlds())
		{
			if (world.getName().equals(name) && world.getWorldSession() != null)
			{
				Pregenerator pregenerator = ((ForgeWorldSession) world.getWorldSession()).getPregenerator();
				if (pregenerator.isRunning() && !"Done".equals(pregenerator.preGeneratorProgressStatus))
				{
					String status = "Pre-generating: " + pregenerator.preGeneratorProgress + " " + pregenerator.preGeneratorProgressStatus
						+ "\nRadius " + pregenerator.progressScreenRadius + ", time " + pregenerator.progressScreenElapsedTime
						+ ", about " + pregenerator.progressScreenEstimatedTime + " left.";
					if (pregenerator.getPregenerationRadius() >= 400)
					{
						status += "\nA large radius needs 4 GB of memory or more.";
					}
					return status + "\nRestarting the game afterwards is recommended. The speed is set in OTG.ini.";
				}
			}
		}
		return null;
	}

	private void checkPregenerator()
	{
		if (System.currentTimeMillis() - this.lastPregeneratorCheck < 1000)
		{
			return;
		}
		this.lastPregeneratorCheck = System.currentTimeMillis();
		if ((pregeneratorStatus() != null) != this.pregeneratorShown && !this.panel.hasTextFocus())
		{
			rebuild(true);
		}
	}

	// Adding and removing dimensions

	private void addDimension(String presetName, DimensionConfigGui preset)
	{
		// Use the modpack's settings for this dimension if it has them, otherwise the preset's own.
		DimensionConfig newConfig = null;
		DimensionsConfig modPackConfig = OTG.getEngine().getModPackConfigManager().getModPackConfig(this.mc.world != null
			? OTG.getDimensionsConfig().Overworld.PresetName : this.previousMenu.selectedPreset.getFirst());
		if (modPackConfig != null)
		{
			this.modPackConfigName = modPackConfig.ModPackConfigName;
			this.modPackConfigVersion = modPackConfig.ModPackConfigVersion;
			for (DimensionConfig dimConfig : modPackConfig.Dimensions)
			{
				if (dimConfig.PresetName.equals(presetName))
				{
					newConfig = dimConfig.clone();
					break;
				}
			}
		}
		if (newConfig == null)
		{
			newConfig = new DimensionConfig(preset);
		}
		// In game, the dimension is created when the player presses Create dimensions or Apply.
		newConfig.isNewConfig = this.mc.world != null;
		PortalColors.correctPortalColor(newConfig, this.dimensions);
		this.dimensions.add(newConfig);
		this.selectedDimensionIndex = this.dimensions.size() - 1;
		this.selectedDimension = newConfig;
		this.page = Page.WORLD;
		compareSettingsToOriginal();
	}

	private boolean canRemoveSelected()
	{
		if (this.selectedDimensionIndex <= 0)
		{
			return false;
		}
		if (this.selectedDimension.isNewConfig || !isIngame())
		{
			return true;
		}
		// Only dimensions that aren't loaded can be deleted.
		ForgeWorld forgeWorld = (ForgeWorld) ((ForgeEngine) OTG.getEngine()).getWorld(this.selectedDimension.PresetName);
		return this.mc.isSingleplayer() ? forgeWorld == null : forgeWorld != null && !forgeWorld.isLoadedOnServer;
	}

	private void removeSelected()
	{
		if (!canRemoveSelected())
		{
			return;
		}
		if (!isIngame() || this.selectedDimension.isNewConfig)
		{
			dropSelected();
			return;
		}
		this.mc.displayGuiScreen(new GuiYesNo(this, "Delete the dimension " + this.selectedDimension.PresetName + "?",
			"Its world files are deleted. This can't be undone.", "Delete", "Keep it", CONFIRM_DELETE));
	}

	private void dropSelected()
	{
		this.dimensions.remove(this.selectedDimension);
		int index = Math.min(this.selectedDimensionIndex, this.dimensions.size() - 1);
		this.selectedDimensionIndex = -1;
		this.dimensionsList.selectedIndex = index;
		selectDimensionIndex(index);
		settingChanged();
	}

	// Applying

	private boolean portalColoursAreUnique()
	{
		for (DimensionConfig dimConfig : this.dimensions)
		{
			for (DimensionConfig other : this.dimensions)
			{
				if (other != dimConfig && dimConfig.Settings.PortalColor.equalsIgnoreCase(other.Settings.PortalColor))
				{
					this.mc.displayGuiScreen(new GuiErrorScreen("Two dimensions have the same portal colour",
						"Give " + name(dimConfig) + " and " + name(other) + " different portal colours."));
					return false;
				}
			}
		}
		return true;
	}

	private String name(DimensionConfig dimConfig)
	{
		return dimConfig == this.dimensions.get(0) ? "the overworld" : dimConfig.PresetName;
	}

	private void createWorld()
	{
		if (!portalColoursAreUnique())
		{
			return;
		}
		ArrayList<String> presetNames = new ArrayList<String>();
		for (DimensionConfig dimConfig : this.dimensions)
		{
			presetNames.add(dimConfig.PresetName);
		}
		if (!JEID && !OTG.getEngine().areEnoughBiomeIdsAvailableForPresets(presetNames))
		{
			this.mc.displayGuiScreen(new GuiErrorScreen("Too many biomes", "These presets need more biome IDs than are free. Remove a dimension,"
				+ " or install JustEnoughIDs."));
			return;
		}
		this.mc.displayGuiScreen(new OTGGuiEnterWorldName(this, this.dimensions.get(0).PresetName));
	}

	private void applySingleplayer()
	{
		applyGameRules();
		if (!portalColoursAreUnique())
		{
			return;
		}
		for (DimensionConfig dimConfig : this.dimensions)
		{
			if (!dimConfig.isNewConfig)
			{
				continue;
			}
			ArrayList<String> presetNames = new ArrayList<String>();
			presetNames.add(dimConfig.PresetName);
			if (!JEID && !OTG.getEngine().areEnoughBiomeIdsAvailableForPresets(presetNames))
			{
				this.mc.displayGuiScreen(new GuiErrorScreen("Too many biomes", "There aren't enough free biome IDs for " + dimConfig.PresetName
					+ ". Install JustEnoughIDs to add more dimensions."));
				return;
			}
			dimConfig.isNewConfig = false;
			OTG.IsNewWorldBeingCreated = true;
			boolean created = OTGDimensionManager.createNewDimensionSP(dimConfig, this.mc.getIntegratedServer());
			OTG.IsNewWorldBeingCreated = false;
			if (!created)
			{
				this.mc.displayGuiScreen(new GuiErrorScreen("Dimension ID in use", "Dimension ID " + dimConfig.DimensionId + " is already used. Pick"
					+ " another one for " + dimConfig.PresetName + "."));
				return;
			}
		}
		OTG.getDimensionsConfig().save();
		this.mc.displayGuiScreen(null);
	}

	private void applyMultiplayer()
	{
		ArrayList<DimensionConfig> toUpdate = new ArrayList<DimensionConfig>();
		boolean overworldChanged = false;
		for (int i = 0; i < this.dimensions.size(); i++)
		{
			DimensionConfig dimConfig = this.dimensions.get(i);
			if (dimConfig.isNewConfig)
			{
				dimConfig.isNewConfig = false;
				ClientPacketManager.sendCreateDimensionPacket(dimConfig);
				continue;
			}
			for (DimensionConfig original : this.originalDimensions)
			{
				if (original.PresetName == null ? dimConfig.PresetName == null : original.PresetName.equals(dimConfig.PresetName))
				{
					if (!original.toYamlString().equals(dimConfig.toYamlString()))
					{
						overworldChanged |= i == 0;
						toUpdate.add(dimConfig);
					}
					break;
				}
			}
		}
		if (!toUpdate.isEmpty())
		{
			ClientPacketManager.sendUpdateDimensionSettingsPacket(toUpdate, overworldChanged);
		}
		this.settingsChanged = false;
		rebuild(true);
	}

	/** Leaves the screen: back to the presets, or back to the game (dropping dimensions not created yet). */
	private void close()
	{
		if (!isIngame())
		{
			this.mc.displayGuiScreen(this.previousMenu);
			return;
		}
		if (this.mc.isSingleplayer())
		{
			applyGameRules();
			// Settings already apply in single player; dimensions not created yet are dropped.
			DimensionsConfig dimsConfig = OTG.getDimensionsConfig();
			ArrayList<DimensionConfig> kept = new ArrayList<DimensionConfig>();
			for (DimensionConfig dimConfig : dimsConfig.Dimensions)
			{
				if (!dimConfig.isNewConfig)
				{
					kept.add(dimConfig);
				}
			}
			dimsConfig.Dimensions = kept;
			dimsConfig.save();
		}
		this.mc.displayGuiScreen(null);
	}

	@Override
	public void confirmClicked(boolean ok, int id)
	{
		if (id == CONFIRM_DELETE)
		{
			if (ok)
			{
				if (this.mc.isSingleplayer())
				{
					if (OTGDimensionManager.DeleteDimensionServer(this.selectedDimension.PresetName, this.mc.getIntegratedServer()))
					{
						dropSelected();
					}
				} else {
					ClientPacketManager.sendDeleteDimensionPacket(this.selectedDimension.PresetName);
				}
			}
			this.mc.displayGuiScreen(this);
			return;
		}
		if (id == CONFIRM_WORLD_NAME && ok)
		{
			launchWorld();
		}
	}

	private void launchWorld()
	{
		DimensionConfig overworld = this.dimensions.get(0);
		long seed = new Random().nextLong();
		String seedText = overworld.Seed;
		if (seedText != null && !seedText.isEmpty())
		{
			try
			{
				long parsed = Long.parseLong(seedText);
				if (parsed != 0L)
				{
					seed = parsed;
				}
			}
			catch (NumberFormatException e)
			{
				seed = seedText.hashCode();
			}
		}

		WorldType.byName("OTG").onGUICreateWorldPress();
		boolean hardcore = overworld.GameType.equals("Hardcore");
		GameType gameType = hardcore ? GameType.SURVIVAL : GameType.getByName(overworld.GameType.toLowerCase());
		WorldSettings worldSettings = new WorldSettings(seed, gameType, true, hardcore, WorldType.byName("OTG"));
		worldSettings.setGeneratorOptions(PluginStandardValues.PLUGIN_NAME);
		if (overworld.BonusChest)
		{
			worldSettings.enableBonusChest();
		}
		if (overworld.AllowCheats)
		{
			worldSettings.enableCommands();
		}

		// Never overwrite a world; the name screen doesn't allow it either.
		if (this.mc.getSaveLoader().getWorldInfo(this.worldName) == null)
		{
			DimensionsConfig worldConfig = new DimensionsConfig(new File(this.mc.gameDir.getAbsolutePath() + File.separator + "saves" + File.separator),
				this.worldName);
			worldConfig.ModPackConfigName = this.modPackConfigName;
			worldConfig.ModPackConfigVersion = this.modPackConfigVersion;
			worldConfig.WorldName = this.worldName;
			worldConfig.Overworld = overworld.clone();
			worldConfig.Dimensions = new ArrayList<DimensionConfig>();
			for (int i = 1; i < this.dimensions.size(); i++)
			{
				worldConfig.Dimensions.add(this.dimensions.get(i).clone());
			}
			OTG.setDimensionsConfig(worldConfig);

			ISaveFormat saveFormat = this.mc.getSaveLoader();
			saveFormat.flushCache();
			saveFormat.deleteWorldDirectory(this.worldName);
			OTG.getDimensionsConfig().save();

			OTG.IsNewWorldBeingCreated = true;
			this.mc.launchIntegratedServer(this.worldName, this.worldName, worldSettings);
			OTG.IsNewWorldBeingCreated = false;
		}
	}

	/** In multiplayer, whether anything differs from what the server has. */
	public void compareSettingsToOriginal()
	{
		if (!isIngame() || this.mc == null || this.mc.isSingleplayer())
		{
			return;
		}
		this.settingsChanged = this.dimensions.size() != this.originalDimensions.size();
		for (int i = 0; !this.settingsChanged && i < this.dimensions.size(); i++)
		{
			DimensionConfig dimConfig = this.dimensions.get(i);
			this.settingsChanged = (dimConfig.PresetName != null && dimConfig.isNewConfig)
				|| !dimConfig.toYamlString().equals(this.originalDimensions.get(i).toYamlString());
		}
	}

	private void applyGameRules()
	{
		if (this.mc.world == null)
		{
			return;
		}
		DimensionsConfig dimsConfig = OTG.getDimensionsConfig();
		for (LocalWorld world : ((ForgeEngine) OTG.getEngine()).getAllWorlds())
		{
			if (((ForgeWorld) world).getWorld() != null)
			{
				OTGDimensionManager.ApplyGameRulesToWorld(((ForgeWorld) world).getWorld(), dimsConfig.getDimensionConfig(world.getName()));
			}
		}
	}
}
