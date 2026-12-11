package com.pg85.otg.forge.layers;

import java.io.File;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.IChunkLoader;
import net.minecraft.world.gen.structure.template.TemplateManager;
import net.minecraft.world.storage.IPlayerFileData;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraft.world.storage.WorldInfo;

/**
 * Save handler of a layer's hidden world. A layer world never saves chunks
 * (its blocks live in the real world); it only keeps the data files of its
 * generator, such as where its structures are, in a folder of its own.
 */
final class LayerSaveHandler implements ISaveHandler
{
	private final ISaveHandler realSaveHandler;
	private final File directory;
	private final WorldInfo worldInfo;

	LayerSaveHandler(ISaveHandler realSaveHandler, File directory, WorldInfo worldInfo)
	{
		this.realSaveHandler = realSaveHandler;
		this.directory = directory;
		this.worldInfo = worldInfo;
		new File(directory, "data").mkdirs();
	}

	@Override
	public WorldInfo loadWorldInfo()
	{
		return this.worldInfo;
	}

	@Override
	public void checkSessionLock() { }

	@Override
	public IChunkLoader getChunkLoader(WorldProvider provider)
	{
		return NoChunkLoader.INSTANCE;
	}

	@Override
	public void saveWorldInfoWithPlayer(WorldInfo worldInformation, NBTTagCompound tagCompound) { }

	@Override
	public void saveWorldInfo(WorldInfo worldInformation) { }

	@Override
	public IPlayerFileData getPlayerNBTManager()
	{
		return this.realSaveHandler.getPlayerNBTManager();
	}

	@Override
	public void flush() { }

	@Override
	public File getWorldDirectory()
	{
		return this.directory;
	}

	@Override
	public File getMapFileFromName(String mapName)
	{
		return new File(new File(this.directory, "data"), mapName + ".dat");
	}

	@Override
	public TemplateManager getStructureTemplateManager()
	{
		return this.realSaveHandler.getStructureTemplateManager();
	}

	/** Layer worlds hold no chunks of their own. */
	static final class NoChunkLoader implements IChunkLoader
	{
		static final NoChunkLoader INSTANCE = new NoChunkLoader();

		@Override
		public Chunk loadChunk(World worldIn, int x, int z)
		{
			return null;
		}

		@Override
		public void saveChunk(World worldIn, Chunk chunkIn) { }

		@Override
		public void saveExtraChunkData(World worldIn, Chunk chunkIn) { }

		@Override
		public void chunkTick() { }

		@Override
		public void flush() { }

		@Override
		public boolean isChunkGeneratedAt(int x, int z)
		{
			return false;
		}
	}
}
