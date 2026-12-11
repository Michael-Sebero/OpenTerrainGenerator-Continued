package com.pg85.otg.forge.layers;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraft.world.gen.IChunkGenerator;

/**
 * Chunk provider of a layer world: hands out views of the real world's chunks.
 * Asking for a chunk that the real world doesn't have yet makes the real world
 * load or generate it, just as asking the real world would.
 */
public class LayerChunkProvider extends ChunkProviderServer
{
	private static final int CACHE_SIZE = 64;

	private final LayerProxyWorld proxy;
	private final WorldServer real;
	// Views of recently used chunks. A view is only reused while the real world still has the same chunk.
	private final Map<Long, LayerProxyChunk> views = new LinkedHashMap<Long, LayerProxyChunk>(CACHE_SIZE, 0.75f, true)
	{
		private static final long serialVersionUID = 1L;

		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, LayerProxyChunk> eldest)
		{
			return size() > CACHE_SIZE;
		}
	};

	LayerChunkProvider(LayerProxyWorld proxy, WorldServer real, LayerBounds bounds, IChunkGenerator generator)
	{
		super(proxy, LayerSaveHandler.NoChunkLoader.INSTANCE, generator);
		this.proxy = proxy;
		this.real = real;
	}

	synchronized Chunk wrap(Chunk realChunk)
	{
		if (realChunk == null)
		{
			return null;
		}
		if (this.proxy.owner != null)
		{
			// While a layer populates, the chunks it writes to must have it generated and live.
			LayeredWorld layered = LayerManager.get(this.real);
			if (layered != null)
			{
				layered.residency.prepareForWrite(this.proxy.owner, realChunk);
			}
		}
		long key = ChunkPos.asLong(realChunk.x, realChunk.z);
		LayerProxyChunk view = this.views.get(key);
		if (view == null || view.real != realChunk)
		{
			view = new LayerProxyChunk(this.proxy, realChunk);
			this.views.put(key, view);
		}
		return view;
	}

	synchronized void forget()
	{
		this.views.clear();
	}

	@Override
	public Chunk getLoadedChunk(int x, int z)
	{
		return wrap(this.real.getChunkProvider().getLoadedChunk(x, z));
	}

	@Override
	public Chunk loadChunk(int x, int z)
	{
		return wrap(this.real.getChunkProvider().loadChunk(x, z));
	}

	@Override
	public Chunk loadChunk(int x, int z, Runnable runnable)
	{
		Chunk chunk = loadChunk(x, z);
		if (runnable != null)
		{
			runnable.run();
		}
		return chunk;
	}

	@Override
	public Chunk provideChunk(int x, int z)
	{
		return wrap(this.real.getChunkProvider().provideChunk(x, z));
	}

	@Override
	public boolean chunkExists(int x, int z)
	{
		return this.real.getChunkProvider().chunkExists(x, z);
	}

	@Override
	public boolean isChunkGeneratedAt(int x, int z)
	{
		return this.real.getChunkProvider().isChunkGeneratedAt(x, z);
	}

	@Override
	public Collection<Chunk> getLoadedChunks()
	{
		return Collections.emptyList();
	}

	@Override
	public int getLoadedChunkCount()
	{
		return 0;
	}

	@Override
	public void queueUnload(Chunk chunkIn) { }

	@Override
	public void queueUnloadAll() { }

	@Override
	public boolean saveChunks(boolean all)
	{
		return true;
	}

	@Override
	public void flushToDisk() { }

	@Override
	public boolean tick()
	{
		return false;
	}

	@Override
	public boolean canSave()
	{
		return false;
	}

	@Override
	public String makeString()
	{
		return "OTG dimension layer";
	}
}
