package com.pg85.otg.forge.asm.excluded;

/**
 * Added to {@code net.minecraft.world.chunk.Chunk} by {@link OTGClassTransformer}.
 * Holds the biomes of the chunk's stacked dimension layers, as a
 * {@code Biome[][]} indexed by chunk section and then by {@code z << 4 | x}.
 * A null section uses the chunk's normal biome array. Also holds the state of
 * the chunk's layers (which are generated, which are frozen), a
 * {@code LayerColumn}. Typed as Object so the generated code doesn't depend
 * on obfuscated class names.
 */
public interface IOTGLayeredChunk
{
	Object otgGetLayerBiomes();

	void otgSetLayerBiomes(Object layerBiomes);

	Object otgGetLayerState();

	void otgSetLayerState(Object layerState);
}
