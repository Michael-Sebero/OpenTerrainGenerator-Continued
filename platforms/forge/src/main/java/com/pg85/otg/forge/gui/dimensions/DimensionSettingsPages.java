package com.pg85.otg.forge.gui.dimensions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import com.pg85.otg.OTG;
import com.pg85.otg.configuration.dimensions.DimensionConfig;
import com.pg85.otg.configuration.dimensions.DimensionConfigGui;
import com.pg85.otg.configuration.dimensions.DimensionsConfig;
import com.pg85.otg.configuration.dimensions.SettingsEntry;
import com.pg85.otg.configuration.settingType.DoubleSetting;
import com.pg85.otg.configuration.settingType.IntSetting;
import com.pg85.otg.configuration.settingType.Setting;
import com.pg85.otg.configuration.standard.PluginStandardValues;
import com.pg85.otg.configuration.standard.WorldStandardValues;
import com.pg85.otg.forge.ForgeEngine;
import com.pg85.otg.forge.blocks.portal.PortalColors;
import com.pg85.otg.forge.gui.GuiHandler;
import com.pg85.otg.forge.gui.settings.ActionRow;
import com.pg85.otg.forge.gui.settings.ChoiceRow;
import com.pg85.otg.forge.gui.settings.HeaderRow;
import com.pg85.otg.forge.gui.settings.NoteRow;
import com.pg85.otg.forge.gui.settings.PickerRow;
import com.pg85.otg.forge.gui.settings.Row;
import com.pg85.otg.forge.gui.settings.SettingRow;
import com.pg85.otg.forge.gui.settings.TextRow;
import com.pg85.otg.forge.gui.settings.ToggleRow;
import com.pg85.otg.forge.layers.MenuLayers;
import com.pg85.otg.forge.network.client.ClientPacketManager;
import com.pg85.otg.forge.world.ForgeWorld;
import com.pg85.otg.util.helpers.StringHelper;

import net.minecraft.client.Minecraft;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * The settings of one dimension, page by page, as rows for the settings
 * panel. Each setting is defined once here: its label, what it does, how to
 * read and write it, its default, and when it can't be changed.
 */
@SideOnly(Side.CLIENT)
final class DimensionSettingsPages
{
	enum Page
	{
		WORLD("World"), LAYERS("Layers"), GAME_RULES("Game rules"), ADVANCED("Advanced");

		final String title;

		Page(String title)
		{
			this.title = title;
		}
	}

	private static final String NEW_WORLD_ONLY = "This can only be chosen when the world or dimension is created.";
	private static final String OVERWORLD_ONLY = "Only the overworld's value of this rule is used.";
	private static final List<Integer> LAYER_HEIGHTS = Arrays.asList(64, 128, 192, 256);

	private final OTGGuiDimensionList screen;
	private final Minecraft mc;
	private final DimensionConfig dim;
	/** The values Reset goes back to: the modpack's or the preset's. Null if unknown. */
	private final DimensionConfig defaults;
	private final boolean isOverworld;
	private final boolean ingame;

	DimensionSettingsPages(OTGGuiDimensionList screen)
	{
		this.screen = screen;
		this.mc = screen.mc;
		this.dim = screen.selectedDimension;
		this.isOverworld = screen.selectedDimensionIndex == 0;
		this.ingame = this.mc.world != null;
		this.defaults = findDefaults();
	}

	/** Pages this dimension has: a vanilla overworld only has its portal settings. */
	List<Page> pages()
	{
		return this.dim.PresetName == null ? Arrays.asList(Page.WORLD) : Arrays.asList(Page.values());
	}

	private DimensionConfig findDefaults()
	{
		if (this.dim.PresetName == null)
		{
			DimensionsConfig modPack = OTG.getEngine().getModPackConfigManager().getModPackConfig(null);
			return modPack != null ? modPack.Overworld : null;
		}
		String overworldPreset = this.ingame ? OTG.getDimensionsConfig().Overworld.PresetName
			: this.screen.previousMenu != null && this.screen.previousMenu.selectedPreset != null ? this.screen.previousMenu.selectedPreset.getSecond().PresetName : null;
		DimensionsConfig modPack = OTG.getEngine().getModPackConfigManager().getModPackConfig(overworldPreset);
		DimensionConfig fromModPack = modPack != null ? modPack.getDimensionConfig(this.dim.PresetName) : null;
		if (fromModPack != null)
		{
			return fromModPack;
		}
		DimensionConfigGui preset = GuiHandler.GuiPresets.get(this.dim.PresetName);
		return preset != null ? new DimensionConfig(preset) : null;
	}

