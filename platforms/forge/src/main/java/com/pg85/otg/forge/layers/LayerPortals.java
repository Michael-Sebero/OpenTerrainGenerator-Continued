package com.pg85.otg.forge.layers;

import com.pg85.otg.configuration.world.DimensionLayer.SourceType;

import net.minecraft.block.BlockPortal;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;

/**
 * Portals in a stacked world. A portal that would take an entity to the
 * dimension of one of the world's layers (a Nether portal with a Nether layer,
 * an End portal with an End layer) takes it to that layer instead, and a
 * portal used inside that layer takes it back to the spawn layer.
 */
final class LayerPortals
{
	private static final int PORTAL_SEARCH_RADIUS = 32;
	private static final int SAFE_SPOT_RADIUS = 16;
	/** Chunks around a spot that must be live for findSafeSpot to see the blocks it searches. */
	static final int SAFE_SPOT_CHUNKS = (SAFE_SPOT_RADIUS >> 4) + 1;

	private LayerPortals() { }

	/** Returns true if the travel was handled within the stacked world. */
	static boolean travel(Entity entity, int targetDimension)
	{
		if (!(entity.world instanceof WorldServer) || entity.world.isRemote)
		{
			return false;
		}
		LayeredWorld layered = LayerManager.getOrCreate(entity.world);
		if (layered == null)
		{
			return false;
		}
		StackedLayer from = layered.getNearestLayer(entity.posY);
		StackedLayer target = layered.getLayerForDimension(targetDimension);
		if (target == null)
		{
			return false;
		}
		if (from == target)
		{
			// Leaving the layer of that dimension: back to where players live.
			target = layered.getSpawnLayer();
			if (target == from || target == null)
			{
				return false;
			}
		}

		boolean netherPortal = entity.world.getBlockState(new BlockPos(entity)).getBlock() == Blocks.PORTAL;
		boolean toEnd = target.config.sourceType == SourceType.Dimension && target.getProxy() != null && target.getProxy().provider.getSpawnCoordinate() != null;

		BlockPos destination;
		if (toEnd)
		{
			BlockPos spawn = target.getProxy().provider.getSpawnCoordinate();
			// The layer may not be generated there yet, or be frozen.
			layered.residency.ensureLive(target, spawn.getX(), spawn.getZ(), 1);
			destination = endPlatform(layered.real, target);
		} else {
			double scale = movementFactor(from) / movementFactor(target);
			int x = (int) Math.floor(entity.posX * scale);
			int z = (int) Math.floor(entity.posZ * scale);
			layered.residency.ensureLive(target, x, z, SAFE_SPOT_CHUNKS);
			destination = netherPortal ? findOrBuildPortal(layered.real, target, x, z) : findSafeSpot(layered.real, target, x, z, true);
		}

		entity.dismountRidingEntity();
		entity.removePassengers();
		entity.timeUntilPortal = entity.getPortalCooldown();
		double y = destination.getY();
		if (entity instanceof EntityPlayerMP)
		{
			((EntityPlayerMP) entity).connection.setPlayerLocation(destination.getX() + 0.5, y, destination.getZ() + 0.5, entity.rotationYaw, entity.rotationPitch);
		} else {
			entity.setPositionAndUpdate(destination.getX() + 0.5, y, destination.getZ() + 0.5);
		}
		entity.fallDistance = 0;
		return true;
	}

	private static double movementFactor(StackedLayer layer)
	{
		if (layer != null && layer.config.sourceType == SourceType.Dimension && layer.getProxy() != null)
		{
			double factor = layer.getProxy().provider.getMovementFactor();
			return factor > 0 ? factor : 1;
		}
		return 1;
	}

	private static BlockPos endPlatform(WorldServer world, StackedLayer layer)
	{
		BlockPos spawn = layer.getProxy().provider.getSpawnCoordinate();
		int y = Math.max(layer.config.minY + 1, Math.min(layer.config.maxY - 4, layer.bounds.toReal(spawn.getY())));
		BlockPos pos = new BlockPos(spawn.getX(), y, spawn.getZ());
		// As vanilla: an obsidian platform with room above it.
		for (int dx = -2; dx <= 2; dx++)
		{
			for (int dz = -2; dz <= 2; dz++)
			{
				world.setBlockState(pos.add(dx, -1, dz), Blocks.OBSIDIAN.getDefaultState());
				for (int dy = 0; dy < 3; dy++)
				{
					world.setBlockToAir(pos.add(dx, dy, dz));
				}
			}
		}
		return pos;
	}

