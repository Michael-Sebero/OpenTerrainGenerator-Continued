package com.pg85.otg.generator.resource;

import java.util.List;
import java.util.Random;

import com.pg85.otg.common.LocalMaterialData;
import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.configuration.biome.BiomeConfig;
import com.pg85.otg.configuration.standard.PluginStandardValues;
import com.pg85.otg.exception.InvalidConfigException;
import com.pg85.otg.util.ChunkCoordinate;
import com.pg85.otg.util.helpers.RandomHelper;
import com.pg85.otg.util.materials.MaterialSet;

/**
 * Base of the Scatter and Group vegetation resources, ported from OTG 1.16+.
 * Unlike Plant, they can place plants on floors (caves, under water) and
 * hanging from ceilings, in any environment (air, water, ...).
 * <p>
 * Shared arguments: Plant, VerticalMode, Environment, Frequency, Rarity,
 * MinAltitude, MaxAltitude, then the extra arguments of the resource, then
 * the blocks the plant may grow on (or hang from).
 */
public abstract class VegetationGen extends Resource
{
    /** Where in the column the plant is placed. */
    public enum VerticalMode
    {
        /** On the highest solid block of the column. MinAltitude and MaxAltitude are not used. */
        Surface,
        /** On the first floor below a random height between MinAltitude and MaxAltitude. */
        Floor,
        /** Under the first ceiling above a random height between MinAltitude and MaxAltitude. */
        Ceiling,
        /** At a random height between MinAltitude and MaxAltitude. */
        Random
    }

    /** The kind of block the plant is placed in. */
    public enum Environment
    {
        All, Solid, NonSolid, Liquid, Air;

        boolean contains(LocalMaterialData material)
        {
            if (material == null)
            {
                return false;
            }
            switch (this)
            {
                case Solid: return material.isSolid();
                case NonSolid: return !material.isSolid();
                case Liquid: return material.isLiquid();
                case Air: return material.isEmptyOrAir();
                default: return true;
            }
        }
    }

    protected final PlantType plant;
    protected final VerticalMode verticalMode;
    protected final Environment environment;
    protected final int minAltitude;
    protected final int maxAltitude;
    protected final MaterialSet sourceBlocks;

    protected VegetationGen(BiomeConfig biomeConfig, List<String> args, int sourceBlockIndex) throws InvalidConfigException
    {
        super(biomeConfig);
        assureSize(sourceBlockIndex + 1, args);
        this.plant = PlantType.getPlant(args.get(0));
        // Used by the Forge implementation to fire Forge events.
        this.material = this.plant.getBottomMaterial();
        this.verticalMode = readEnum(VerticalMode.class, args.get(1));
        this.environment = readEnum(Environment.class, args.get(2));
        this.frequency = readInt(args.get(3), 1, 500);
        this.rarity = readRarity(args.get(4));
        this.minAltitude = readInt(args.get(5), PluginStandardValues.WORLD_DEPTH, PluginStandardValues.WORLD_HEIGHT - 1);
        this.maxAltitude = readInt(args.get(6), this.minAltitude, PluginStandardValues.WORLD_HEIGHT - 1);
        this.sourceBlocks = readMaterials(args, sourceBlockIndex);
    }

    private static <E extends Enum<E>> E readEnum(Class<E> type, String value) throws InvalidConfigException
    {
        for (E constant : type.getEnumConstants())
        {
            if (constant.name().equalsIgnoreCase(value.trim()))
            {
                return constant;
            }
        }
        StringBuilder allowed = new StringBuilder();
        for (E constant : type.getEnumConstants())
        {
            allowed.append(allowed.length() == 0 ? "" : ", ").append(constant.name());
        }
        throw new InvalidConfigException("Unknown " + type.getSimpleName() + " \"" + value + "\", use one of: " + allowed);
    }

    @Override
    public int getPriority()
    {
        return -33;
    }