	List<Row> rows(Page page)
	{
		List<Row> rows = new ArrayList<Row>();
		if (this.screen.isBeingCreatedOnServer())
		{
			rows.add(new NoteRow("The server is creating this dimension..."));
			return rows;
		}
		switch (page)
		{
			case LAYERS:
				addLayers(rows);
				break;
			case GAME_RULES:
				addGameRules(rows);
				break;
			case ADVANCED:
				addAdvanced(rows);
				break;
			default:
				addWorld(rows);
		}
		return rows;
	}

	// Building blocks

	private boolean isNewWorld()
	{
		return !this.ingame || this.dim.isNewConfig;
	}

	private void changed()
	{
		this.screen.settingChanged();
	}

	private <T, R extends SettingRow<T>> R bind(R row, Function<DimensionConfig, T> getter)
	{
		if (this.defaults != null)
		{
			DimensionConfig defaults = this.defaults;
			row.withDefault(() -> getter.apply(defaults));
		}
		return row;
	}

	private ToggleRow toggle(String label, String description, Function<DimensionConfig, Boolean> getter, BiConsumer<DimensionConfig, Boolean> setter)
	{
		return bind(new ToggleRow(label, description, () -> getter.apply(this.dim), value ->
		{
			setter.accept(this.dim, value);
			changed();
		}), getter);
	}

	private TextRow<String> text(String label, String description, Function<DimensionConfig, String> getter, BiConsumer<DimensionConfig, String> setter)
	{
		return bind(TextRow.text(label, description, () -> getter.apply(this.dim), value ->
		{
			setter.accept(this.dim, value);
			changed();
		}), getter);
	}

	private TextRow<Integer> integer(String label, String description, Setting<Integer> range, Function<DimensionConfig, Integer> getter,
		BiConsumer<DimensionConfig, Integer> setter)
	{
		IntSetting limits = (IntSetting) range;
		return bind(TextRow.integer(label, description, () -> getter.apply(this.dim), value ->
		{
			setter.accept(this.dim, value);
			changed();
		}, limits.getMinValue(), limits.getMaxValue()), getter);
	}

	private TextRow<Double> decimal(String label, String description, Setting<Double> range, Function<DimensionConfig, Double> getter,
		BiConsumer<DimensionConfig, Double> setter)
	{
		DoubleSetting limits = (DoubleSetting) range;
		return bind(TextRow.decimal(label, description, () -> getter.apply(this.dim), value ->
		{
			setter.accept(this.dim, value);
			changed();
		}, limits.getMinValue(), limits.getMaxValue()), getter);
	}

	private <T, R extends SettingRow<T>> R newWorldOnly(R row)
	{
		return row.enabledWhen(this::isNewWorld, () -> NEW_WORLD_ONLY);
	}

	private <T, R extends SettingRow<T>> R overworldOnly(R row)
	{
		return row.enabledWhen(() -> this.isOverworld, () -> OVERWORLD_ONLY);
	}

	// World

