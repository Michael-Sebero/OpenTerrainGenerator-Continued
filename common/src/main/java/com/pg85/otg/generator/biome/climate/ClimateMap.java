package com.pg85.otg.generator.biome.climate;

import java.util.Arrays;
import java.util.Random;

import com.pg85.otg.configuration.world.WorldConfig;
import com.pg85.otg.generator.noise.NoiseGeneratorSimplex;

/**
 * The climate of a world: a temperature and a wetness for every block column,
 * both from 0 (coldest, driest) to 1 (hottest, wettest), and, for the
 * ClimateContinents biome mode, the layout of the continents.
 * <p>
 * Temperature and wetness come from large, smooth noise maps, so they change
 * gradually across the world: places close together always have a similar
 * climate. The raw noise is passed through a table of its own percentiles,
 * which spreads it evenly over 0-1; without that, values bunch up around the
 * middle and extreme climates (deserts, tundra) would be much rarer than
 * their biomes' rarity asks for.
 * <p>
 * Continents are the cells of a jittered grid (a Voronoi diagram). A cell
 * is either a continent or open ocean. The coast is ContinentOceanGap blocks
 * inside the cell's border plus noise that only ever moves it further
 * inwards, which gives natural shapes. So land is always at least
 * ContinentOceanGap blocks from the border, and two continents are always at
 * least twice that apart: they can never touch. Isles placed in the ocean
 * keep at least half that distance from any coast. Each
 * continent has its own anchor climate; inside it the climate only varies by
 * ContinentClimateVariation around that anchor. Over the ocean between two
 * cells the anchors blend, so ocean temperatures stay continuous.
 * <p>
 * Everything here depends only on the world seed, the settings and the
 * position, so it is safe to use from any thread.
 */
public final class ClimateMap
{
    private static final int PERCENTILE_SAMPLES = 8192;
    private static final int OCTAVES = 3;

    private final NoiseGeneratorSimplex[] temperatureNoise = new NoiseGeneratorSimplex[OCTAVES];
    private final NoiseGeneratorSimplex[] wetnessNoise = new NoiseGeneratorSimplex[OCTAVES];
    private final NoiseGeneratorSimplex coastNoise;
    private final NoiseGeneratorSimplex shapeNoise;
    private final double[] temperaturePercentiles;
    private final double[] wetnessPercentiles;
    private final double climateScale;
    private final double latitude;
    private final double latitudeInfluence;

    private final long seed;
    private final double continentSize;
    private final double continentOceanGap;
    private final double continentLandChance;
    private final double coastRoughness;
    private final double climateVariation;

    public ClimateMap(long worldSeed, WorldConfig worldConfig)
    {
        this.seed = worldSeed;
        Random random = new Random(worldSeed ^ 0x5DEECE66DL);
        for (int i = 0; i < OCTAVES; i++)
        {
            this.temperatureNoise[i] = new NoiseGeneratorSimplex(random);
            this.wetnessNoise[i] = new NoiseGeneratorSimplex(random);
        }
        this.coastNoise = new NoiseGeneratorSimplex(random);
        this.shapeNoise = new NoiseGeneratorSimplex(random);

        this.climateScale = worldConfig.climateScale;
        this.latitude = worldConfig.climateLatitude;
        this.latitudeInfluence = worldConfig.climateLatitude > 0 ? worldConfig.climateLatitudeInfluence : 0;

        this.continentSize = worldConfig.continentSize;
        this.continentOceanGap = worldConfig.continentOceanGap;
        this.continentLandChance = worldConfig.continentLandChance / 100.0;
        this.coastRoughness = worldConfig.continentCoastRoughness;
        this.climateVariation = worldConfig.continentClimateVariation;

        this.temperaturePercentiles = samplePercentiles(this.temperatureNoise, random);
        this.wetnessPercentiles = samplePercentiles(this.wetnessNoise, random);
    }

    // Noise

    private double fractal(NoiseGeneratorSimplex[] octaves, double x, double z)
    {
        double value = 0;
        double amplitude = 1;
        double frequency = 1 / this.climateScale;
        double total = 0;
        for (NoiseGeneratorSimplex octave : octaves)
        {
            value += octave.getValue(x * frequency, z * frequency) * amplitude;
            total += amplitude;
            amplitude *= 0.5;
            frequency *= 2;
        }
        return value / total;
    }

    private double[] samplePercentiles(NoiseGeneratorSimplex[] octaves, Random random)
    {
        double[] samples = new double[PERCENTILE_SAMPLES];
        double range = this.climateScale * 1000;
        for (int i = 0; i < samples.length; i++)
        {
            samples[i] = fractal(octaves, (random.nextDouble() - 0.5) * range, (random.nextDouble() - 0.5) * range);
        }
        Arrays.sort(samples);
        return samples;
    }

    /** Where value falls among the sampled values, from 0 to 1. */
    private static double percentile(double[] sorted, double value)
    {
        int index = Arrays.binarySearch(sorted, value);
        if (index < 0)
        {
            index = -index - 1;
        }
        return (index + 0.5) / (sorted.length + 1);
    }

