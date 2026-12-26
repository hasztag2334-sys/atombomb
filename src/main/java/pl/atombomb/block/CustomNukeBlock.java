package pl.atombomb.block;

import com.mojang.serialization.MapCodec;

import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Bomba z regulowana sila (0,1-100 kt). */
public class CustomNukeBlock extends NukeBlock {
    public static final MapCodec<CustomNukeBlock> CUSTOM_CODEC = simpleCodec(CustomNukeBlock::new);

    public CustomNukeBlock(BlockBehaviour.Properties props) {
        super(props);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CUSTOM_CODEC;
    }
}