	private void addWorld(List<Row> rows)
	{
		if (this.ingame && this.mc.isSingleplayer())
		{
			rows.add(new NoteRow("Changes take effect right away and are saved when you leave this screen.", 0xFFA8A8A8));
		}
		if (this.dim.PresetName != null)
		{
			rows.add(new HeaderRow(this.isOverworld ? "World" : "Dimension"));
			if (!this.isOverworld)
			{
				rows.add(new PickerRow("Preset", "The OTG preset this dimension's terrain comes from.", () -> this.dim.PresetName,
					value -> { }, this.screen::openPresetPickerForSelected)
					.enabledWhen(() -> this.dim.isNewConfig || !this.ingame, () -> NEW_WORLD_ONLY));
			}
			rows.add(newWorldOnly(text("Seed", "The seed the terrain is made from. Leave it empty for a random one; words work too.",
				d -> d.Seed, (d, v) -> d.Seed = v)));
			if (!this.isOverworld)
			{
				rows.add(newWorldOnly(bind(TextRow.integer("Dimension ID", "The number other mods and commands use for this dimension. It must not be"
					+ " used by another dimension.", () -> this.dim.DimensionId, value ->
					{
						this.dim.DimensionId = value;
						changed();
					}, -1024, 1024), d -> d.DimensionId)));
			}
			else
			{
				rows.add(newWorldOnly(bind(new ChoiceRow<String>("Game mode", "Survival, Hardcore (one life, always hard) or Creative.",
					() -> this.dim.GameType, this::setGameMode, () -> Arrays.asList("Survival", "Hardcore", "Creative")), d -> d.GameType)));
				rows.add(bind(new ToggleRow("Bonus chest", "A chest with a few starting items next to where you first appear.", () -> this.dim.BonusChest,
					value ->
					{
						this.dim.BonusChest = value;
						changed();
					}), d -> d.BonusChest).enabledWhen(() -> isNewWorld() && "Survival".equals(this.dim.GameType),
						() -> isNewWorld() ? "Only in Survival." : NEW_WORLD_ONLY));
				rows.add(bind(new ToggleRow("Allow cheats", "Lets you use commands such as /gamemode and /tp.", () -> this.dim.AllowCheats, value ->
				{
					this.dim.AllowCheats = value;
					changed();
				}), d -> d.AllowCheats).enabledWhen(() -> isNewWorld() && "Survival".equals(this.dim.GameType),
					() -> !isNewWorld() ? NEW_WORLD_ONLY : "Hardcore".equals(this.dim.GameType) ? "Never in Hardcore." : "Always on in Creative."));
			}

			rows.add(new HeaderRow("Size"));
			rows.add(bind(TextRow.integer("World border radius", "How far the world reaches from spawn, in chunks of 16 blocks. 0 means no border.",
				() -> this.dim.WorldBorderRadiusInChunks, value ->
				{
					this.dim.WorldBorderRadiusInChunks = value;
					this.screen.applyWorldBorderNow(value);
					changed();
				}, ((IntSetting) WorldStandardValues.WORLD_BORDER_RADIUS).getMinValue(), ((IntSetting) WorldStandardValues.WORLD_BORDER_RADIUS).getMaxValue()),
				d -> d.WorldBorderRadiusInChunks));
			rows.add(bind(TextRow.integer("Pre-generation radius", "Generates the terrain around spawn ahead of time, in chunks, so exploring"
				+ " is smoother later. 0 turns it off.", () -> this.dim.PregeneratorRadiusInChunks, value ->
				{
					this.dim.PregeneratorRadiusInChunks = this.screen.applyPregenerationRadiusNow(value);
					changed();
				}, ((IntSetting) WorldStandardValues.PREGENERATION_RADIUS).getMinValue(), ((IntSetting) WorldStandardValues.PREGENERATION_RADIUS).getMaxValue()),
				d -> d.PregeneratorRadiusInChunks));
			if (this.screen.pregeneratorStatus() != null)
			{
				rows.add(new NoteRow(() ->
				{
					String status = this.screen.pregeneratorStatus();
					return status != null ? status : "Pre-generation finished.";
				}, 0xFF55FF55));
			}
		}

		rows.add(new HeaderRow(this.isOverworld ? "Portals to the overworld" : "Portal to this dimension"));
		rows.add(text("Portal frame blocks", "The blocks a portal frame to this dimension can be built from, separated by commas, such as"
			+ " DIRT, STONE.", d -> StringHelper.join(d.Settings.DimensionPortalMaterials, ", "),
			(d, v) -> d.Settings.DimensionPortalMaterials = v.replace(" ", "").split(",")));
		rows.add(new ChoiceRow<String>("Portal colour", "The colour of the portal. Each dimension needs its own.", () -> this.dim.Settings.PortalColor,
			value ->
			{
				this.dim.Settings.PortalColor = value;
				changed();
			}, value -> PortalColors.getNextFreePortalColor(value, this.screen.dimensions, true), this::previousFreePortalColor)
			.formattedAs(DimensionSettingsPages::colourName));
		rows.add(text("Portal particles", "The particles around the portal, such as portal or smoke.", d -> d.Settings.PortalParticleType,
			(d, v) -> d.Settings.PortalParticleType = v));
		rows.add(text("Portal mob", "A mob that sometimes comes out of the portal, such as zombie_pigman. Leave empty for none.",
			d -> d.Settings.PortalMobType, (d, v) -> d.Settings.PortalMobType = v));
		rows.add(integer("Portal mob chance", "How rarely the portal mob comes out: higher is rarer.", WorldStandardValues.PORTAL_MOB_SPAWN_CHANCE,
			d -> d.Settings.PortalMobSpawnChance, (d, v) -> d.Settings.PortalMobSpawnChance = v));

		if (this.ingame && !this.dim.isNewConfig && !this.screen.isCurrentWorld())
		{
			rows.add(new HeaderRow("Travel"));
			rows.add(new ActionRow("Teleport here", "Takes you to this dimension.", () ->
			{
				ClientPacketManager.sendTeleportPlayerPacket(this.isOverworld ? "overworld" : this.dim.PresetName);
				this.mc.displayGuiScreen(null);
			}));
		}
	}

	private void setGameMode(String mode)
	{
		this.dim.GameType = mode;
		if (mode.equals("Hardcore"))
		{
			this.dim.AllowCheats = false;
			this.dim.BonusChest = false;
		}
		else if (mode.equals("Creative"))
		{
			this.dim.AllowCheats = true;
			this.dim.BonusChest = false;
		}
		changed();
	}

