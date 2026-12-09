package me.cortex.voxy.client;

import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

public interface ICheekyClientChunkCache {
    @Nullable
    LevelChunk voxy$cheekyGetChunk(int x, int z);

    // 区块是否仍在客户端存储范围内（Sable 天光回退判断用，1.20.1 无 ChunkCache.Storage 直接查则回退 false）
    boolean voxy$isInStorageRange(int x, int z);
}
