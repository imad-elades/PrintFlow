package com.printflow.twin.web;

import com.printflow.twin.security.BearerRelayClient;
import com.printflow.twin.security.CurrentUser;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

/** Digital twin: a live model of the shop floor built from iot-quality (machines, telemetry) and production (backlog). */
@RestController @RequestMapping("/api/twin")
public class TwinController {
    static final String READ = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_QUALITY','ROLE_MAINTENANCE')";
    private static final Duration STALE = Duration.ofMinutes(15);
    private final BearerRelayClient relay;
    private final String iot, prod;
    private final long cacheTtlMs;
    private record CacheEntry(Map<String, Object> state, long cachedAtMs) {}
    private final ExecutorService pool = Executors.newFixedThreadPool(6);
    private final ConcurrentHashMap<String, CacheEntry> stateCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> keyLocks = new ConcurrentHashMap<>();

    @Autowired
    public TwinController(BearerRelayClient relay,
                          @Value("${printflow.services.iot-url}") String iot,
                          @Value("${printflow.services.production-url}") String prod,
                          @Value("${printflow.twin.cache-ms:2000}") long cacheTtlMs) {
        this.relay = relay; this.iot = iot; this.prod = prod; this.cacheTtlMs = Math.max(0, cacheTtlMs);
    }

