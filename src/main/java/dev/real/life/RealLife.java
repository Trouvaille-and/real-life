package dev.real.life;

import com.mojang.serialization.Codec;
import dev.real.life.api.PlayerState;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

@Mod(RealLife.ID)
public final class RealLife {
    public static final String ID = "real_life";
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE,ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES,ID);

    static final Supplier<AttachmentType<PlayerState>> STATE = ATTACHMENTS.register("player_state",() ->
            AttachmentType.builder(() -> PlayerState.INITIAL).serialize(PlayerState.CODEC)
                    .sync((holder,recipient) -> holder == recipient,ByteBufCodecs.fromCodecWithRegistries(PlayerState.CODEC)).build());
    static final Supplier<DataComponentType<Integer>> DRINKS = COMPONENTS.register("waterskin_drinks",() ->
            DataComponentType.<Integer>builder().persistent(Codec.intRange(0,4)).build());
    static final Supplier<Block> POT = BLOCKS.register("chamber_pot",() ->
            new LifeItems.ChamberPot(BlockBehaviour.Properties.of().strength(1.5f).noOcclusion()));

    enum Hud { FULL, COMPACT, OFF }
    private static final ModConfigSpec SERVER;
    private static final ModConfigSpec CLIENT;
    private static final ModConfigSpec.BooleanValue LENIENT;
    private static final ModConfigSpec.EnumValue<Hud> HUD;

    static {
        var server = new ModConfigSpec.Builder();
        LENIENT = server.define("lenient",false);
        SERVER = server.build();
        var client = new ModConfigSpec.Builder();
        HUD = client.defineEnum("hud",Hud.FULL);
        CLIENT = client.build();
    }

    public RealLife(IEventBus bus,ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER,SERVER);
        container.registerConfig(ModConfig.Type.CLIENT,CLIENT);
        ITEMS.registerSimpleBlockItem("chamber_pot",POT);
        ITEMS.registerItem("waterskin",props -> new LifeItems.Waterskin(props.stacksTo(1)));
        ITEMS.registerItem("wet_towel",LifeItems.Towel::new);
        COMPONENTS.register(bus);
        ATTACHMENTS.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) ITEMS.getEntries().forEach(item -> event.accept(item.get()));
        });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && player.tickCount%20==0) LifeService.tick(player);
        });
        NeoForge.EVENT_BUS.addListener((LivingEntityUseItemEvent.Finish event) -> {
            if (event.getEntity() instanceof ServerPlayer player && !player.isSpectator()) LifeService.ate(player,event.getItem());
        });
        NeoForge.EVENT_BUS.addListener((PlayerWakeUpEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player && player.isSleeping()) {
                int slept = player.getSleepTimer();
                if (!event.wakeImmediately() && !event.updateLevel() && slept >= 100) slept = 8000;
                LifeService.rested(player,slept);
            }
        });
    }

    static boolean lenient() { return SERVER.isLoaded() && LENIENT.get(); }
    static Hud hud() { return !CLIENT.isLoaded() ? Hud.FULL : HUD.get(); }
}