	private static BlockPos findOrBuildPortal(WorldServer world, StackedLayer layer, int x, int z)
	{
		BlockPos existing = findPortal(world, layer, x, z);
		if (existing != null)
		{
			return existing;
		}
		BlockPos spot = findSafeSpot(world, layer, x, z, false);
		buildPortal(world, spot);
		return spot;
	}

	private static BlockPos findPortal(WorldServer world, StackedLayer layer, int x, int z)
	{
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int dx = -PORTAL_SEARCH_RADIUS; dx <= PORTAL_SEARCH_RADIUS; dx++)
		{
			for (int dz = -PORTAL_SEARCH_RADIUS; dz <= PORTAL_SEARCH_RADIUS; dz++)
			{
				if (!world.isBlockLoaded(pos.setPos(x + dx, layer.config.minY, z + dz)))
				{
					continue;
				}
				for (int y = layer.config.maxY; y >= layer.config.minY; y--)
				{
					pos.setPos(x + dx, y, z + dz);
					if (world.getBlockState(pos).getBlock() == Blocks.PORTAL && world.getBlockState(pos.down()).getBlock() != Blocks.PORTAL)
					{
						double distance = dx * dx + dz * dz;
						if (distance < bestDistance)
						{
							bestDistance = distance;
							best = pos.toImmutable();
						}
					}
				}
			}
		}
		return best;
	}

	/**
	 * A spot near x, z in the layer with solid ground and room for an entity.
	 * Without one, an obsidian platform is made in the middle of the layer.
	 */
	static BlockPos findSafeSpot(WorldServer world, StackedLayer layer, int x, int z, boolean makePlatform)
	{
		for (int radius = 0; radius <= SAFE_SPOT_RADIUS; radius += 4)
		{
			for (int dx = -radius; dx <= radius; dx += 4)
			{
				for (int dz = -radius; dz <= radius; dz += 4)
				{
					if (Math.max(Math.abs(dx), Math.abs(dz)) != radius)
					{
						continue;
					}
					int y = findStandingY(world, layer, x + dx, z + dz);
					if (y >= 0)
					{
						return new BlockPos(x + dx, y, z + dz);
					}
				}
			}
		}
		// No dry ground nearby (water, dense treetops): stand on the highest block of the column, as vanilla would.
		int surface = findSurfaceY(world, layer, x, z);
		if (surface >= 0)
		{
			return new BlockPos(x, surface, z);
		}
		// An empty column: a platform halfway up the layer.
		int y = Math.max(layer.config.minY + 1, Math.min(layer.config.maxY - 4, (layer.config.minY + layer.config.maxY) / 2));
		BlockPos pos = new BlockPos(x, y, z);
		if (!makePlatform)
		{
			return pos;
		}
		for (int dx = -1; dx <= 1; dx++)
		{
			for (int dz = -1; dz <= 1; dz++)
			{
				world.setBlockState(pos.add(dx, -1, dz), Blocks.OBSIDIAN.getDefaultState());
				for (int dy = 0; dy < 3; dy++)
				{
					world.setBlockToAir(pos.add(dx, dy, dz));
				}
			}
		}
		return pos;
	}

	/**
	 * Height an entity can stand at in the layer at x, z, or -1. Layers open to
	 * the sky are searched from the top, so the surface is found rather than a
	 * cave; layers with a ceiling, like the Nether, from the bottom.
	 */
	static int findStandingY(WorldServer world, StackedLayer layer, int x, int z)
	{
		boolean fromTop = layer.getProxy() == null || layer.getProxy().provider.hasSkyLight();
		int min = layer.config.minY + 1;
		int max = layer.config.maxY - 2;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int i = 0; i <= max - min; i++)
		{
			int y = fromTop ? max - i : min + i;
			if (isStandable(world, pos, x, y, z))
			{
				return y;
			}
			if (fromTop && isSurface(world.getBlockState(pos.setPos(x, y - 1, z))))
			{
				// Ground that can't be stood on (water, lava): don't look under it, which would find a cave.
				return -1;
			}
		}
		return -1;
	}

	/** The ground of a column seen from above: a solid or liquid block other than a tree's. */
	private static boolean isSurface(IBlockState state)
	{
		Material material = state.getMaterial();
		return (material.blocksMovement() || material.isLiquid()) && material != Material.LEAVES && material != Material.WOOD;
	}

	/**
	 * Height just above the highest solid, leaf or liquid block of the layer at
	 * x, z with room for a player above it, or -1. Layers with a ceiling are
	 * searched from the bottom, like findStandingY.
	 */
	private static int findSurfaceY(WorldServer world, StackedLayer layer, int x, int z)
	{
		boolean fromTop = layer.getProxy() == null || layer.getProxy().provider.hasSkyLight();
		int min = layer.config.minY + 1;
		int max = layer.config.maxY - 2;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int i = 0; i <= max - min; i++)
		{
			int y = fromTop ? max - i : min + i;
			IBlockState ground = world.getBlockState(pos.setPos(x, y - 1, z));
			boolean groundOk = (ground.getMaterial().blocksMovement() || ground.getMaterial().isLiquid()) && ground.getBlock() != Blocks.BEDROCK
				&& ground.getMaterial() != Material.LAVA;
			if (groundOk && !blocks(world, pos, x, y, z) && !blocks(world, pos, x, y + 1, z))
			{
				return y;
			}
		}
		return -1;
	}

	private static boolean blocks(WorldServer world, BlockPos.MutableBlockPos pos, int x, int y, int z)
	{
		IBlockState state = world.getBlockState(pos.setPos(x, y, z));
		return state.getMaterial().blocksMovement() || state.getMaterial().isLiquid();
	}

	private static boolean isStandable(WorldServer world, BlockPos.MutableBlockPos pos, int x, int y, int z)
	{
		IBlockState ground = world.getBlockState(pos.setPos(x, y - 1, z));
		if (!ground.getMaterial().blocksMovement() || ground.getMaterial() == Material.LEAVES || ground.getMaterial() == Material.LAVA
			|| ground.getBlock() == Blocks.BEDROCK)
		{
			return false;
		}
		for (int dy = 0; dy < 2; dy++)
		{
			IBlockState state = world.getBlockState(pos.setPos(x, y + dy, z));
			if (state.getMaterial().blocksMovement() || state.getMaterial().isLiquid())
			{
				return false;
			}
		}
		return true;
	}

	/** Builds a Nether portal along x with its lower-left inside block at pos. */
	private static void buildPortal(WorldServer world, BlockPos pos)
	{
		IBlockState obsidian = Blocks.OBSIDIAN.getDefaultState();
		// Room around the portal and a floor in front of and behind it.
		for (int dx = -1; dx <= 2; dx++)
		{
			for (int dz = -1; dz <= 1; dz++)
			{
				for (int dy = 0; dy <= 2; dy++)
				{
					world.setBlockState(pos.add(dx, dy, dz), Blocks.AIR.getDefaultState(), 2);
				}
				if (!world.getBlockState(pos.add(dx, -1, dz)).getMaterial().blocksMovement())
				{
					world.setBlockState(pos.add(dx, -1, dz), obsidian, 2);
				}
			}
		}
		for (int dx = -1; dx <= 2; dx++)
		{
			for (int dy = -1; dy <= 3; dy++)
			{
				boolean frame = dx == -1 || dx == 2 || dy == -1 || dy == 3;
				if (frame)
				{
					world.setBlockState(pos.add(dx, dy, 0), obsidian, 2);
				}
			}
		}
		IBlockState portal = Blocks.PORTAL.getDefaultState().withProperty(BlockPortal.AXIS, EnumFacing.Axis.X);
		for (int dx = 0; dx <= 1; dx++)
		{
			for (int dy = 0; dy <= 2; dy++)
			{
				world.setBlockState(pos.add(dx, dy, 0), portal, 18);
			}
		}
	}
}
