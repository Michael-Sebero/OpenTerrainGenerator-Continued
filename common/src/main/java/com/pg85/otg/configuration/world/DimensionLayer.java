package com.pg85.otg.configuration.world;

import java.util.ArrayList;
import java.util.List;

import com.pg85.otg.configuration.ConfigFunction;
import com.pg85.otg.configuration.standard.PluginStandardValues;
import com.pg85.otg.exception.InvalidConfigException;

/**
 * One layer of a stacked world: a slice of another dimension, world type or
 * OTG preset, placed at a height range of this world. All layers generate in
 * the same world, so they can be seen from each other and walked between.
 *
 * <pre>
 * DimensionLayer(Source, MinY, MaxY, SourceY[, Option...])
 * </pre>
 *
 * Source is one of:
 * <ul>
 * <li>{@code Self} - this preset's own terrain;</li>
 * <li>{@code Preset:<name>} - another OTG preset;</li>
 * <li>{@code Dimension:<id or name>} - any registered dimension, vanilla or modded;</li>
 * <li>{@code WorldType:<name>} - an overworld made by a world type (default, amplified, modded types...);</li>
 * <li>{@code Solid:<block>} - a solid fill;</li>
 * <li>{@code Void} - empty space.</li>
 * </ul>
 *
 * Blocks at SourceY..SourceY + (MaxY - MinY) of the source end up at MinY..MaxY
 * of this world. Layers are made of whole 16-block chunk sections, so MinY,
 * MaxY + 1 and MinY - SourceY must be multiples of 16.
 */
public final class DimensionLayer extends ConfigFunction<WorldConfig>
{
	public enum SourceType
	{
		Self, Preset, Dimension, WorldType, Solid, Void
	}

	public static final int SECTION = 16;

	public SourceType sourceType;
	/** Preset name, dimension id or name, world type name or block name. Empty for Self and Void. */
	public String sourceName = "";
	public int minY;
	public int maxY;
	public int sourceY;

	/** Players spawn and respawn in this layer. */
	public boolean spawn = false;
	/** Seed of this layer; null to use the world seed. */
	public Long seed = null;
	/** Openings down into the layer below: average distance between them in chunks, 0 for none. */
	public int openingSpacing = 0;
	public int openingMinRadius = 6;
	public int openingMaxRadius = 14;
	/** Block that replaces the source's bedrock, null to keep it. */
	public String replaceBedrock = null;
	/** Travelling to this layer's dimension (by portal or command) moves the entity to this layer instead. */
	public boolean capturePortals = true;

	public DimensionLayer(WorldConfig config, List<String> args) throws InvalidConfigException
	{
		super(config);
		assureSize(4, args);
		readSource(args.get(0).trim());
		int worldHeight = PluginStandardValues.WORLD_HEIGHT;
		this.minY = readInt(args.get(1), 0, worldHeight - 1);
		this.maxY = readInt(args.get(2), this.minY, worldHeight - 1);
		this.sourceY = readInt(args.get(3), 0, worldHeight - 1);
		if (this.minY % SECTION != 0 || (this.maxY + 1) % SECTION != 0)
		{
			throw new InvalidConfigException("MinY must be a multiple of 16 and MaxY one less than a multiple of 16 (e.g. 0, 127), got "
				+ this.minY + ", " + this.maxY);
		}
		if ((this.minY - this.sourceY) % SECTION != 0)
		{
			throw new InvalidConfigException("MinY - SourceY must be a multiple of 16, got " + this.minY + " - " + this.sourceY);
		}
		if (this.sourceY + getHeight() > worldHeight)
		{
			throw new InvalidConfigException("SourceY + layer height goes above y=" + worldHeight);
		}
		for (int i = 4; i < args.size(); i++)
		{
			readOption(args.get(i).trim());
		}
	}

