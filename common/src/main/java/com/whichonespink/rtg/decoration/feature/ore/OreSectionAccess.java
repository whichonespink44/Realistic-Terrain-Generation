package com.whichonespink.rtg.decoration.feature.ore;

import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration.TargetBlockState;

/**
 * Reuses the block lookup callback and target iterator owned by one native section-access instance.
 * Block reads still go through BulkSectionAccess, which keeps responsibility for acquiring and releasing
 * sections.
 *
 * <p>Only the recognised JDK immutable list implementations use the reusable cursor. Custom and mutable
 * lists keep their own iterator semantics. Starting another reusable iteration resets the same cursor,
 * so callers must finish one target scan before starting the next.
 */
public final class OreSectionAccess implements Function<BlockPos, BlockState> {

    private static final Class<?> SMALL_LIST = List.of(1).getClass();
    private static final Class<?> LARGE_LIST = List.of().getClass();
    private final BulkSectionAccess sections;
    private final TargetCursor targets = new TargetCursor();

    public OreSectionAccess(BulkSectionAccess sections) {

        this.sections = sections;
    }

    @Override
    public BlockState apply(BlockPos pos) {

        return sections.getBlockState(pos);
    }

    public static Function<BlockPos, BlockState> lookup(BulkSectionAccess access) {

        if (access instanceof OreSectionWork owner) {
            return owner.rtg$oreWork();
        }

        return access::getBlockState;
    }

    public static Iterator<TargetBlockState> targets(List<TargetBlockState> list, BulkSectionAccess sections) {

        if (canReuseTargets(list) && sections instanceof OreSectionWork owner) {
            return owner.rtg$oreWork().targets(list);
        }

        return list.iterator();
    }

    public static boolean canReuseTargets(List<TargetBlockState> list) {

        return list.getClass() == SMALL_LIST || list.getClass() == LARGE_LIST;
    }

    public Iterator<TargetBlockState> targets(List<TargetBlockState> list) {

        // Keep custom and mutable lists' iterator semantics, including fail-fast checks.
        if (!canReuseTargets(list)) {
            return list.iterator();
        }

        targets.list = list;
        targets.index = 0;
        return targets;
    }

    private static final class TargetCursor implements Iterator<TargetBlockState> {

        private List<TargetBlockState> list = List.of();
        private int index;

        @Override
        public boolean hasNext() {

            return index < list.size();
        }

        @Override
        public TargetBlockState next() {

            if (!hasNext()) {
                throw new NoSuchElementException();
            }

            return list.get(index++);
        }
    }
}
