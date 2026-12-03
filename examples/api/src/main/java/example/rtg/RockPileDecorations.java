package example.rtg;

import com.mojang.serialization.Codec;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.api.decoration.CustomDecoration;
import com.whichonespink.rtg.api.decoration.DecorationContext;
import com.whichonespink.rtg.api.decoration.DecorationContributor;
import com.whichonespink.rtg.api.decoration.DecorationRegistrar;

/**
 * Example mod entrypoint. The namespace must match fabric.mod.json.
 */
public final class RockPileDecorations implements DecorationContributor {

    @Override
    public void register(DecorationRegistrar decorations) {

        register(decorations, "rtg_example");
    }

    public static void register(DecorationRegistrar decorations, String namespace) {

        decorations.register(Identifier.fromNamespaceAndPath(namespace, "rock_pile"),
            Codec.intRange(1, 3).fieldOf("height").codec(), RockPile::new);
    }

    private record RockPile(int height) implements CustomDecoration {

        @Override
        public boolean place(DecorationContext context) {

            var origin = context.origin();
            if (!context.contains(origin.below()) || !context.block(origin.below()).isSolidRender()) {
                return false;
            }

            for (int y = 0; y < height; y++) {
                var position = origin.above(y);
                if (!context.contains(position) || !context.block(position).isAir()) {
                    return false;
                }

                context.setBlock(position, Blocks.MOSSY_COBBLESTONE.defaultBlockState());
            }

            return true;
        }
    }
}
