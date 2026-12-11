package com.pg85.otg.forge.layers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntitySpawnPlacementRegistry;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.entity.IEntityLivingData;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.management.PlayerChunkMapEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.BlockPos.MutableBlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.WorldEntitySpawner;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome.SpawnListEntry;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fml.common.eventhandler.Event.Result;

/**
 * Vanilla's natural mob spawning (WorldEntitySpawner.findChunksForSpawning),
 * run for each layer of a stacked world on its own: each layer has its own
 * mob cap, counted from the mobs in it and the chunks around players where it
 * is live, and mobs only spawn where their layer is live.
 */
final class LayerSpawner
{
	private LayerSpawner() { }

	private static final int MOB_COUNT_DIV = 17 * 17;

	static int findChunksForSpawning(LayeredWorld layered, boolean hostile, boolean peaceful, boolean animals)
	{
		if (!hostile && !peaceful)
		{
			return 0;
		}
		WorldServer world = layered.real;
		List<StackedLayer> layers = layered.getLayers();
		int layerCount = layers.size();

		// Chunks around players, per layer: all count for the cap, those not at the edge can be spawned in.
		int[] chunkCount = new int[layerCount];
		List<List<ChunkPos>> eligible = new ArrayList<List<ChunkPos>>();
		for (int i = 0; i < layerCount; i++)
		{
			eligible.add(new ArrayList<ChunkPos>());
		}
		Set<Long> counted = new HashSet<Long>();
		for (EntityPlayer player : world.playerEntities)
		{
			if (player.isSpectator())
			{
				continue;
			}
			int playerX = MathHelper.floor(player.posX / 16.0D);
			int playerZ = MathHelper.floor(player.posZ / 16.0D);
			for (int dx = -8; dx <= 8; dx++)
			{
				for (int dz = -8; dz <= 8; dz++)
				{
					int chunkX = playerX + dx;
					int chunkZ = playerZ + dz;
					if (!counted.add(ChunkPos.asLong(chunkX, chunkZ)))
					{
						continue;
					}
					LayerColumn column = LayerColumn.get(world.getChunkProvider().getLoadedChunk(chunkX, chunkZ));
					if (column == null)
					{
						continue;
					}
					boolean edge = dx == -8 || dx == 8 || dz == -8 || dz == 8;
					ChunkPos pos = new ChunkPos(chunkX, chunkZ);
					boolean canSpawn = !edge && world.getWorldBorder().contains(pos);
					if (canSpawn)
					{
						PlayerChunkMapEntry entry = world.getPlayerChunkMap().getEntry(chunkX, chunkZ);
						canSpawn = entry != null && entry.isSentToPlayers();
					}
					for (int i = 0; i < layerCount; i++)
					{
						if (column.isLive(i))
						{
							chunkCount[i]++;
							if (canSpawn)
							{
								eligible.get(i).add(pos);
							}
						}
					}
				}
			}
		}

		// Mobs of each kind in each layer.
		EnumCreatureType[] types = EnumCreatureType.values();
		int[][] mobCount = new int[layerCount][types.length];
		for (Entity entity : world.loadedEntityList)
		{
			StackedLayer layer = layered.getNearestLayer(entity.posY);
			if (layer == null)
			{
				continue;
			}
			for (EnumCreatureType type : types)
			{
				if (entity.isCreatureType(type, true))
				{
					mobCount[layer.entry.index][type.ordinal()]++;
				}
			}
		}

		int spawned = 0;
		BlockPos worldSpawn = world.getSpawnPoint();
		for (EnumCreatureType type : types)
		{
			if ((type.getPeacefulCreature() && !peaceful) || (!type.getPeacefulCreature() && !hostile) || (type.getAnimal() && !animals))
			{
				continue;
			}
			for (StackedLayer layer : layers)
			{
				int index = layer.entry.index;
				if (!layer.isGenerated() || eligible.get(index).isEmpty())
				{
					continue;
				}
				int cap = type.getMaxNumberOfCreature() * chunkCount[index] / MOB_COUNT_DIV;
				if (mobCount[index][type.ordinal()] > cap)
				{
					continue;
				}
				List<ChunkPos> shuffled = new ArrayList<ChunkPos>(eligible.get(index));
				Collections.shuffle(shuffled);
				spawned += spawnInLayer(world, layered, layer, type, shuffled, worldSpawn);
			}
		}
		return spawned;
	}