    private double noiseTemperature(double x, double z)
    {
        return percentile(this.temperaturePercentiles, fractal(this.temperatureNoise, x, z));
    }

    private double noiseWetness(double x, double z)
    {
        return percentile(this.wetnessPercentiles, fractal(this.wetnessNoise, x, z));
    }

    /** 1 at the equator (z = 0), 0 at the poles (z = +/- ClimateLatitude), repeating. */
    private double latitudeTemperature(double z)
    {
        double distance = Math.abs(z) / this.latitude % 2;
        if (distance > 1)
        {
            distance = 2 - distance;
        }
        return 1 - distance;
    }

    private double applyLatitude(double temperature, double z)
    {
        if (this.latitudeInfluence <= 0)
        {
            return temperature;
        }
        return temperature + (latitudeTemperature(z) - temperature) * this.latitudeInfluence;
    }

    // Climate

    /**
     * Gets the climate (BiomeMode: Climate) at a block position.
     * @param out Receives the temperature at index 0 and the wetness at index 1, both 0-1.
     */
    public void getClimate(double x, double z, double[] out)
    {
        out[0] = applyLatitude(noiseTemperature(x, z), z);
        out[1] = noiseWetness(x, z);
    }

    /**
     * Gets the climate at a block position in the ClimateContinents mode: the
     * anchor climate of the nearest continent, varied by the climate maps.
     * @param out Receives the temperature at index 0 and the wetness at index 1, both 0-1.
     */
    public void getContinentClimate(double x, double z, double[] out)
    {
        // Blend the anchor climates of the nearest cell and every neighbour whose border is within
        // ContinentOceanGap. A neighbour weighs as much as the nearest cell on their shared border and
        // nothing from ContinentOceanGap inwards, so the climate is continuous everywhere (also where
        // three cells meet), and land, which is never within that distance of a border, gets the
        // pure climate of its own continent.
        long baseX = (long) Math.floor(x / this.continentSize);
        long baseZ = (long) Math.floor(z / this.continentSize);
        long[] cellX = new long[25];
        long[] cellZ = new long[25];
        double[] fx = new double[25];
        double[] fz = new double[25];
        double[] distance = new double[25];
        int nearest = 0;
        int i = 0;
        for (long cx = baseX - 2; cx <= baseX + 2; cx++)
        {
            for (long cz = baseZ - 2; cz <= baseZ + 2; cz++)
            {
                cellX[i] = cx;
                cellZ[i] = cz;
                fx[i] = featureX(cx, cz);
                fz[i] = featureZ(cx, cz);
                distance[i] = (fx[i] - x) * (fx[i] - x) + (fz[i] - z) * (fz[i] - z);
                if (distance[i] < distance[nearest])
                {
                    nearest = i;
                }
                i++;
            }
        }
        double[] anchor = anchorClimate(cellX[nearest], cellZ[nearest]);
        double totalWeight = 1;
        double anchorTemperature = anchor[0];
        double anchorWetness = anchor[1];
        for (i = 0; i < 25; i++)
        {
            if (i == nearest)
            {
                continue;
            }
            double between = Math.sqrt((fx[i] - fx[nearest]) * (fx[i] - fx[nearest]) + (fz[i] - fz[nearest]) * (fz[i] - fz[nearest]));
            if (between <= 0)
            {
                continue;
            }
            double border = (distance[i] - distance[nearest]) / (2 * between);
            if (border >= this.continentOceanGap)
            {
                continue;
            }
            double weight = 1 - smoothstep(border / this.continentOceanGap);
            anchor = anchorClimate(cellX[i], cellZ[i]);
            anchorTemperature += anchor[0] * weight;
            anchorWetness += anchor[1] * weight;
            totalWeight += weight;
        }
        anchorTemperature /= totalWeight;
        anchorWetness /= totalWeight;

        out[0] = clamp01(anchorTemperature + (noiseTemperature(x, z) - 0.5) * this.climateVariation * 2);
        out[1] = clamp01(anchorWetness + (noiseWetness(x, z) - 0.5) * this.climateVariation * 2);
    }

    /** The climate a continent is centred on. Follows latitude when ClimateLatitude is set. */
    private double[] anchorClimate(long cellX, long cellZ)
    {
        double temperature = hash01(cellX, cellZ, 3);
        double wetness = hash01(cellX, cellZ, 4);
        double centreZ = featureZ(cellX, cellZ);
        return new double[] { applyLatitude(temperature, centreZ), wetness };
    }

    // Continents

    /** Whether the block position is on a continent. */
    public boolean isContinentLand(double x, double z)
    {
        Continents nearest = findContinents(x, z);
        return isContinent(nearest.cellX1, nearest.cellZ1) && nearest.borderDistance > coastDistance(x, z);
    }