	private String previousFreePortalColor(String current)
	{
		List<String> colours = PortalColors.portalColors;
		int index = Math.max(0, colours.indexOf(current.toLowerCase()));
		for (int i = 1; i <= colours.size(); i++)
		{
			String candidate = colours.get((index - i + colours.size() * 2) % colours.size());
			boolean used = false;
			for (DimensionConfig other : this.screen.dimensions)
			{
				used |= other != this.dim && other.Settings.PortalColor.equalsIgnoreCase(candidate);
			}
			if (!used)
			{
				return candidate;
			}
		}
		return current;
	}

	/** crystalblue and lightgreen become Crystal blue and Light green. */
	private static String colourName(String colour)
	{
		if (colour == null || colour.isEmpty())
		{
			return "";
		}
		String spaced = colour.toLowerCase().replaceAll("^(crystal|dark|light)(.+)$", "$1 $2");
		return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
	}

	// Layers

	private void addLayers(List<Row> rows)
	{
		rows.add(new NoteRow("Optional: stack up to three dimensions in one world, as a top, middle and bottom layer. You can see each layer from"
			+ " the next, and dig, build or fall from one into another. Leave everything as it is and the world generates normally."));
		rows.add(new HeaderRow("Layers, top to bottom"));
		rows.add(layerPicker("Top layer", "The dimension stacked on top, such as a sky dimension.", "None", "No top layer",
			() -> this.dim.Settings.LayerAbove, value -> this.dim.Settings.LayerAbove = value));
		rows.add(layerHeight("Top layer height", "How many blocks high the top layer is.", "top", () -> this.dim.Settings.LayerAbove,
			() -> this.dim.Settings.LayerAboveHeight, value -> this.dim.Settings.LayerAboveHeight = value,
			() -> this.dim.Settings.LayerBelow, () -> this.dim.Settings.LayerBelowHeight));
		rows.add(layerPicker("Middle layer", "The main layer, where players spawn. It gets the height the top and bottom layers leave, at least "
			+ MenuLayers.MIN_SELF_HEIGHT + " blocks.", "This world", "The terrain of " + this.dim.PresetName,
			() -> this.dim.Settings.LayerMiddle, value -> this.dim.Settings.LayerMiddle = value)
			.formattedAs(value -> value == null || value.trim().isEmpty() ? "This world" : OTGGuiDimensionPicker.describe(value)));
		rows.add(layerPicker("Bottom layer", "The dimension underneath, such as the Nether.", "None", "No bottom layer",
			() -> this.dim.Settings.LayerBelow, value -> this.dim.Settings.LayerBelow = value));
		rows.add(layerHeight("Bottom layer height", "How many blocks deep the bottom layer is.", "bottom", () -> this.dim.Settings.LayerBelow,
			() -> this.dim.Settings.LayerBelowHeight, value -> this.dim.Settings.LayerBelowHeight = value,
			() -> this.dim.Settings.LayerAbove, () -> this.dim.Settings.LayerAboveHeight));

		rows.add(new HeaderRow("Between layers"));
		rows.add(betweenLayers(bind(new ToggleRow("Dig between layers", "Replaces the bedrock between layers with stone, netherrack or end stone,"
			+ " so you can dig from one layer into the next. The very bottom of the world keeps its bedrock.", () -> this.dim.Settings.LayerDigThrough,
			value ->
			{
				this.dim.Settings.LayerDigThrough = value;
				changed();
			}), d -> d.Settings.LayerDigThrough)));
		rows.add(betweenLayers(bind(new ToggleRow("Natural holes", "Large round holes here and there lead down from each layer into the one"
			+ " below it.", () -> this.dim.Settings.LayerHoles, value ->
			{
				this.dim.Settings.LayerHoles = value;
				changed();
			}), d -> d.Settings.LayerHoles)));

		rows.add(new HeaderRow("Result"));
		rows.add(new NoteRow(this::layerSummary, 0xFFFFFFFF));
		if (!isNewWorld())
		{
			rows.add(new NoteRow(LAYERS_LOCKED, 0xFFFF7777));
		}
	}

	private static final String LAYERS_LOCKED = "Layers can only be chosen when the world or dimension is created.";

	private static boolean isSet(String source)
	{
		return source != null && !source.trim().isEmpty();
	}

	/** True if a top or bottom layer is chosen, so there is something between layers. */
	private boolean isStacked()
	{
		return isSet(this.dim.Settings.LayerAbove) || isSet(this.dim.Settings.LayerBelow);
	}

	private <T, R extends SettingRow<T>> R betweenLayers(R row)
	{
		return row.enabledWhen(() -> isNewWorld() && isStacked(), () -> !isNewWorld() ? LAYERS_LOCKED : "Choose a top or bottom layer first.");
	}

