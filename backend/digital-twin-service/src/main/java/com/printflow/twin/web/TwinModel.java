package com.printflow.twin.web;

import java.util.*;

/**
 * Pure, deterministic twin model (no I/O, unit-testable). Documented assumptions:
 *  - nominal operating temperature per machine type, max safe = nominal * 1.25;
 *  - throughput (units/h) = 3600 / cycleTimeSeconds while RUNNING, else 0;
 *  - speed factor f scales throughput linearly and shifts steady temperature by (f - 1) * 0.20 * nominal;
 *  - health 0..100: starts at 100, minus 40 for ERROR, 25 for STOPPED/MAINTENANCE, up to 40 for overheating, 15 if data is stale.
 */
public final class TwinModel {
    private TwinModel() {}

    public static double nominalTemp(String type) {
        return switch (type == null ? "" : type.toUpperCase()) { case "DTF" -> 55; case "DRYER" -> 160; case "PRESS" -> 170; default -> 60; };
    }
    public static double maxTemp(String type) { return nominalTemp(type) * 1.25; }

    public static double unitsPerHour(String status, Double cycleSeconds) {
        if (!"RUNNING".equals(status) || cycleSeconds == null || cycleSeconds <= 0) return 0;
        return 3600.0 / cycleSeconds;
    }

    public static int health(String type, String status, Double temp, boolean stale) {
        double h = 100;
        if ("ERROR".equals(status)) h -= 40;
        else if ("STOPPED".equals(status) || "MAINTENANCE".equals(status)) h -= 25;
        if (temp != null) {
            double nom = nominalTemp(type), max = maxTemp(type);
            if (temp > nom) h -= Math.min(40, 40 * (temp - nom) / (max - nom));
        }
        if (stale) h -= 15;
        return (int) Math.max(0, Math.round(h));
    }

    public static String risk(String type, double projectedTemp) {
        double max = maxTemp(type), nom = nominalTemp(type);
        if (projectedTemp >= max) return "ELEVE";
        if (projectedTemp > nom + 0.6 * (max - nom)) return "MOYEN";
        return "FAIBLE";
    }

    /** Projection of one machine over {@code hours} at {@code speedFactor}. */
    public static Map<String, Object> simulate(String type, String status, Double temp, Double cycleSeconds, double speedFactor, double hours) {
        double nom = nominalTemp(type);
        double base = temp != null ? temp : nom;
        double projTemp = base + (speedFactor - 1.0) * 0.20 * nom;
        double rate = unitsPerHour(status, cycleSeconds) * speedFactor;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("unitsPerHour", Math.round(rate * 10) / 10.0);
        m.put("projectedUnits", Math.round(rate * hours));
        m.put("projectedTemperature", Math.round(projTemp * 10) / 10.0);
        m.put("overheatRisk", risk(type, projTemp));
        return m;
    }

    private static double m(Map<String, Double> x, String k) { Double v = x == null ? null : x.get(k); return v == null ? Double.NaN : v; }

    /** Alarms from the machine channels. Thresholds: ink < 15 % (< 5 % critical), film < 10 m, pressure outside 4-6 bar (press), waste tank > 85 %, vibration > 7 mm/s, overheating, error state, stale data. */
    public static List<Map<String, String>> alarms(String type, String status, Double temp, Map<String, Double> x, boolean stale) {
        List<Map<String, String>> out = new ArrayList<>();
        java.util.function.BiConsumer<String, String> add = (lvl, txt) -> out.add(Map.of("level", lvl, "text", txt));
        if ("ERROR".equals(status)) add.accept("CRITIQUE", "Machine en erreur");
        if ("STOPPED".equals(status)) add.accept("ALERTE", "Machine arrêtée");
        if ("MAINTENANCE".equals(status)) add.accept("INFO", "Machine en maintenance");
        if (stale) add.accept("ALERTE", "Aucun signal récent");
        if (temp != null && temp >= maxTemp(type)) add.accept("CRITIQUE", "Surchauffe : " + temp + " °C");
        else if (temp != null && temp > nominalTemp(type) + 0.6 * (maxTemp(type) - nominalTemp(type))) add.accept("ALERTE", "Température élevée : " + temp + " °C");
        for (String[] ink : new String[][]{{"inkC", "cyan"}, {"inkM", "magenta"}, {"inkY", "jaune"}, {"inkK", "noir"}, {"inkW", "blanc"}}) {
            double v = m(x, ink[0]);
            if (!Double.isNaN(v) && v < 5) add.accept("CRITIQUE", "Encre " + ink[1] + " presque vide (" + Math.round(v) + " %)");
            else if (!Double.isNaN(v) && v < 15) add.accept("ALERTE", "Encre " + ink[1] + " basse (" + Math.round(v) + " %)");
        }
        double film = m(x, "filmRemainingM"); if (!Double.isNaN(film) && film < 10) add.accept("ALERTE", "Film bientôt épuisé (" + Math.round(film) + " m)");
        double waste = m(x, "wasteTankPct"); if (!Double.isNaN(waste) && waste > 85) add.accept("ALERTE", "Bac de récupération presque plein (" + Math.round(waste) + " %)");
        double bar = m(x, "pressureBar"); if ("PRESS".equalsIgnoreCase(type) && !Double.isNaN(bar) && "RUNNING".equals(status) && (bar < 4 || bar > 6)) add.accept("ALERTE", "Pression hors plage 4 à 6 bar (" + bar + ")");
        double vib = m(x, "vibrationMms"); if (!Double.isNaN(vib) && vib > 7) add.accept("ALERTE", "Vibrations élevées (" + vib + " mm/s)");
        return out;
    }

    /**
     * OEE = availability x performance x quality, each 0..1. availability = share of recent samples in RUNNING;
     * performance = measured speed ratio (capped at 1); quality = good / (good + reject) from the counters (1 when unknown).
     * Returns null when there is no history.
     */
    public static Map<String, Object> oee(int runningSamples, int samples, Double speed, Double good, Double reject) {
        if (samples <= 0) return null;
        double a = (double) runningSamples / samples;
        double p = speed == null ? (runningSamples > 0 ? 1.0 : 0.0) : Math.max(0, Math.min(1, speed));
        double q = (good == null || reject == null || good + reject <= 0) ? 1.0 : good / (good + reject);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("availability", Math.round(a * 1000) / 10.0); r.put("performance", Math.round(p * 1000) / 10.0);
        r.put("quality", Math.round(q * 1000) / 10.0); r.put("oee", Math.round(a * p * q * 1000) / 10.0);
        return r;
    }
}
