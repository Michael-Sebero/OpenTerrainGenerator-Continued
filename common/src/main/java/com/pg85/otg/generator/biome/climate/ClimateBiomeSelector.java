package com.pg85.otg.generator.biome.climate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

import com.pg85.otg.OTG;
import com.pg85.otg.common.LocalBiome;
import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.configuration.biome.BiomeConfig;
import com.pg85.otg.configuration.biome.BiomeGroup;
import com.pg85.otg.configuration.world.WorldConfig;
import com.pg85.otg.logging.LogMarker;

/**
 * Picks land biomes by climate for the Climate and ClimateContinents biome
 * modes, and decides which biomes may border each other.
 * <p>
 * The biomes that can spawn are the ones listed in the world's biome groups.
 * Each is placed in climate space by its BiomeTemperature and BiomeWetness.
 * A climate from the {@link ClimateMap} (0-1 on both axes) is stretched over
 * the range of temperatures and wetnesses these biomes have, so a preset
 * whose coldest biome is at 0.0 and hottest at 2.0 uses its whole range.
 * The biomes closest to that point, within ClimateTolerance of the best
 * fit, are the candidates; one is picked by BiomeRarity.
 */
public final class ClimateBiomeSelector
{
    public static final class Entry
    {
        public final LocalBiome biome;
        public final int id;
        public final double temperature;
        public final double wetness;
        public final int size;
        public final int rarity;

        Entry(LocalBiome biome)
        {
            BiomeConfig config = biome.getBiomeConfig();
            this.biome = biome;
            this.id = biome.getIds().getOTGBiomeId();
            this.temperature = config.biomeTemperature;
            this.wetness = config.biomeWetness;
            this.size = config.biomeSize;
            this.rarity = Math.max(1, config.biomeRarity);
        }
    }

    private final Entry[] entries;
    private final Map<Integer, Entry> entriesById = new LinkedHashMap<Integer, Entry>();
    private final double minTemperature;
    private final double temperatureRange;
    private final double minWetness;
    private final double wetnessRange;
    private final double tolerance;
    private final double maxTemperatureDifference;
    private final double maxWetnessDifference;

    public ClimateBiomeSelector(LocalWorld world, WorldConfig worldConfig)
    {
        List<Entry> list = new ArrayList<Entry>();
        for (BiomeGroup group : worldConfig.biomeGroupManager.getGroups())
        {
            for (String name : group.getBiomeNames())
            {
                LocalBiome biome = world.getBiomeByNameOrNull(name);
                if (biome == null)
                {
                    OTG.log(LogMarker.WARN, "Could not find biome \"" + name + "\" from biome group " + group.getName() + ", ignoring it.");
                    continue;
                }
                if (!this.entriesById.containsKey(biome.getIds().getOTGBiomeId()))
                {
                    Entry entry = new Entry(biome);
                    list.add(entry);
                    this.entriesById.put(entry.id, entry);
                }
            }
        }
        this.entries = list.toArray(new Entry[0]);

        double minT = Double.MAX_VALUE, maxT = -Double.MAX_VALUE, minW = Double.MAX_VALUE, maxW = -Double.MAX_VALUE;
        for (Entry entry : this.entries)
        {
            minT = Math.min(minT, entry.temperature);
            maxT = Math.max(maxT, entry.temperature);
            minW = Math.min(minW, entry.wetness);
            maxW = Math.max(maxW, entry.wetness);
        }
        if (this.entries.length == 0)
        {
            minT = 0; maxT = 1; minW = 0; maxW = 1;
        }
        this.minTemperature = minT;
        this.temperatureRange = maxT - minT > 0 ? maxT - minT : 1;
        this.minWetness = minW;
        this.wetnessRange = maxW - minW > 0 ? maxW - minW : 1;

        this.tolerance = worldConfig.climateTolerance;
        this.maxTemperatureDifference = worldConfig.maxTemperatureDifference;
        this.maxWetnessDifference = worldConfig.maxWetnessDifference;
    }

    /**
     * Logs a warning for each biome whose climate is so far from all other
     * biomes that it can never border one within MaxTemperatureDifference and
     * MaxWetnessDifference. Such a biome will always break the limits where
     * it meets other biomes.
     */
    public void warnAboutIsolatedBiomes()
    {
        if (this.entries.length < 2)
        {
            return;
        }
        for (Entry entry : this.entries)
        {
            boolean hasNeighbour = false;
            for (Entry other : this.entries)
            {
                if (other != entry && excess(entry, other) == 0)
                {
                    hasNeighbour = true;
                    break;
                }
            }
            if (!hasNeighbour)
            {
                OTG.log(LogMarker.WARN, "Biome \"" + entry.biome.getName() + "\" (BiomeTemperature " + entry.temperature
                    + ", BiomeWetness " + entry.wetness + ") is too different from every other biome to border one within"
                    + " MaxTemperatureDifference " + this.maxTemperatureDifference + " and MaxWetnessDifference "
                    + this.maxWetnessDifference + ". Raise those settings or add biomes with a climate in between.");
            }
        }
    }

    public boolean isEmpty()
    {
        return this.entries.length == 0;
    }