    /**
     * Whether an isle may be placed in the ocean at the block position: not
     * within half of ContinentOceanGap of a continent's coast, so isles never
     * touch the mainland.
     */
    public boolean isIsleAllowed(double x, double z)
    {
        Continents nearest = findContinents(x, z);
        if (!isContinent(nearest.cellX1, nearest.cellZ1))
        {
            // Land of other continents is at least ContinentOceanGap past the border of this cell.
            return true;
        }
        return nearest.borderDistance < coastDistance(x, z) - this.continentOceanGap / 2;
    }

    /**
     * Whether the block position is on a continent and at least half of
     * ContinentOceanGap from its coast. Isles inside a biome on a continent
     * are only kept there, so they don't spill over the coastline.
     */
    public boolean isInland(double x, double z)
    {
        Continents nearest = findContinents(x, z);
        return isContinent(nearest.cellX1, nearest.cellZ1)
            && nearest.borderDistance > coastDistance(x, z) + this.continentOceanGap / 2;
    }

    /**
     * How far the coast is from the cell border at a position. Never less
     * than ContinentOceanGap: the noise only moves the coast inwards.
     */
    private double coastDistance(double x, double z)
    {
        // Small bays and headlands.
        double rough = this.coastNoise.getValue(x / 600, z / 600) * 0.7 + this.coastNoise.getValue(x / 150, z / 150) * 0.3;
        // Large inlets and gulfs that break up the straight cell borders.
        double shapeScale = this.continentSize * 0.45;
        double shape = this.shapeNoise.getValue(x / shapeScale, z / shapeScale) + 0.5 * this.shapeNoise.getValue(x * 2.3 / shapeScale + 17.3, z * 2.3 / shapeScale);
        return this.continentOceanGap * (1 + this.coastRoughness * (1 + rough))
            + this.continentSize * 0.2 * Math.max(0, shape + 0.1);
    }

    private boolean isContinent(long cellX, long cellZ)
    {
        return hash01(cellX, cellZ, 2) < this.continentLandChance;
    }

    private double featureX(long cellX, long cellZ)
    {
        return (cellX + 0.15 + 0.7 * hash01(cellX, cellZ, 0)) * this.continentSize;
    }

    private double featureZ(long cellX, long cellZ)
    {
        return (cellZ + 0.15 + 0.7 * hash01(cellX, cellZ, 1)) * this.continentSize;
    }

    /**
     * The nearest continent cell to a position and the exact distance to the border of the nearest cell: the closest of the
     * borders with all neighbouring cells, not just the second nearest.
     */
    private Continents findContinents(double x, double z)
    {
        long baseX = (long) Math.floor(x / this.continentSize);
        long baseZ = (long) Math.floor(z / this.continentSize);

        // Feature points of the 5x5 cells around the position; enough to find every neighbour of the nearest cell.
        double[] fx = new double[25];
        double[] fz = new double[25];
        double[] distance = new double[25];
        Continents result = new Continents();
        int nearest = 0;
        int i = 0;
        for (long cellX = baseX - 2; cellX <= baseX + 2; cellX++)
        {
            for (long cellZ = baseZ - 2; cellZ <= baseZ + 2; cellZ++)
            {
                fx[i] = featureX(cellX, cellZ);
                fz[i] = featureZ(cellX, cellZ);
                distance[i] = (fx[i] - x) * (fx[i] - x) + (fz[i] - z) * (fz[i] - z);
                if (distance[i] < distance[nearest])
                {
                    nearest = i;
                }
                i++;
            }
        }
        double border = Double.MAX_VALUE;
        for (i = 0; i < 25; i++)
        {
            if (i == nearest)
            {
                continue;
            }
            // Distance to the line halfway between the nearest centre and this one.
            double between = Math.sqrt((fx[i] - fx[nearest]) * (fx[i] - fx[nearest]) + (fz[i] - fz[nearest]) * (fz[i] - fz[nearest]));
            if (between > 0)
            {
                border = Math.min(border, (distance[i] - distance[nearest]) / (2 * between));
            }
        }
        result.cellX1 = baseX - 2 + nearest / 5;
        result.cellZ1 = baseZ - 2 + nearest % 5;
        result.borderDistance = border;
        return result;
    }

    private static final class Continents
    {
        long cellX1, cellZ1;
        double borderDistance;
    }

    // Helpers

    private double hash01(long cellX, long cellZ, int salt)
    {
        long h = this.seed;
        h ^= cellX * 0x9E3779B97F4A7C15L;
        h = Long.rotateLeft(h, 27) * 0xBF58476D1CE4E5B9L;
        h ^= cellZ * 0xC2B2AE3D27D4EB4FL;
        h = Long.rotateLeft(h, 31) * 0x94D049BB133111EBL;
        h ^= salt * 0xD6E8FEB86659FD93L;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        return (h >>> 11) * 0x1.0p-53;
    }

    private static double smoothstep(double t)
    {
        return t * t * (3 - 2 * t);
    }

    private static double clamp01(double value)
    {
        return value < 0 ? 0 : value > 1 ? 1 : value;
    }
}
