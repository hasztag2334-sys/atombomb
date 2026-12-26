package pl.atombomb;

import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import pl.atombomb.block.CustomNukeBlock;
import pl.atombomb.block.NukeBlock;
import pl.atombomb.block.NukeBlockEntity;
import pl.atombomb.menu.NukeMenu;

public final class ModRegistry {
    private static final String ID = AtomBombMod.MODID;

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    public static final DeferredBlock<NukeBlock> NUKE_BLOCK = BLOCKS.registerBlock("nuke_bomb", NukeBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5.0F, 600.0F).sound(SoundType.METAL));

    public static final DeferredItem<BlockItem> NUKE_ITEM = ITEMS.registerSimpleBlockItem("nuke_bomb", NUKE_BLOCK, new Item.Properties());

    public static final DeferredBlock<CustomNukeBlock> CUSTOM_BLOCK = BLOCKS.registerBlock("custom_nuke_bomb", CustomNukeBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(5.0F, 600.0F).sound(SoundType.METAL));

    public static final DeferredItem<BlockItem> CUSTOM_ITEM = ITEMS.registerSimpleBlockItem("custom_nuke_bomb", CUSTOM_BLOCK, new Item.Properties());

    public static final Supplier<BlockEntityType<NukeBlockEntity>> NUKE_BE = BLOCK_ENTITIES.register("nuke_bomb",
            () -> BlockEntityType.Builder.of(NukeBlockEntity::new, NUKE_BLOCK.get(), CUSTOM_BLOCK.get()).build(null));

    public static final Supplier<MenuType<NukeMenu>> NUKE_MENU = MENUS.register("nuke_menu",
            () -> IMenuTypeExtension.create((id, inv, buf) -> new NukeMenu(id, inv, buf.readBlockPos())));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.atombomb"))
                    .icon(() -> new ItemStack(NUKE_ITEM.get()))
                    .displayItems((params, output) -> {
                        output.accept(NUKE_ITEM.get());
                        output.accept(CUSTOM_ITEM.get());
                    })
                    .build());

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        MENUS.register(bus);
        TABS.register(bus);
    }

    private ModRegistry() {}
}