	private PickerRow layerPicker(String label, String description, String emptyName, String emptyDetail, Supplier<String> getter,
		Consumer<String> setter)
	{
		String title = label + " of " + (this.isOverworld ? "your world" : this.dim.PresetName);
		PickerRow row = new PickerRow(label, description + " Click to choose from vanilla dimensions, modded dimensions and world types, and"
			+ " OTG presets (including your own).", getter, value ->
			{
				setter.accept(value);
				changed();
			}, () -> this.mc.displayGuiScreen(new OTGGuiDimensionPicker(this.screen, title, getter.get(), this.dim.PresetName, emptyName,
				emptyDetail, value ->
				{
					setter.accept(value);
					changed();
				})));
		row.formattedAs(value -> isSet(value) ? OTGGuiDimensionPicker.describe(value) : emptyName);
		// Reset clears the choice.
		row.withDefault(() -> "");
		return row.enabledWhen(this::isNewWorld, () -> LAYERS_LOCKED);
	}

	private ChoiceRow<Integer> layerHeight(String label, String description, String which, Supplier<String> source, Supplier<Integer> getter,
		Consumer<Integer> setter, Supplier<String> otherSource, Supplier<Integer> otherHeight)
	{
		ChoiceRow<Integer> row = new ChoiceRow<Integer>(label, description, () -> MenuLayers.sectionHeight(getter.get()), value ->
		{
			setter.accept(value);
			changed();
		}, () ->
		{
			// The middle layer keeps at least MIN_SELF_HEIGHT blocks.
			int other = isSet(otherSource.get()) ? MenuLayers.sectionHeight(otherHeight.get()) : 0;
			List<Integer> options = new ArrayList<Integer>();
			for (int height : LAYER_HEIGHTS)
			{
				if (height + other <= PluginStandardValues.WORLD_HEIGHT - MenuLayers.MIN_SELF_HEIGHT)
				{
					options.add(height);
				}
			}
			return options;
		});
		row.formattedAs(value -> value + " blocks");
		row.withDefault(() -> 128);
		return row.enabledWhen(() -> isNewWorld() && isSet(source.get()), () -> !isNewWorld() ? LAYERS_LOCKED : "Choose a " + which + " layer first.");
	}

	private String summaryKey;
	private String summary;

	/** The layers as they will be, top to bottom; worked out again only when a layer setting changes. */
	private String layerSummary()
	{
		SettingsEntry settings = this.dim.Settings;
		String key = settings.LayerAbove + "|" + settings.LayerAboveHeight + "|" + settings.LayerMiddle + "|" + settings.LayerBelow + "|"
			+ settings.LayerBelowHeight;
		if (key.equals(this.summaryKey))
		{
			return this.summary;
		}
		this.summaryKey = key;
		if (!settings.hasLayers())
		{
			this.summary = "No layers: the world generates normally.";
			return this.summary;
		}
		List<List<String>> layers = MenuLayers.build(settings);
		StringBuilder text = new StringBuilder();
		for (int i = layers.size() - 1; i >= 0; i--)
		{
			List<String> layer = layers.get(i);
			String name = layer.get(0).equals("Self") ? "This world (" + this.dim.PresetName + ")" : OTGGuiDimensionPicker.describe(layer.get(0));
			// Layers are built bottom to top; the middle one is where players spawn.
			String position = layer.contains("Spawn") ? "Middle" : i == 0 ? "Bottom" : "Top";
			text.append(position).append(": ").append(name).append(TextFormatting.GRAY).append("  y ").append(layer.get(1)).append(" to ")
				.append(layer.get(2)).append(TextFormatting.RESET);
			if (position.equals("Middle"))
			{
				text.append(TextFormatting.GREEN).append("  (spawn)").append(TextFormatting.RESET);
			}
			if (i > 0)
			{
				text.append("\n");
			}
		}
		this.summary = text.toString();
		return this.summary;
	}

	// Game rules