    /** The height to start from in a column: the surface, or a random height in the altitude range. */
    protected int startY(LocalWorld world, Random random, int x, int z, ChunkCoordinate chunkBeingPopulated)
    {
        if (this.verticalMode == VerticalMode.Surface)
        {
            return world.getHighestBlockYAt(x, z, true, false, true, true, true, chunkBeingPopulated);
        }
        return RandomHelper.numberInRange(random, this.minAltitude, this.maxAltitude);
    }

    /** Places one plant, following the vertical mode, environment and source blocks. */
    protected void spawnPlant(LocalWorld world, int x, int y, int z, ChunkCoordinate chunkBeingPopulated)
    {
        if (this.verticalMode == VerticalMode.Floor)
        {
            // Move down through the environment to the floor.
            while (y > PluginStandardValues.WORLD_DEPTH
                && this.environment.contains(world.getMaterial(x, y, z, chunkBeingPopulated))
                && world.getMaterial(x, y - 1, z, chunkBeingPopulated) != null)
            {
                y--;
            }
        }
        else if (this.verticalMode == VerticalMode.Ceiling)
        {
            // Move up through the environment to the ceiling.
            int top = world.getWorldHeight() - 1;
            while (y < top
                && this.environment.contains(world.getMaterial(x, y, z, chunkBeingPopulated))
                && world.getMaterial(x, y + 1, z, chunkBeingPopulated) != null)
            {
                y++;
            }
            if (y >= top)
            {
                return;
            }
        }

        // Plants stand on the source block, or hang below it in Ceiling mode. Two-block plants
        // need room for both halves; hanging, their top half touches the ceiling.
        boolean tall = this.plant.getTopMaterial() != null;
        int plantY = this.verticalMode == VerticalMode.Ceiling ? y - (tall ? 2 : 1) : y + 1;
        int plantTopY = tall ? plantY + 1 : plantY;
        if (y < PluginStandardValues.WORLD_DEPTH || plantY < PluginStandardValues.WORLD_DEPTH || plantTopY >= world.getWorldHeight())
        {
            return;
        }
        LocalMaterialData source = world.getMaterial(x, y, z, chunkBeingPopulated);
        if (source != null
            && this.sourceBlocks.contains(source)
            && this.environment.contains(world.getMaterial(x, plantY, z, chunkBeingPopulated))
            && (!tall || this.environment.contains(world.getMaterial(x, plantTopY, z, chunkBeingPopulated))))
        {
            this.plant.spawn(world, x, plantY, z, chunkBeingPopulated);
        }
    }

    @Override
    protected void spawnInChunk(LocalWorld world, Random random, boolean villageInChunk, ChunkCoordinate chunkCoord)
    {
        this.sourceBlocks.parseForWorld(world);
        super.spawnInChunk(world, random, villageInChunk, chunkCoord);
    }

    protected String commonArgs()
    {
        return this.plant.getName() + "," + this.verticalMode + "," + this.environment + "," + this.frequency + ","
            + this.rarity + "," + this.minAltitude + "," + this.maxAltitude;
    }

    @Override
    public boolean equals(Object other)
    {
        if (!super.equals(other) || getClass() != other.getClass())
        {
            return false;
        }
        VegetationGen compare = (VegetationGen) other;
        return this.plant.equals(compare.plant)
            && this.verticalMode == compare.verticalMode
            && this.environment == compare.environment
            && this.minAltitude == compare.minAltitude
            && this.maxAltitude == compare.maxAltitude
            && this.sourceBlocks.equals(compare.sourceBlocks);
    }

    @Override
    public int hashCode()
    {
        int hash = super.hashCode();
        hash = 31 * hash + this.plant.hashCode();
        hash = 31 * hash + this.verticalMode.hashCode();
        hash = 31 * hash + this.environment.hashCode();
        hash = 31 * hash + this.minAltitude;
        hash = 31 * hash + this.maxAltitude;
        hash = 31 * hash + this.sourceBlocks.hashCode();
        return hash;
    }
}