	private void readSource(String source) throws InvalidConfigException
	{
		int colon = source.indexOf(':');
		String type = colon < 0 ? source : source.substring(0, colon);
		String name = colon < 0 ? "" : source.substring(colon + 1).trim();
		for (SourceType sourceType : SourceType.values())
		{
			if (sourceType.name().equalsIgnoreCase(type))
			{
				this.sourceType = sourceType;
			}
		}
		if (this.sourceType == null)
		{
			throw new InvalidConfigException("Unknown layer source \"" + source + "\". Use Self, Preset:<name>, Dimension:<id or name>,"
				+ " WorldType:<name>, Solid:<block> or Void.");
		}
		boolean needsName = this.sourceType != SourceType.Self && this.sourceType != SourceType.Void;
		if (needsName && name.isEmpty())
		{
			throw new InvalidConfigException("Layer source " + this.sourceType + " needs a name, e.g. " + this.sourceType + ":"
				+ (this.sourceType == SourceType.Dimension ? "-1" : this.sourceType == SourceType.Solid ? "minecraft:stone" : "Default"));
		}
		if (!needsName && !name.isEmpty())
		{
			throw new InvalidConfigException("Layer source " + this.sourceType + " takes no name");
		}
		if (this.sourceType == SourceType.Solid)
		{
			readMaterial(name);
		}
		this.sourceName = name;
	}

	private void readOption(String option) throws InvalidConfigException
	{
		String[] parts = option.split(":");
		String key = parts[0].trim();
		if (key.equalsIgnoreCase("Spawn") && parts.length == 1)
		{
			this.spawn = true;
		}
		else if (key.equalsIgnoreCase("NoPortals") && parts.length == 1)
		{
			this.capturePortals = false;
		}
		else if (key.equalsIgnoreCase("Seed") && parts.length == 2)
		{
			try
			{
				this.seed = Long.parseLong(parts[1].trim());
			}
			catch (NumberFormatException e)
			{
				this.seed = (long) parts[1].trim().hashCode();
			}
		}
		else if (key.equalsIgnoreCase("ReplaceBedrock") && parts.length >= 2)
		{
			// Block names may contain a colon themselves (minecraft:netherrack).
			this.replaceBedrock = option.substring(option.indexOf(':') + 1).trim();
			readMaterial(this.replaceBedrock);
		}
		else if (key.equalsIgnoreCase("Openings") && parts.length == 4)
		{
			this.openingSpacing = readInt(parts[1], 2, 1024);
			this.openingMinRadius = readInt(parts[2], 2, 48);
			this.openingMaxRadius = readInt(parts[3], this.openingMinRadius, 48);
		} else {
			throw new InvalidConfigException("Unknown layer option \"" + option + "\". Use Spawn, NoPortals, Seed:<number>,"
				+ " ReplaceBedrock:<block> or Openings:<spacing>:<min radius>:<max radius>.");
		}
	}

	/** Number of blocks in this layer. */
	public int getHeight()
	{
		return this.maxY - this.minY + 1;
	}

	/** Amount added to a source y to get the y in this world. */
	public int getOffset()
	{
		return this.minY - this.sourceY;
	}

	/** True when this layer generates its own terrain through another generator. */
	public boolean isGenerated()
	{
		return this.sourceType != SourceType.Solid && this.sourceType != SourceType.Void;
	}

	@Override
	public boolean isAnalogousTo(ConfigFunction<WorldConfig> other)
	{
		return other instanceof DimensionLayer && ((DimensionLayer) other).minY == this.minY;
	}

	@Override
	public String toString()
	{
		List<String> parts = new ArrayList<String>();
		parts.add(this.sourceName.isEmpty() ? this.sourceType.name() : this.sourceType.name() + ":" + this.sourceName);
		parts.add(String.valueOf(this.minY));
		parts.add(String.valueOf(this.maxY));
		parts.add(String.valueOf(this.sourceY));
		if (this.spawn)
		{
			parts.add("Spawn");
		}
		if (!this.capturePortals)
		{
			parts.add("NoPortals");
		}
		if (this.seed != null)
		{
			parts.add("Seed:" + this.seed);
		}
		if (this.replaceBedrock != null)
		{
			parts.add("ReplaceBedrock:" + this.replaceBedrock);
		}
		if (this.openingSpacing > 0)
		{
			parts.add("Openings:" + this.openingSpacing + ":" + this.openingMinRadius + ":" + this.openingMaxRadius);
		}
		StringBuilder builder = new StringBuilder("DimensionLayer(");
		for (int i = 0; i < parts.size(); i++)
		{
			builder.append(i == 0 ? "" : ", ").append(parts.get(i));
		}
		return builder.append(")").toString();
	}
}