	/** Vanilla's spawning loop, in one layer. */
	private static int spawnInLayer(WorldServer world, LayeredWorld layered, StackedLayer layer, EnumCreatureType type, List<ChunkPos> chunks,
		BlockPos worldSpawn)
	{
		int spawned = 0;
		MutableBlockPos pos = new MutableBlockPos();
		chunks:
		for (ChunkPos chunkPos : chunks)
		{
			BlockPos start = getRandomPosition(world, layer, chunkPos.x, chunkPos.z);
			if (start == null)
			{
				continue;
			}
			IBlockState startState = world.getBlockState(start);
			if (startState.isNormalCube())
			{
				continue;
			}
			int packSize = 0;
			for (int group = 0; group < 3; group++)
			{
				int x = start.getX();
				int y = start.getY();
				int z = start.getZ();
				SpawnListEntry spawnEntry = null;
				IEntityLivingData livingData = null;
				int tries = MathHelper.ceil(Math.random() * 4.0D);
				for (int i = 0; i < tries; i++)
				{
					x += world.rand.nextInt(6) - world.rand.nextInt(6);
					y += world.rand.nextInt(1) - world.rand.nextInt(1);
					z += world.rand.nextInt(6) - world.rand.nextInt(6);
					pos.setPos(x, y, z);
					float spawnX = x + 0.5F;
					float spawnZ = z + 0.5F;
					if (world.isAnyPlayerWithinRangeAt(spawnX, y, spawnZ, 24.0D) || worldSpawn.distanceSq(spawnX, y, spawnZ) < 576.0D
						|| !isLive(world, layer, x, z))
					{
						continue;
					}
					if (spawnEntry == null)
					{
						spawnEntry = world.getSpawnListEntryForTypeAt(type, pos);
						if (spawnEntry == null)
						{
							break;
						}
					}
					if (!world.canCreatureTypeSpawnHere(type, spawnEntry, pos)
						|| !WorldEntitySpawner.canCreatureTypeSpawnAtLocation(EntitySpawnPlacementRegistry.getPlacementForEntity(spawnEntry.entityClass), world, pos))
					{
						continue;
					}
					EntityLiving entity;
					try
					{
						entity = spawnEntry.newInstance(world);
					}
					catch (Exception e)
					{
						e.printStackTrace();
						return spawned;
					}
					entity.setLocationAndAngles(spawnX, y, spawnZ, world.rand.nextFloat() * 360.0F, 0.0F);
					Result canSpawn = ForgeEventFactory.canEntitySpawn(entity, world, spawnX, y, spawnZ, false);
					if (canSpawn == Result.ALLOW || (canSpawn == Result.DEFAULT && entity.getCanSpawnHere() && entity.isNotColliding()))
					{
						if (!ForgeEventFactory.doSpecialSpawn(entity, world, spawnX, y, spawnZ))
						{
							livingData = entity.onInitialSpawn(world.getDifficultyForLocation(new BlockPos(entity)), livingData);
						}
						if (entity.isNotColliding())
						{
							packSize++;
							world.spawnEntity(entity);
						}
						else
						{
							entity.setDead();
						}
						if (packSize >= ForgeEventFactory.getMaxSpawnPackSize(entity))
						{
							continue chunks;
						}
					}
					spawned += packSize;
				}
			}
		}
		return spawned;
	}

	private static boolean isLive(WorldServer world, StackedLayer layer, int x, int z)
	{
		LayerColumn column = LayerColumn.get(world.getChunkProvider().getLoadedChunk(x >> 4, z >> 4));
		return column != null && column.isLive(layer.entry.index);
	}

	/**
	 * A random spot in a chunk within a layer, below the layer's highest block
	 * there rounded up to a whole section, as vanilla picks one below the
	 * chunk's height. Null if the column is empty in the layer.
	 */
	private static BlockPos getRandomPosition(WorldServer world, StackedLayer layer, int chunkX, int chunkZ)
	{
		Chunk chunk = world.getChunkProvider().getLoadedChunk(chunkX, chunkZ);
		if (chunk == null)
		{
			return null;
		}
		int x = (chunkX << 4) + world.rand.nextInt(16);
		int z = (chunkZ << 4) + world.rand.nextInt(16);
		int top = -1;
		ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
		for (int y = layer.config.maxY; y >= layer.config.minY && top < 0; y--)
		{
			ExtendedBlockStorage section = (y >> 4) < sections.length ? sections[y >> 4] : Chunk.NULL_BLOCK_STORAGE;
			if (section == Chunk.NULL_BLOCK_STORAGE || section.isEmpty())
			{
				// Skip the empty section.
				y &= ~15;
				continue;
			}
			if (section.get(x & 15, y & 15, z & 15).getMaterial() != net.minecraft.block.material.Material.AIR)
			{
				top = y;
			}
		}
		if (top < 0)
		{
			return null;
		}
		int range = MathHelper.roundUp(top - layer.config.minY + 1, 16);
		return new BlockPos(x, layer.config.minY + world.rand.nextInt(range), z);
	}
}