    /** The largest BiomeSize of any biome, so the last layer that has to place biomes. */
    public int getMaxBiomeSize()
    {
        int max = 0;
        for (Entry entry : this.entries)
        {
            max = Math.max(max, entry.size);
        }
        return max;
    }

    public Entry getEntry(int index)
    {
        return this.entries[index];
    }

    /** Converts a 0-1 climate temperature to a BiomeTemperature for this preset. */
    public double toBiomeTemperature(double temperature01)
    {
        return this.minTemperature + temperature01 * this.temperatureRange;
    }

    private double distance(Entry entry, double temperature01, double wetness01)
    {
        double dt = (entry.temperature - this.minTemperature) / this.temperatureRange - temperature01;
        double dw = (entry.wetness - this.minWetness) / this.wetnessRange - wetness01;
        return Math.sqrt(dt * dt + dw * dw);
    }

    /**
     * Picks a biome for a climate.
     * @param temperature01 Climate temperature, 0-1.
     * @param wetness01     Climate wetness, 0-1.
     * @param depth         The biome layer being generated. Biomes whose BiomeSize is below this were
     *                      placed in earlier layers and are skipped; a biome is placed only in the layer
     *                      matching its BiomeSize, so it gets the size it asks for.
     * @param last          Whether this is the last layer: then every biome is a candidate and is placed.
     * @param nextInt       Random source of the calling layer, returning 0 to n-1 for n.
     * @return The index of the biome, or -1 to leave the spot for a smaller biome in a later layer.
     */
    public int choose(double temperature01, double wetness01, int depth, boolean last, IntUnaryOperator nextInt)
    {
        double[] distances = new double[this.entries.length];
        double best = Double.MAX_VALUE;
        for (int i = 0; i < this.entries.length; i++)
        {
            if (last || this.entries[i].size >= depth)
            {
                distances[i] = distance(this.entries[i], temperature01, wetness01);
                best = Math.min(best, distances[i]);
            } else {
                distances[i] = Double.MAX_VALUE;
            }
        }
        if (best == Double.MAX_VALUE)
        {
            return -1;
        }
        double limit = best + this.tolerance;
        int totalRarity = 0;
        for (int i = 0; i < this.entries.length; i++)
        {
            if (distances[i] <= limit)
            {
                totalRarity += this.entries[i].rarity;
            }
        }
        int pick = nextInt.applyAsInt(totalRarity);
        for (int i = 0; i < this.entries.length; i++)
        {
            if (distances[i] <= limit)
            {
                pick -= this.entries[i].rarity;
                if (pick < 0)
                {
                    // Biomes with a larger BiomeSize than this layer are placed in a later, finer layer.
                    return last || this.entries[i].size == depth ? i : -1;
                }
            }
        }
        return -1;
    }

    /** Whether a biome takes part in climate placement (it is in a biome group). */
    public boolean isClimateBiome(int biomeId)
    {
        return this.entriesById.containsKey(biomeId);
    }

    /** Whether two biomes may border each other. Biomes outside the biome groups may border anything. */
    public boolean canBorder(int biomeIdA, int biomeIdB)
    {
        return excess(this.entriesById.get(biomeIdA), this.entriesById.get(biomeIdB)) == 0;
    }

    /** By how much two biomes exceed MaxTemperatureDifference and MaxWetnessDifference; 0 if they may border. */
    private double excess(Entry a, Entry b)
    {
        if (a == null || b == null)
        {
            return 0;
        }
        return Math.max(0, Math.abs(a.temperature - b.temperature) - this.maxTemperatureDifference)
            + Math.max(0, Math.abs(a.wetness - b.wetness) - this.maxWetnessDifference);
    }

    private double totalExcess(Entry entry, int[] neighbourIds)
    {
        double total = 0;
        for (int neighbour : neighbourIds)
        {
            if (neighbour >= 0)
            {
                total += excess(entry, this.entriesById.get(neighbour));
            }
        }
        return total;
    }

    /**
     * Finds a transition biome for a spot whose biome is too different from
     * a neighbour: preferably one that may border all neighbours, closest to
     * the climate of the spot. When no biome fits all neighbours, the one
     * that breaks the limits least is used.
     * @param currentId    Biome id of the spot.
     * @param neighbourIds Biome ids of the neighbours; -1 entries are skipped.
     * @return The biome id, or -1 when no biome fits better than the current one.
     */
    public int findTransition(double temperature01, double wetness01, int currentId, int[] neighbourIds)
    {
        Entry current = this.entriesById.get(currentId);
        double currentExcess = current == null ? Double.MAX_VALUE : totalExcess(current, neighbourIds);
        int bestId = -1;
        double bestExcess = currentExcess;
        double bestDistance = Double.MAX_VALUE;
        for (Entry entry : this.entries)
        {
            double entryExcess = totalExcess(entry, neighbourIds);
            if (entryExcess > bestExcess)
            {
                continue;
            }
            double distance = distance(entry, temperature01, wetness01);
            if (entryExcess < bestExcess || distance < bestDistance)
            {
                bestExcess = entryExcess;
                bestDistance = distance;
                bestId = entry.id;
            }
        }
        return bestExcess < currentExcess ? bestId : -1;
    }
}
