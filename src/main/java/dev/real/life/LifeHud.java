package dev.real.life;

import dev.real.life.api.LifeApi;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid=RealLife.ID,value=Dist.CLIENT)
final class LifeHud {
    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL,ResourceLocation.fromNamespaceAndPath(RealLife.ID,"needs"),
                (graphics,tick) -> draw(graphics));
    }

    private static void draw(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || player.isSpectator() || player.getAbilities().instabuild || mc.options.hideGui
                || RealLife.hud() == RealLife.Hud.OFF) return;
        var s = LifeApi.state(player);
        boolean compact = RealLife.lenient() || RealLife.hud() == RealLife.Hud.COMPACT;
        Component text = compact
                ? Component.translatable("real_life.hud_short",number(s.coreTemperatureK()-273.15,1),number(s.bodyWaterL(),2))
                : Component.translatable("real_life.hud",number(s.coreTemperatureK()-273.15,1),number(s.bodyWaterL(),2),
                        (int)s.energyKcal(),percent(s.fatigue()),percent(s.bladder()),percent(s.bowel()));
        int width = mc.font.width(text);
        if (width > graphics.guiWidth()-20) {
            text = Component.translatable("real_life.hud_short",number(s.coreTemperatureK()-273.15,1),number(s.bodyWaterL(),2));
            width = mc.font.width(text);
        }
        graphics.fill(5,5,13+width,19,0xA012171F);
        graphics.drawString(mc.font,text,9,8,0xFFE8EEF5,true);
    }

    private static String number(double value,int decimals) { return String.format(Locale.ROOT,"%."+decimals+"f",value); }
    private static String percent(double value) { return Math.round(100*value)+"%"; }
}
