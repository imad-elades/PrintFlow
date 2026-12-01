package com.printflow.twin.web;

import java.util.*;

/**
 * Nesting ("nidation") of designs on a DTF film roll: shelf packing, pure and deterministic.
 * Designs are sorted by height, placed left to right in rows across the film width; a design may be rotated 90 degrees when it only fits that way.
 * This is a heuristic (not an optimal packer): the utilisation it reports is what this layout achieves.
 */
public final class NestingModel {
    private NestingModel() {}

    public record Item(String label, double widthCm, double heightCm, int qty) {}

    public static final int MAX_INSTANCES = 2000;

    public static Map<String, Object> pack(double filmWidthCm, double marginCm, double gapCm, List<Item> items, boolean allowRotation) {
        double usable = filmWidthCm - 2 * marginCm;
        List<double[]> todo = new ArrayList<>();   // w, h, itemIndex
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            for (int k = 0; k < it.qty(); k++) todo.add(new double[]{it.widthCm(), it.heightCm(), i});
        }
        List<String> errors = new ArrayList<>();
        for (double[] d : todo) {
            if (d[0] > usable) {
                if (allowRotation && d[1] <= usable) { double t = d[0]; d[0] = d[1]; d[1] = t; } else errors.add(items.get((int) d[2]).label());
            }
        }
        if (!errors.isEmpty()) throw new IllegalArgumentException("Trop large pour le film : " + String.join(", ", new LinkedHashSet<>(errors)));
        todo.sort((a, b) -> Double.compare(b[1], a[1]));
        List<Map<String, Object>> placed = new ArrayList<>();
        double y = marginCm, rowX = marginCm, rowH = 0, area = 0;
        for (double[] d : todo) {
            if (rowX > marginCm && rowX + d[0] > filmWidthCm - marginCm + 1e-9) { y += rowH + gapCm; rowX = marginCm; rowH = 0; }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("label", items.get((int) d[2]).label()); p.put("item", (int) d[2]);
            p.put("x", round(rowX)); p.put("y", round(y)); p.put("w", round(d[0])); p.put("h", round(d[1]));
            placed.add(p);
            rowX += d[0] + gapCm; rowH = Math.max(rowH, d[1]); area += d[0] * d[1];
        }
        double length = placed.isEmpty() ? 0 : y + rowH + marginCm;
        double filmArea = filmWidthCm * length;
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("filmWidthCm", filmWidthCm); res.put("filmLengthCm", round(length)); res.put("pieces", placed.size());
        res.put("usedAreaCm2", round(area)); res.put("filmAreaCm2", round(filmArea));
        res.put("utilizationPercent", filmArea <= 0 ? 0 : round(100 * area / filmArea));
        res.put("wasteCm2", round(filmArea - area));
        boolean cut = placed.size() > 400;
        res.put("placements", cut ? placed.subList(0, 400) : placed); res.put("truncated", cut);
        return res;
    }

    private static double round(double v) { return Math.round(v * 10) / 10.0; }
}
