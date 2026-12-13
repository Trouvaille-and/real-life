package dev.real.life;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.real.life.api.Need;
import dev.real.life.api.PlayerState;


public final class LifeModelTest {
    private static final LifeModel.Environment REST = new LifeModel.Environment(293.15, 0, 0, 0, false, false);

    void coldExposureProducesHypothermiaWithinFiveMinutes() {
        LifeModel.Step cold = advance(PlayerState.INITIAL,
                new LifeModel.Environment(268.15, 0, 0, 0, false, false), 300);

        assertTrue(cold.cold());
        assertTrue(cold.state().coreTemperatureK() < 308.25);
        assertTrue(cold.state().energyKcal() < advance(PlayerState.INITIAL, REST, 300).state().energyKcal());
    }

    void campfireWarmthReversesCoolingAndProducesSweat() {
        PlayerState cold = advance(PlayerState.INITIAL,
                new LifeModel.Environment(268.15, 0, 0, 0, false, false), 300).state();
        LifeModel.Step warm = advance(cold, new LifeModel.Environment(308.15, 0, 0, 0, false, false), 120);

        assertFalse(warm.cold());
        assertTrue(warm.state().coreTemperatureK() > 310.35);
        assertTrue(warm.state().wetness() > cold.wetness());
    }

    void dryInsulationReducesCoolingAndImmersionIncreasesIt() {
        LifeModel.Step exposed = advance(PlayerState.INITIAL,
                new LifeModel.Environment(276.15, 0, 0, 0, false, false), 90);
        LifeModel.Step clothed = advance(PlayerState.INITIAL,
                new LifeModel.Environment(276.15, 0.8, 0, 0, false, false), 90);
        LifeModel.Step immersed = advance(PlayerState.INITIAL,
                new LifeModel.Environment(276.15, 0, 0, 0, false, true), 90);

        assertTrue(clothed.state().coreTemperatureK() > exposed.state().coreTemperatureK());
        assertTrue(immersed.state().coreTemperatureK() < exposed.state().coreTemperatureK());
        assertTrue(immersed.state().wetness() > exposed.state().wetness());
    }

    void runningCostsMoreWaterAndDrinkingRestoresIt() {
        PlayerState running = advance(PlayerState.INITIAL,
                new LifeModel.Environment(293.15, 0, 0, 1, false, false), 180).state();
        PlayerState idle = advance(PlayerState.INITIAL, REST, 180).state();

        assertTrue(running.bodyWaterL() < idle.bodyWaterL());
        assertEquals(running.bodyWaterL() + 0.3,
                LifeModel.addNeed(running, Need.WATER, 0.3).bodyWaterL(), 0.00001);
        assertEquals(5.0, LifeModel.addNeed(running, Need.WATER, 100).bodyWaterL());
    }

    void idleDayUsesTwoThousandCalories() {
        assertEquals(1000.0, advance(PlayerState.INITIAL, REST, 1200).state().energyKcal(), 0.00001);
    }

    void rawFoodCausesDelayedVomitingAndLossesExactlyOnce() {
        PlayerState beforeEating = LifeModel.addNeed(PlayerState.INITIAL, Need.ENERGY, -1500);
        PlayerState eaten = LifeModel.eat(beforeEating, 100, true);

        assertTrue(eaten.nauseaSeconds() > 2);
        PlayerState beforeVomiting = advance(eaten, REST, eaten.nauseaSeconds() - 1).state();
        LifeModel.Step vomit = LifeModel.step(beforeVomiting, REST);

        assertTrue(vomit.vomited());
        assertEquals(0, vomit.state().nauseaSeconds());
        assertTrue(vomit.state().bodyWaterL() < beforeVomiting.bodyWaterL() - 0.1);
        assertTrue(vomit.state().energyKcal() < beforeVomiting.energyKcal() - 100);
        assertFalse(LifeModel.step(vomit.state(), REST).vomited());
    }

    void bladderAccidentFollowsEightGameHoursAndReliefClearsBothNeeds() {
        PlayerState full = advance(PlayerState.INITIAL, REST, 399).state();

        assertTrue(full.bladder() > 0.95);
        LifeModel.Step accident = LifeModel.step(full, REST);

        assertTrue(accident.accident());
        assertTrue(accident.state().bodyWaterL() < full.bodyWaterL() - 0.1);
        assertEquals(0, accident.state().bladder());
        assertTrue(accident.state().bowel() > 0);
        assertEquals(0, LifeModel.relieve(full).bladder());
        assertEquals(0, LifeModel.relieve(full).bowel());
    }

    void wakefulnessBuildsFatigueAndEightHoursOfRestReversesIt() {
        PlayerState tired = advance(PlayerState.INITIAL, REST, 2400).state();
        PlayerState rested = LifeModel.rested(tired, 8000);

        assertEquals(2400, tired.awakeSeconds());
        assertEquals(1.0, tired.fatigue(), 0.00001);
        assertEquals(0, rested.awakeSeconds());
        assertEquals(0.0, rested.fatigue(), 0.00001);
    }

    void saveRoundTripIncludesItsVersionAndRejectsUnknownNewerVersions() {
        PlayerState state = LifeModel.wet(LifeModel.eat(
                advance(PlayerState.INITIAL, REST, 40).state(), 250, true), 0.6);
        JsonObject encoded = PlayerState.CODEC.encodeStart(JsonOps.INSTANCE, state)
                .getOrThrow().getAsJsonObject();

        assertEquals(1, encoded.get("data_version").getAsInt());
        assertEquals(state, PlayerState.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow());

        encoded.addProperty("data_version", 2);
        assertTrue(PlayerState.CODEC.parse(JsonOps.INSTANCE, encoded).error().isPresent());
    }

    public static void main(String[] args) {
        var suite = new LifeModelTest();
        suite.coldExposureProducesHypothermiaWithinFiveMinutes();
        suite.campfireWarmthReversesCoolingAndProducesSweat();
        suite.dryInsulationReducesCoolingAndImmersionIncreasesIt();
        suite.runningCostsMoreWaterAndDrinkingRestoresIt();
        suite.idleDayUsesTwoThousandCalories();
        suite.rawFoodCausesDelayedVomitingAndLossesExactlyOnce();
        suite.bladderAccidentFollowsEightGameHoursAndReliefClearsBothNeeds();
        suite.wakefulnessBuildsFatigueAndEightHoursOfRestReversesIt();
        suite.saveRoundTripIncludesItsVersionAndRejectsUnknownNewerVersions();
        System.out.println("Life model checks passed");
    }

    private static void assertTrue(boolean condition) {
        if (!condition) throw new AssertionError("Expected true");
    }

    private static void assertFalse(boolean condition) { assertTrue(!condition); }

    private static void assertEquals(double expected,double actual) { assertEquals(expected,actual,0); }
    private static void assertEquals(double expected,double actual,double tolerance) {
        if (!(Math.abs(expected-actual) <= tolerance)) throw new AssertionError("Expected "+expected+", got "+actual);
    }

    private static void assertEquals(Object expected,Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("Expected "+expected+", got "+actual);
    }

    private static LifeModel.Step advance(PlayerState state, LifeModel.Environment environment, int seconds) {
        LifeModel.Step result = LifeModel.step(state, environment);
        for (int second = 1; second < seconds; second++) {
            result = LifeModel.step(result.state(), environment);
        }
        return result;
    }
}
