package com.pg85.otg.generator.biome.climate;

import java.util.ArrayList;
import java.util.List;

import com.pg85.otg.OTG;
import com.pg85.otg.common.LocalBiome;
import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.configuration.world.WorldConfig;
import com.pg85.otg.logging.LogMarker;

/**
 * Chooses ocean biomes by temperature (DefaultWarmOceanBiome,
 * DefaultLukewarmOceanBiome, DefaultColdOceanBiome), ported from OTG 1.16+.
 * <p>
 * Each ocean spot gets the ocean biome whose BiomeTemperature is closest to
 * the local temperature from the {@link ClimateMap}, measured on the same
 * scale as the preset's land biomes, so oceans are warm next to hot land
 * and cold next to cold land.
 */
public final class OceanTemperatures
{
    private final ClimateMap climate;
    private final ClimateBiomeSelector selector;
    private final boolean continents;
    private final boolean frozenByTemperature;
    private final boolean frozenOcean;
    private final double freezingTemperature;
    private final int frozenOceanId;
    private final int[] oceanIds;
    private final double[] oceanTemperatures;

    /**
     * Creates the ocean temperature map, or returns null when the world uses
     * no temperature-based oceans: a mode other than Climate with none of the
     * warm, lukewarm or cold ocean biomes set.
     */
    public static OceanTemperatures create(LocalWorld world, WorldConfig worldConfig, ClimateMap climate, ClimateBiomeSelector selector,
            boolean climateMode, boolean continents, int defaultOceanId, int defaultFrozenOceanId)
    {
        List<LocalBiome> oceans = new ArrayList<LocalBiome>();
        addOcean(world, worldConfig.defaultWarmOceanBiome, "DefaultWarmOceanBiome", oceans);
        addOcean(world, worldConfig.defaultLukewarmOceanBiome, "DefaultLukewarmOceanBiome", oceans);
        addOcean(world, worldConfig.defaultColdOceanBiome, "DefaultColdOceanBiome", oceans);
        if (oceans.isEmpty() && !climateMode)
        {
            return null;
        }
        return new OceanTemperatures(world, worldConfig, climate, selector, climateMode, continents, defaultOceanId, defaultFrozenOceanId, oceans);
    }

    private static void addOcean(LocalWorld world, String name, String settingName, List<LocalBiome> oceans)
    {
        if (name == null || name.trim().isEmpty())
        {
            return;
        }
        LocalBiome biome = world.getBiomeByNameOrNull(name.trim());
        if (biome == null)
        {
            OTG.log(LogMarker.WARN, "Could not find " + settingName + " \"" + name + "\", ignoring it.");
            return;
        }
        oceans.add(biome);
    }

    private OceanTemperatures(LocalWorld world, WorldConfig worldConfig, ClimateMap climate, ClimateBiomeSelector selector,
            boolean climateMode, boolean continents, int defaultOceanId, int defaultFrozenOceanId, List<LocalBiome> extraOceans)
    {
        this.climate = climate;
        this.selector = selector;
        this.continents = continents;
        this.frozenByTemperature = climateMode;
        this.frozenOcean = worldConfig.frozenOcean;
        this.freezingTemperature = worldConfig.frozenOceanTemperature;
        this.frozenOceanId = defaultFrozenOceanId;

        List<LocalBiome> oceans = new ArrayList<LocalBiome>(extraOceans);
        LocalBiome defaultOcean = world.getBiomeByOTGIdOrNull(defaultOceanId);
        if (defaultOcean != null)
        {
            oceans.add(0, defaultOcean);
        }
        this.oceanIds = new int[oceans.size()];
        this.oceanTemperatures = new double[oceans.size()];
        for (int i = 0; i < oceans.size(); i++)
        {
            this.oceanIds[i] = oceans.get(i).getIds().getOTGBiomeId();
            this.oceanTemperatures[i] = oceans.get(i).getBiomeConfig().biomeTemperature;
        }
    }

    /**
     * Gets the ocean biome for an ocean spot.
     * @param blockX  Block x of the spot.
     * @param blockZ  Block z of the spot.
     * @param iceArea Whether the spot is in an ice area (used outside the Climate modes).
     * @return The OTG biome id.
     */
    public int getOceanBiome(double blockX, double blockZ, boolean iceArea)
    {
        if (!this.frozenByTemperature && iceArea && this.frozenOcean)
        {
            return this.frozenOceanId;
        }
        double[] climateAt = new double[2];
        if (this.continents)
        {
            this.climate.getContinentClimate(blockX, blockZ, climateAt);
        } else {
            this.climate.getClimate(blockX, blockZ, climateAt);
        }
        double temperature = this.selector.toBiomeTemperature(climateAt[0]);
        if (this.frozenByTemperature && this.frozenOcean && temperature <= this.freezingTemperature)
        {
            return this.frozenOceanId;
        }
        int best = this.oceanIds[0];
        double bestDifference = Double.MAX_VALUE;
        for (int i = 0; i < this.oceanIds.length; i++)
        {
            double difference = Math.abs(this.oceanTemperatures[i] - temperature);
            if (difference < bestDifference)
            {
                bestDifference = difference;
                best = this.oceanIds[i];
            }
        }
        return best;
    }
}