    TwinController(BearerRelayClient relay, String iot, String prod) {
        this(relay, iot, prod, 2000L);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> content(Map<String, Object> page) {
        if (page == null) return List.of();
        Object c = page.get("content");
        return c instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
    }

    private static Map<String, Double> toDoubles(Map<String, Object> in) {
        Map<String, Double> o = new LinkedHashMap<>();
        in.forEach((k, v) -> { if (v instanceof Number n) o.put(k, n.doubleValue()); });
        return o;
    }

    public record NestItem(String label, Double widthCm, Double heightCm, Integer qty) {}
    public record NestRequest(Double filmWidthCm, Double marginCm, Double gapCm, Boolean allowRotation, Double printSpeedM2h, List<NestItem> items) {}

    /** Nesting of designs on a DTF film roll (shelf packing) with film length, utilisation and a time estimate. */
    @PostMapping("/nesting") @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR')")
    public ResponseEntity<Map<String, Object>> nesting(@RequestBody NestRequest req) {
        double fw = req.filmWidthCm() == null ? 58 : req.filmWidthCm(), mg = req.marginCm() == null ? 1 : req.marginCm(), gp = req.gapCm() == null ? 1 : req.gapCm();
        double speed = req.printSpeedM2h() == null ? 6 : req.printSpeedM2h();
        List<NestItem> in = req.items() == null ? List.of() : req.items();
        String bad = null;
        if (fw < 20 || fw > 120 || mg < 0 || mg > 5 || gp < 0 || gp > 10 || speed < 1 || speed > 30) bad = "Film entre 20 et 120 cm, marge 0 à 5 cm, espace 0 à 10 cm, vitesse 1 à 30 m²/h.";
        else if (in.isEmpty() || in.size() > 30) bad = "Entre 1 et 30 motifs.";
        long total = 0;
        List<NestingModel.Item> items = new ArrayList<>();
        if (bad == null) for (NestItem i : in) {
            if (i.widthCm() == null || i.heightCm() == null || i.qty() == null || i.widthCm() < 1 || i.heightCm() < 1 || i.heightCm() > 300 || i.qty() < 1 || i.qty() > 2000 || i.label() == null || i.label().isBlank() || i.label().length() > 40) { bad = "Chaque motif : nom, largeur et hauteur en cm (1 à 300), quantité 1 à 2000."; break; }
            total += i.qty(); items.add(new NestingModel.Item(i.label().trim(), i.widthCm(), i.heightCm(), i.qty()));
        }
        if (bad == null && total > NestingModel.MAX_INSTANCES) bad = "Maximum " + NestingModel.MAX_INSTANCES + " pièces au total.";
        if (bad != null) return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("detail", bad));
        try {
            Map<String, Object> r = new LinkedHashMap<>(NestingModel.pack(fw, mg, gp, items, req.allowRotation() == null || req.allowRotation()));
            double m2 = (Double) r.get("filmAreaCm2") / 10000.0;
            r.put("filmAreaM2", Math.round(m2 * 100) / 100.0);
            r.put("printMinutes", Math.round(m2 / speed * 60 * 10) / 10.0);
            r.put("inkMl", Math.round((Double) r.get("usedAreaCm2") / 10000.0 * 10 * 10) / 10.0);
            r.put("model", "Nidation par rangées (heuristique, pas optimale). Hypothèses : vitesse d'impression " + speed + " m²/h, consommation d'encre 10 mL/m² imprimé. Estimations à ajuster avec vos mesures.");
            return ResponseEntity.ok(r);
        } catch (IllegalArgumentException e) { return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("detail", e.getMessage())); }
    }

    private static Double num(Object o) { return o instanceof Number n ? n.doubleValue() : null; }

    /** The recent window plus the newest point of every machine (the latestTelemetry pass keeps the max per machine). */
    private Map<String, Object> withLatest(Map<String, Object> page, List<Map<String, Object>> latest) {
        List<Map<String, Object>> all = new ArrayList<>(content(page)); all.addAll(latest);
        return Map.of("content", all);
    }

    /** Latest point per machine; also fills {@code hist} (up to 40 most recent points per machine, oldest first). */
    private Map<String, Map<String, Object>> latestTelemetry(Map<String, Object> page, Map<String, List<Map<String, Object>>> hist) {
        Map<String, Map<String, Object>> latest = new HashMap<>();
        List<Map<String, Object>> all = new ArrayList<>(content(page));
        all.sort(Comparator.comparing(t -> String.valueOf(t.get("recordedAt"))));
        for (Map<String, Object> t : all) {
            hist.computeIfAbsent(String.valueOf(t.get("machineId")), k -> new ArrayList<>()).add(t);
            String id = String.valueOf(t.get("machineId"));
            Map<String, Object> cur = latest.get(id);
            if (cur == null || String.valueOf(t.get("recordedAt")).compareTo(String.valueOf(cur.get("recordedAt"))) > 0) latest.put(id, t);
        }
        return latest;
    }

    /** Backlog = remaining quantity of open production orders; null when production-service is unreachable. */
    private Long computeBacklog(String token) {
        try {
            long sum = 0;
            for (Map<String, Object> o : content(relay.get(prod, "/api/production-orders?size=200", token))) {
                String st = String.valueOf(o.get("status"));
                if (st.equals("PLANNED") || st.equals("RELEASED") || st.equals("IN_PROGRESS") || st.equals("PAUSED")) {
                    Double planned = num(o.get("plannedQuantity")), good = num(o.get("goodQuantity"));
                    sum += Math.max(0, Math.round((planned == null ? 0 : planned) - (good == null ? 0 : good)));
                }
            }
            return sum;
        } catch (BearerRelayClient.TransientRemoteException e) { return null; }
    }

    private static final String[] ZONES = {"IMPRESSION", "SECHAGE", "PRESSE", "AUTRE"};
    private static String zone(String type) {
        return switch (type == null ? "" : type.toUpperCase()) { case "DTF" -> ZONES[0]; case "DRYER" -> ZONES[1]; case "PRESS" -> ZONES[2]; default -> ZONES[3]; };
    }

    private static String cacheKey() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return "anon";
        String roles = auth.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .filter(a -> a != null && a.startsWith("ROLE_"))
            .sorted()
            .collect(Collectors.joining(","));
        return roles.isEmpty() ? "anon" : roles;
    }

    @GetMapping("/state") @PreAuthorize(READ)
    public Map<String, Object> state() {
        String key = cacheKey();
        long now = System.currentTimeMillis();
        CacheEntry hit = stateCache.get(key);
        if (cacheTtlMs > 0 && hit != null && (now - hit.cachedAtMs()) < cacheTtlMs) {
            return hit.state();
        }
        Object lock = keyLocks.computeIfAbsent(key, k -> new Object());
        synchronized (lock) {
            now = System.currentTimeMillis();
            hit = stateCache.get(key);
            if (cacheTtlMs > 0 && hit != null && (now - hit.cachedAtMs()) < cacheTtlMs) {
                return hit.state();
            }
            Map<String, Object> fresh = buildState();
            if (cacheTtlMs > 0) {
                if (stateCache.size() > 64) stateCache.clear();
                stateCache.put(key, new CacheEntry(fresh, System.currentTimeMillis()));
            }
            return fresh;
        }
    }

    private Map<String, Object> buildState() {
        final String token = CurrentUser.tokenValue();
        CompletableFuture<List<Map<String, Object>>> machinesFut = CompletableFuture.supplyAsync(() -> content(relay.get(iot, "/api/machines?size=100", token)), pool);
        CompletableFuture<Map<String, Object>> telPageFut = CompletableFuture.supplyAsync(() -> relay.get(iot, "/api/telemetry?size=500", token), pool);
        // B2: the newest point of EVERY machine, so a quiet machine keeps its last value instead of falling out of the 500-row window.
        CompletableFuture<List<Map<String, Object>>> latestFut = CompletableFuture.supplyAsync(() -> {
            try { return content(relay.get(iot, "/api/telemetry/latest", token)); }
            catch (RuntimeException e) { return List.<Map<String, Object>>of(); }
        }, pool);
        CompletableFuture<Long> backlogFut = CompletableFuture.supplyAsync(() -> computeBacklog(token), pool);

        List<Map<String, Object>> machines = machinesFut.join();
        Map<String, List<Map<String, Object>>> hist = new HashMap<>();
        Map<String, Map<String, Object>> tel = latestTelemetry(withLatest(telPageFut.join(), latestFut.join()), hist);
        Long b = backlogFut.join();
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Integer> perZone = new HashMap<>();
        double powerKw = 0; double totalRate = 0; int healthSum = 0, running = 0;
        for (Map<String, Object> m : machines) {
            String id = String.valueOf(m.get("id")), type = String.valueOf(m.get("type"));
            Map<String, Object> t = tel.get(id);
            String status = t != null ? String.valueOf(t.get("status")) : String.valueOf(m.get("status"));
            Double temp = t == null ? null : num(t.get("temperature")), cycle = t == null ? null : num(t.get("cycleTimeSeconds"));
            Object rec = t == null ? null : t.get("recordedAt");
            boolean stale = rec == null || Duration.between(Instant.parse(String.valueOf(rec)), Instant.now()).compareTo(STALE) > 0;
            double rate = TwinModel.unitsPerHour(status, cycle);
            int health = TwinModel.health(type, status, temp, stale);
            String z = zone(type); int idx = perZone.merge(z, 1, Integer::sum) - 1;
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", id); r.put("code", m.get("code")); r.put("name", m.get("name")); r.put("type", type);
            r.put("status", status); r.put("zone", z); r.put("slot", idx);
            r.put("temperature", temp); r.put("nominalTemperature", TwinModel.nominalTemp(type)); r.put("maxTemperature", TwinModel.maxTemp(type));
            r.put("speed", t == null ? null : num(t.get("speed"))); r.put("counter", t == null ? null : num(t.get("counter")));
            r.put("cycleTimeSeconds", cycle); r.put("unitsPerHour", Math.round(rate * 10) / 10.0);
            r.put("lastSignalAt", rec); r.put("stale", stale); r.put("health", health);
            @SuppressWarnings("unchecked") Map<String, Double> metrics = t == null || !(t.get("metrics") instanceof Map<?, ?>) ? null : toDoubles((Map<String, Object>) t.get("metrics"));
            r.put("metrics", metrics);
            List<Map<String, Object>> h = hist.getOrDefault(id, List.of()); h = h.subList(Math.max(0, h.size() - 40), h.size());
            List<Map<String, Object>> hs = new ArrayList<>(); int runN = 0; double spSum = 0; int spN = 0;
            for (Map<String, Object> p : h) { Map<String, Object> q = new LinkedHashMap<>(); q.put("t", p.get("recordedAt")); q.put("temperature", p.get("temperature")); q.put("speed", p.get("speed")); q.put("status", p.get("status")); hs.add(q); if ("RUNNING".equals(String.valueOf(p.get("status")))) { runN++; if (num(p.get("speed")) != null) { spSum += num(p.get("speed")); spN++; } } }
            r.put("history", hs);
            r.put("oee", TwinModel.oee(runN, h.size(), spN == 0 ? null : spSum / spN, metrics == null ? null : metrics.get("goodCount"), metrics == null ? null : metrics.get("rejectCount")));
            r.put("alarms", TwinModel.alarms(type, status, temp, metrics, stale));
            powerKw += metrics != null && metrics.get("powerKw") != null ? metrics.get("powerKw") : 0;
            out.add(r);
            totalRate += rate; healthSum += health; if ("RUNNING".equals(status)) running++;
        }
        Map<String, Object> kpi = new LinkedHashMap<>();
        kpi.put("machines", out.size()); kpi.put("running", running);
        kpi.put("avgHealth", out.isEmpty() ? null : Math.round((double) healthSum / out.size()));
        kpi.put("unitsPerHour", Math.round(totalRate * 10) / 10.0);
        kpi.put("powerKw", Math.round(powerKw * 10) / 10.0);
        double oeeSum = 0; int oeeN = 0, alarmN = 0;
        for (Map<String, Object> r : out) { @SuppressWarnings("unchecked") Map<String, Object> o = (Map<String, Object>) r.get("oee"); if (o != null) { oeeSum += (Double) o.get("oee"); oeeN++; } alarmN += ((List<?>) r.get("alarms")).size(); }
        kpi.put("avgOee", oeeN == 0 ? null : Math.round(oeeSum / oeeN * 10) / 10.0); kpi.put("alarms", alarmN);
        kpi.put("backlogUnits", b);
        kpi.put("hoursToClearBacklog", b == null || totalRate <= 0 ? null : Math.round(b / totalRate * 10) / 10.0);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("generatedAt", Instant.now().toString()); res.put("zones", ZONES); res.put("machines", out); res.put("kpi", kpi);
        return res;
    }

    public record SimRequest(Double speedFactor, Double hours, String machineId) {}

    /** What-if: change the speed of one machine (or all) and project output, temperature risk and backlog clearing time. */
    @PostMapping("/simulate") @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER')")
    public ResponseEntity<Map<String, Object>> simulate(@RequestBody SimRequest req) {
        double f = req.speedFactor() == null ? 1.0 : req.speedFactor(), h = req.hours() == null ? 8.0 : req.hours();
        if (f < 0.5 || f > 1.5 || h < 1 || h > 168)
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("detail", "Vitesse entre 0,5 et 1,5 et durée entre 1 et 168 heures."));
        Map<String, Object> st = state();
        @SuppressWarnings("unchecked") List<Map<String, Object>> machines = (List<Map<String, Object>>) st.get("machines");
        List<Map<String, Object>> rows = new ArrayList<>();
        double baseRate = 0, newRate = 0; long units = 0;
        for (Map<String, Object> m : machines) {
            boolean applies = req.machineId() == null || req.machineId().isBlank() || req.machineId().equals(m.get("id"));
            double ff = applies ? f : 1.0;
            Map<String, Object> sim = TwinModel.simulate(String.valueOf(m.get("type")), String.valueOf(m.get("status")), (Double) m.get("temperature"), (Double) m.get("cycleTimeSeconds"), ff, h);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", m.get("id")); r.put("code", m.get("code")); r.put("name", m.get("name")); r.put("applied", applies);
            r.put("currentUnitsPerHour", m.get("unitsPerHour")); r.putAll(sim);
            rows.add(r);
            baseRate += (Double) m.get("unitsPerHour"); newRate += (Double) sim.get("unitsPerHour"); units += (Long) sim.get("projectedUnits");
        }
        Map<String, Object> kpi = (Map<String, Object>) st.get("kpi");
        Long backlog = (Long) kpi.get("backlogUnits");
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("speedFactor", f); res.put("hours", h); res.put("machines", rows);
        res.put("currentUnitsPerHour", Math.round(baseRate * 10) / 10.0); res.put("projectedUnitsPerHour", Math.round(newRate * 10) / 10.0);
        res.put("projectedUnits", units); res.put("backlogUnits", backlog);
        res.put("hoursToClearBacklog", backlog == null || newRate <= 0 ? null : Math.round(backlog / newRate * 10) / 10.0);
        res.put("model", "Débit = 3600 / temps de cycle (machine en marche) x facteur de vitesse. Température stable = dernière mesure + (facteur - 1) x 20 % de la température nominale. Estimation, pas une garantie.");
        return ResponseEntity.ok(res);
    }
}