	private void addGameRules(List<Row> rows)
	{
		rows.add(new NoteRow("/gamerule, /time and /weather only change the overworld. Use /otg time and /otg weather in OTG dimensions.",
			0xFFA8A8A8));
		rows.add(new HeaderRow("Players"));
		rows.add(toggle("Keep inventory", "Players keep their items and experience when they die.", d -> d.GameRules.KeepInventory,
			(d, v) -> d.GameRules.KeepInventory = v));
		rows.add(toggle("Natural regeneration", "Players heal over time when they aren't hungry.", d -> d.GameRules.NaturalRegeneration,
			(d, v) -> d.GameRules.NaturalRegeneration = v));
		rows.add(toggle("Death messages", "A message in chat when a player dies.", d -> d.GameRules.ShowDeathMessages,
			(d, v) -> d.GameRules.ShowDeathMessages = v));
		rows.add(integer("Spawn radius", "How far from the spawn point players may appear when they join or respawn, in blocks.",
			WorldStandardValues.SpawnRadius, d -> d.GameRules.SpawnRadius, (d, v) -> d.GameRules.SpawnRadius = v));
		rows.add(toggle("Limited crafting", "Players can only craft recipes they have unlocked.", d -> d.GameRules.DoLimitedCrafting,
			(d, v) -> d.GameRules.DoLimitedCrafting = v));
		rows.add(toggle("Spectators load terrain", "Players in spectator mode make new terrain generate.", d -> d.GameRules.SpectatorsGenerateChunks,
			(d, v) -> d.GameRules.SpectatorsGenerateChunks = v));
		rows.add(toggle("Skip elytra speed check", "The server doesn't check how fast players fly with an elytra.",
			d -> d.GameRules.DisableElytraMovementCheck, (d, v) -> d.GameRules.DisableElytraMovementCheck = v));
		rows.add(toggle("Reduced debug info", "The F3 screen shows less, such as no coordinates.", d -> d.GameRules.ReducedDebugInfo,
			(d, v) -> d.GameRules.ReducedDebugInfo = v));

		rows.add(new HeaderRow("World"));
		rows.add(toggle("Daylight cycle", "Time passes. When off, it stays the same time of day.", d -> d.GameRules.DoDaylightCycle,
			(d, v) -> d.GameRules.DoDaylightCycle = v));
		rows.add(toggle("Weather changes", "Rain and thunderstorms come and go.", d -> d.GameRules.DoWeatherCycle, (d, v) -> d.GameRules.DoWeatherCycle = v));
		rows.add(toggle("Fire spreads", "Fire spreads to nearby blocks and burns out.", d -> d.GameRules.DoFireTick, (d, v) -> d.GameRules.DoFireTick = v));
		rows.add(integer("Random tick speed", "How fast crops grow, leaves decay and similar things happen. 3 is normal, 0 stops them.",
			WorldStandardValues.RandomTickSpeed, d -> d.GameRules.RandomTickSpeed, (d, v) -> d.GameRules.RandomTickSpeed = v));
		rows.add(toggle("Block drops", "Broken blocks drop as items.", d -> d.GameRules.DoTileDrops, (d, v) -> d.GameRules.DoTileDrops = v));

		rows.add(new HeaderRow("Mobs"));
		rows.add(toggle("Mob spawning", "Mobs appear on their own.", d -> d.GameRules.DoMobSpawning, (d, v) -> d.GameRules.DoMobSpawning = v));
		rows.add(toggle("Mob loot", "Mobs drop items when killed.", d -> d.GameRules.DoMobLoot, (d, v) -> d.GameRules.DoMobLoot = v));
		rows.add(toggle("Mob griefing", "Creepers, Endermen and other mobs can change blocks, and villagers can farm.", d -> d.GameRules.MobGriefing,
			(d, v) -> d.GameRules.MobGriefing = v));
		rows.add(toggle("Entity drops", "Minecarts, boats, item frames and the like drop as items when broken.", d -> d.GameRules.DoEntityDrops,
			(d, v) -> d.GameRules.DoEntityDrops = v));
		rows.add(integer("Entity cramming limit", "How many mobs can be squeezed together before they start taking damage. 0 turns it off.",
			WorldStandardValues.MaxEntityCramming, d -> d.GameRules.MaxEntityCramming, (d, v) -> d.GameRules.MaxEntityCramming = v));

		rows.add(new HeaderRow("Commands"));
		rows.add(overworldOnly(toggle("Command feedback", "Commands reply in chat.", d -> d.GameRules.SendCommandFeedback,
			(d, v) -> d.GameRules.SendCommandFeedback = v)));
		rows.add(overworldOnly(toggle("Command block output", "Command blocks tell operators in chat what they did.", d -> d.GameRules.CommandBlockOutput,
			(d, v) -> d.GameRules.CommandBlockOutput = v)));
		rows.add(overworldOnly(toggle("Log admin commands", "Commands run by operators are shown to other operators and saved in the log.",
			d -> d.GameRules.LogAdminCommands, (d, v) -> d.GameRules.LogAdminCommands = v)));
		rows.add(overworldOnly(integer("Command chain limit", "How many command blocks a chain can run in one tick.",
			WorldStandardValues.MaxCommandChainLength, d -> d.GameRules.MaxCommandChainLength, (d, v) -> d.GameRules.MaxCommandChainLength = v)));
		rows.add(overworldOnly(toggle("Game loop function", "Runs the world's game loop function every tick.", d -> d.GameRules.GameLoopFunction,
			(d, v) -> d.GameRules.GameLoopFunction = v)));
	}

	// Advanced

