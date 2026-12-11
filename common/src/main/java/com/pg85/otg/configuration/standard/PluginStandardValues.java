package com.pg85.otg.configuration.standard;

import com.pg85.otg.configuration.PluginConfig.LogLevels;
import com.pg85.otg.configuration.settingType.Setting;
import com.pg85.otg.configuration.settingType.Settings;

public class PluginStandardValues extends Settings
{   
	// Files
	
    // Main Plugin Config
    public static final String PluginConfigFilename = "OTG.ini";
    
    // Folders
    
    public static final String BiomeConfigDirectoryName = "GlobalBiomes";
    public static final String BO_DirectoryName = "GlobalObjects";
    public static final String PresetsDirectoryName = "worlds";
    
    // Network
    
    public static final String ChannelName = "OpenTerrainGenerator";
    public static final int ProtocolVersion = 6;
    
    // Plugin Defaults
    
    public static final Setting<LogLevels> LogLevel = enumSetting("LogLevel", LogLevels.Standard);
    public static final String PLUGIN_NAME = "OpenTerrainGenerator";
    public static final String PLUGIN_NAME_SHORT = "OTG";
    public static final Setting<Boolean> SPAWN_LOG = booleanSetting("SpawnLog", false);
    public static final Setting<Boolean> DEVELOPER_MODE = booleanSetting("DeveloperMode", false);
    public static final Setting<Integer> PREGENERATOR_MAX_CHUNKS_PER_TICK = intSetting("PregeneratorMaxChunksPerTick", 5, 1, 10);
	public static final String MOD_ID = "openterraingenerator";

	// TODO: This could be changed by other mods?
	/**
	 * The amount of different block ids that are supported. 4096 on Minecraft. 65535 with NotEnoughId's mod
	 */
	public static final int SUPPORTED_BLOCK_IDS = 65535;//4096; // TODO: Test if this creates lag   

	/**
	 * The world depth that the engine supports. Not the actual depth the
	 * world is capped at. 0 in Minecraft.
	 */
	public static final int WORLD_DEPTH = 0;

	/**
	 * The world height that the engine supports. Not the actual height the
	 * world is capped at, see {@link com.pg85.otg.common.LocalWorld#getWorldHeight()}.
	 * 512, the most Extended Build Height allows. Settings are validated against
	 * this; blocks above the actual height of a world are skipped when placed.
	 */
	public static final int WORLD_HEIGHT = 512;

	/**
	 * The vanilla Minecraft build height, used by worlds that are not extended.
	 */
	public static final int VANILLA_WORLD_HEIGHT = 256;

	/**
	 * For height limits that only filter where something is placed on the
	 * surface (MaxHeight of objects spawned at the highest block, MaxAltitude
	 * of boulders, reeds and surface patches): 255 or 256 was the top of a
	 * vanilla world, so it is read as the top of the world, letting these
	 * spawn on terrain above y=256. Lower values are kept. Limits used to pick
	 * a random height are not passed through this, since raising them would
	 * spread things thinner below y=256.
	 *
	 * @param maxHeight   The configured, inclusive upper limit.
	 * @param worldHeight The world's build height.
	 * @return The inclusive upper limit to use.
	 */
	public static int surfaceMaxHeight(int maxHeight, int worldHeight)
	{
		return maxHeight >= VANILLA_WORLD_HEIGHT - 1 ? Math.max(maxHeight, worldHeight - 1) : maxHeight;
	}
}