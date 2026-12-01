package com.printflow.twin;

import static org.junit.jupiter.api.Assertions.*;
import com.printflow.twin.web.NestingModel;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NestingModelTest {
    @SuppressWarnings("unchecked")
    @Test void packsRowsWithoutOverlapAndInsideFilm() {
        var r = NestingModel.pack(58, 1, 1, List.of(new NestingModel.Item("A4", 21, 29.7, 12), new NestingModel.Item("Logo", 10, 10, 30)), true);
        var pl = (List<Map<String, Object>>) r.get("placements");
        assertEquals(42, pl.size()); assertEquals(42, r.get("pieces"));
        for (var p : pl) { double x = (Double) p.get("x"), w = (Double) p.get("w"); assertTrue(x >= 1 && x + w <= 57.0001, "inside film width"); }
        for (int i = 0; i < pl.size(); i++) for (int j = i + 1; j < pl.size(); j++) assertFalse(overlap(pl.get(i), pl.get(j)), "no overlap " + i + "/" + j);
        double u = (Double) r.get("utilizationPercent"); assertTrue(u > 40 && u <= 100, "utilisation " + u);
    }
    @Test void rotatesWhenTooWide() {
        var r = NestingModel.pack(58, 1, 1, List.of(new NestingModel.Item("Banniere", 70, 20, 1)), true);
        assertEquals(1, r.get("pieces"));
        assertThrows(IllegalArgumentException.class, () -> NestingModel.pack(58, 1, 1, List.of(new NestingModel.Item("Banniere", 70, 20, 1)), false));
        assertThrows(IllegalArgumentException.class, () -> NestingModel.pack(58, 1, 1, List.of(new NestingModel.Item("Enorme", 90, 80, 1)), true));
    }
    @Test void lengthMatchesRows() {
        // three 25 cm wide pieces: two per row (1 + 25 + 1 + 25 = 52 <= 57), so two rows of 10 cm
        var r = NestingModel.pack(58, 1, 1, List.of(new NestingModel.Item("P", 25, 10, 3)), true);
        assertEquals(1 + 10 + 1 + 10 + 1, (Double) r.get("filmLengthCm"), 0.01);
    }
    private static boolean overlap(Map<String, Object> a, Map<String, Object> b) {
        double ax = (Double) a.get("x"), ay = (Double) a.get("y"), aw = (Double) a.get("w"), ah = (Double) a.get("h");
        double bx = (Double) b.get("x"), by = (Double) b.get("y"), bw = (Double) b.get("w"), bh = (Double) b.get("h");
        return ax < bx + bw - 1e-6 && bx < ax + aw - 1e-6 && ay < by + bh - 1e-6 && by < ay + ah - 1e-6;
    }
}
