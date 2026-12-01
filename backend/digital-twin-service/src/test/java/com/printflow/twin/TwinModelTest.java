package com.printflow.twin;

import static org.junit.jupiter.api.Assertions.*;
import com.printflow.twin.web.TwinModel;
import org.junit.jupiter.api.Test;

class TwinModelTest {
    @Test void throughputOnlyWhenRunning() { assertEquals(112.5, TwinModel.unitsPerHour("RUNNING", 32.0), 0.001); assertEquals(0, TwinModel.unitsPerHour("IDLE", 32.0)); assertEquals(0, TwinModel.unitsPerHour("RUNNING", null)); }
    @Test void healthPenalties() {
        assertEquals(100, TwinModel.health("DTF", "RUNNING", 55.0, false));
        assertEquals(60, TwinModel.health("DTF", "ERROR", 55.0, false));
        assertEquals(85, TwinModel.health("DTF", "RUNNING", 55.0, true));
        assertEquals(60, TwinModel.health("DTF", "RUNNING", 68.75, false));
        assertEquals(5, TwinModel.health("DTF", "ERROR", 90.0, true), "40+40+15 penalties clamp at 5");
    }
    @Test void riskLevels() { assertEquals("FAIBLE", TwinModel.risk("DTF", 56)); assertEquals("MOYEN", TwinModel.risk("DTF", 65)); assertEquals("ELEVE", TwinModel.risk("DTF", 69)); }
    @Test void simulationScalesLinearly() {
        java.util.Map<String, Object> a = TwinModel.simulate("DTF", "RUNNING", 55.0, 36.0, 1.0, 8);
        java.util.Map<String, Object> b = TwinModel.simulate("DTF", "RUNNING", 55.0, 36.0, 1.5, 8);
        assertEquals(800L, a.get("projectedUnits")); assertEquals(1200L, b.get("projectedUnits"));
        assertTrue((Double) b.get("projectedTemperature") > (Double) a.get("projectedTemperature"));
    }

    @Test void alarmsFromChannels() {
        var a = TwinModel.alarms("DTF", "RUNNING", 56.0, java.util.Map.of("inkW", 12.0, "inkC", 3.0, "filmRemainingM", 8.0), false);
        assertEquals(3, a.size());
        assertTrue(a.stream().anyMatch(x -> x.get("level").equals("CRITIQUE") && x.get("text").contains("cyan")));
        assertTrue(a.stream().anyMatch(x -> x.get("text").contains("blanc")));
        assertTrue(TwinModel.alarms("PRESS", "RUNNING", 170.0, java.util.Map.of("pressureBar", 6.8), false).stream().anyMatch(x -> x.get("text").contains("Pression")));
        assertTrue(TwinModel.alarms("DTF", "RUNNING", 55.0, null, false).isEmpty());
        assertEquals("CRITIQUE", TwinModel.alarms("DTF", "ERROR", 90.0, null, true).get(0).get("level"));
    }
    @Test void oeeIsProductOfThree() {
        var o = TwinModel.oee(8, 10, 0.9, 95.0, 5.0);
        assertEquals(80.0, (Double) o.get("availability"), 0.01); assertEquals(90.0, (Double) o.get("performance"), 0.01); assertEquals(95.0, (Double) o.get("quality"), 0.01);
        assertEquals(68.4, (Double) o.get("oee"), 0.05);
        assertNull(TwinModel.oee(0, 0, null, null, null));
    }
}