	private void addAdvanced(List<Row> rows)
	{
		rows.add(new HeaderRow("Building"));
		rows.add(toggle("Players can break blocks", "When off, nobody can break blocks here, as in adventure maps.",
			d -> d.Settings.PlayersCanBreakBlocks, (d, v) -> d.Settings.PlayersCanBreakBlocks = v));
		rows.add(toggle("Players can place blocks", "When off, nobody can place blocks here.", d -> d.Settings.PlayersCanPlaceBlocks,
			(d, v) -> d.Settings.PlayersCanPlaceBlocks = v));
		rows.add(toggle("Explosions break blocks", "When off, explosions hurt but leave the terrain alone.", d -> d.Settings.ExplosionsCanBreakBlocks,
			(d, v) -> d.Settings.ExplosionsCanBreakBlocks = v));

		rows.add(new HeaderRow("Spawning and respawning"));
		rows.add(toggle("Players can respawn here", "When off, players who die here respawn in the respawn dimension.", d -> d.Settings.CanRespawnHere,
			(d, v) -> d.Settings.CanRespawnHere = v));
		rows.add(integer("Respawn dimension", "The dimension ID players respawn in when they can't respawn here. 0 is the overworld.",
			WorldStandardValues.RESPAWN_DIMENSION, d -> d.Settings.RespawnDimension, (d, v) -> d.Settings.RespawnDimension = v));
		rows.add(toggle("Fixed spawn point", "Players arrive at the spawn point below instead of one chosen by the game.", d -> d.Settings.SpawnPointSet,
			(d, v) -> d.Settings.SpawnPointSet = v));
		rows.add(spawnCoordinate("Spawn point X", WorldStandardValues.SPAWN_POINT_X, d -> d.Settings.SpawnPointX, (d, v) -> d.Settings.SpawnPointX = v));
		rows.add(spawnCoordinate("Spawn point Y", WorldStandardValues.SPAWN_POINT_Y, d -> d.Settings.SpawnPointY, (d, v) -> d.Settings.SpawnPointY = v));
		rows.add(spawnCoordinate("Spawn point Z", WorldStandardValues.SPAWN_POINT_Z, d -> d.Settings.SpawnPointZ, (d, v) -> d.Settings.SpawnPointZ = v));
		rows.add(toggle("Portals lead to spawn", "Portals and teleports into this dimension always arrive at its spawn point.",
			d -> d.Settings.TeleportToSpawnOnly, (d, v) -> d.Settings.TeleportToSpawnOnly = v));

		rows.add(new HeaderRow("Messages and items"));
		rows.add(text("Welcome message", "Shown to players arriving here. Leave empty for none.", d -> d.Settings.WelcomeMessage,
			(d, v) -> d.Settings.WelcomeMessage = v));
		rows.add(text("Leaving message", "Shown to players leaving. Leave empty for none.", d -> d.Settings.DepartMessage,
			(d, v) -> d.Settings.DepartMessage = v));
		String items = " Items are written as name and count, separated by commas, such as minecraft:torch 16, minecraft:bread 4.";
		rows.add(text("Items given on arrival", "Given to players when they arrive." + items, d -> d.Settings.ItemsToAddOnJoinDimension,
			(d, v) -> d.Settings.ItemsToAddOnJoinDimension = v));
		rows.add(text("Items taken on arrival", "Taken from players when they arrive." + items, d -> d.Settings.ItemsToRemoveOnJoinDimension,
			(d, v) -> d.Settings.ItemsToRemoveOnJoinDimension = v));
		rows.add(text("Items given on leaving", "Given to players when they leave." + items, d -> d.Settings.ItemsToAddOnLeaveDimension,
			(d, v) -> d.Settings.ItemsToAddOnLeaveDimension = v));
		rows.add(text("Items taken on leaving", "Taken from players when they leave." + items, d -> d.Settings.ItemsToRemoveOnLeaveDimension,
			(d, v) -> d.Settings.ItemsToRemoveOnLeaveDimension = v));
		rows.add(text("Items given on respawn", "Given to players when they respawn here." + items, d -> d.Settings.ItemsToAddOnRespawn,
			(d, v) -> d.Settings.ItemsToAddOnRespawn = v));

		rows.add(new HeaderRow("Sky and light"));
		rows.add(newWorldOnly(toggle("Sunlight", "The sky lights the terrain. When off it is always dark, as in the Nether.", d -> d.Settings.HasSkyLight,
			(d, v) -> d.Settings.HasSkyLight = v)));
		rows.add(toggle("Always night", "The sky always looks like night.", d -> d.Settings.IsNightWorld, (d, v) -> d.Settings.IsNightWorld = v));
		rows.add(toggle("Coloured sky", "The sky takes the colour of the biome.", d -> d.Settings.IsSkyColored, (d, v) -> d.Settings.IsSkyColored = v));
		rows.add(integer("Cloud height", "The height the clouds float at.", WorldStandardValues.CloudHeight, d -> d.Settings.CloudHeight,
			(d, v) -> d.Settings.CloudHeight = v));

		rows.add(new HeaderRow("Weather and fog"));
		rows.add(toggle("Lightning", "Lightning strikes during thunderstorms.", d -> d.Settings.CanDoLightning, (d, v) -> d.Settings.CanDoLightning = v));
		rows.add(toggle("Rain, snow and ice", "Rain and snow fall, snow settles and water freezes.", d -> d.Settings.CanDoRainSnowIce,
			(d, v) -> d.Settings.CanDoRainSnowIce = v));
		rows.add(toggle("Thick fog", "Thick fog all around, as in the Nether.", d -> d.Settings.DoesXZShowFog, (d, v) -> d.Settings.DoesXZShowFog = v));
		rows.add(toggle("Custom fog colour", "Uses the fog colour below instead of the biome's.", d -> d.Settings.UseCustomFogColor,
			(d, v) -> d.Settings.UseCustomFogColor = v));
		rows.add(fogColour("Fog red", WorldStandardValues.FogColorRed, d -> d.Settings.FogColorRed, (d, v) -> d.Settings.FogColorRed = v));
		rows.add(fogColour("Fog green", WorldStandardValues.FogColorGreen, d -> d.Settings.FogColorGreen, (d, v) -> d.Settings.FogColorGreen = v));
		rows.add(fogColour("Fog blue", WorldStandardValues.FogColorBlue, d -> d.Settings.FogColorBlue, (d, v) -> d.Settings.FogColorBlue = v));
		rows.add(decimal("Void fog", "How quickly fog gets thicker near the bottom of the world. 0 turns it off.", WorldStandardValues.VoidFogYFactor,
			d -> d.Settings.VoidFogYFactor, (d, v) -> d.Settings.VoidFogYFactor = v));

		rows.add(new HeaderRow("Movement"));
		rows.add(decimal("Gravity", "How strongly things fall. 1 is normal; lower makes jumps higher and falls slower.", WorldStandardValues.GravityFactor,
			d -> d.Settings.GravityFactor, (d, v) -> d.Settings.GravityFactor = v));
		rows.add(integer("Travel distance scale", "How far one block here counts as when travelling by portal. The Nether uses 8.",
			WorldStandardValues.MOVEMENT_FACTOR, d -> d.Settings.MovementFactor, (d, v) -> d.Settings.MovementFactor = v));
		rows.add(toggle("Water evaporates", "Water poured out disappears in a puff of steam, as in the Nether.", d -> d.Settings.DoesWaterVaporize,
			(d, v) -> d.Settings.DoesWaterVaporize = v));
		rows.add(toggle("Maps spin", "Maps and compasses spin instead of working, as in the Nether.", d -> d.Settings.ShouldMapSpin,
			(d, v) -> d.Settings.ShouldMapSpin = v));

		rows.add(new HeaderRow("Technical"));
		rows.add(newWorldOnly(toggle("Unload when empty", "Unloads this dimension when no players are in it, to save memory.",
			d -> d.Settings.CanDropChunk, (d, v) -> d.Settings.CanDropChunk = v)));
		rows.add(newWorldOnly(toggle("Surface world", "Treated as an overworld by the game: beds work, and so on.", d -> d.Settings.IsSurfaceWorld,
			(d, v) -> d.Settings.IsSurfaceWorld = v)));
		rows.add(newWorldOnly(toggle("BO4 structures (OTG+)", "Uses BO4 structures, which can be large and detailed and spawned with /otg spawn."
			+ " Only turn this on if the preset is made for BO4.", d -> d.Settings.IsOTGPlus, (d, v) -> d.Settings.IsOTGPlus = v)));
	}

	private TextRow<Integer> spawnCoordinate(String label, Setting<Integer> range, Function<DimensionConfig, Integer> getter,
		BiConsumer<DimensionConfig, Integer> setter)
	{
		return integer(label, "Used when Fixed spawn point is on.", range, getter, setter)
			.enabledWhen(() -> this.dim.Settings.SpawnPointSet, () -> "Turn on Fixed spawn point first.");
	}

	private TextRow<Double> fogColour(String label, Setting<Double> range, Function<DimensionConfig, Double> getter, BiConsumer<DimensionConfig, Double> setter)
	{
		return decimal(label, "Part of the fog colour, from 0 to 1. Used when Custom fog colour is on.", range, getter, setter)
			.enabledWhen(() -> this.dim.Settings.UseCustomFogColor, () -> "Turn on Custom fog colour first.");
	}

	static ForgeWorld findWorld(String name)
	{
		ForgeEngine engine = (ForgeEngine) OTG.getEngine();
		ForgeWorld world = (ForgeWorld) engine.getWorld(name);
		return world != null ? world : (ForgeWorld) engine.getUnloadedWorld(name);
	}
}
