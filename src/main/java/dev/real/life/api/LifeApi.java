package dev.real.life.api;

import dev.real.life.LifeService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import java.util.function.Predicate;

public final class LifeApi {
    private LifeApi() {}

    public static PlayerState state(Player player) { return LifeService.state(player); }
    public static double bodyWaterL(Player player) { return state(player).bodyWaterL(); }
    public static double energyKcal(Player player) { return state(player).energyKcal(); }
    public static double coreTempK(Player player) { return state(player).coreTemperatureK(); }
    public static double fatigue(Player player) { return state(player).fatigue(); }
    public static double bladder(Player player) { return state(player).bladder(); }
    public static boolean isIncubating(Player player) { return state(player).nauseaSeconds() > 0; }
    public static void addNeed(Player player,Need need,double amount) { LifeService.addNeed(player,need,amount); }
    public static void addWetness(Player player,double amount) { LifeService.wet(player,amount); }

    @FunctionalInterface
    public interface ClimateProvider {
        /** Effective ambient temperature in kelvin before clothing is applied, or NaN to defer to the fallback. */
        double ambientK(ServerPlayer player);
    }

    public record Clothing(double insulation,double wetness) {}
    @FunctionalInterface
    public interface ClothingProvider { Clothing sample(ServerPlayer player); }

    public static void registerClimate(String id,int priority,ClimateProvider provider) {
        LifeService.registerClimate(id,priority,provider);
    }

    public static void addBodyHeatK(ServerPlayer player,double deltaK) { LifeService.addBodyHeatK(player,deltaK); }
    public static void setFeverProvider(java.util.function.ToDoubleFunction<ServerPlayer> provider) { LifeService.fever = provider; }

    public static void setClothingProvider(ClothingProvider provider) { LifeService.clothing = provider; }
    public static void setRawFoodRisk(Predicate<net.minecraft.world.item.ItemStack> predicate) { LifeService.foodRisk = predicate; }
}
