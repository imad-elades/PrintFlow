package com.printflow.assistant.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.printflow.assistant.security.BearerRelayClient;
import com.printflow.assistant.security.CurrentUser;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Role-aware assistant that works WITHOUT any language model (no key, no network): rule-based answers about the
 * caller's role, screens and business rules, plus live figures read with the caller's own token (so a role only
 * ever hears about data it may read). When an administrator configures a real model, ChatService uses it instead.
 */
@Component
public class BuiltinAssistant {
    public static final String NAME = "Aide intégrée", MODEL = "règles + données en direct";

    /** role -> [title, what you do here, screens]. Roles are checked in this order (most specific first). */
    private static final LinkedHashMap<String, String[]> ROLES = new LinkedHashMap<>();
    static {
        ROLES.put("ADMIN", new String[]{"administrateur", "Vous voyez tout : utilisateurs et rôles, paiements (Paiements), assistant IA (Assistant IA), jumeau numérique et tous les écrans de l'atelier.", "Tableau de bord, Paiements, Assistant IA, Jumeau numérique"});
        ROLES.put("MANAGER", new String[]{"direction", "Vous suivez les chiffres : commandes, production, stocks, qualité, paiements. Vous consultez, la saisie reste aux autres rôles.", "Tableau de bord, Commandes, Paiements, Jumeau numérique"});
        ROLES.put("SALES", new String[]{"commercial", "Vous gérez clients, catalogue, visuels, devis et commandes, et vous encaissez les paiements à la livraison ou par virement.", "Clients, Devis, Visuels, Commandes, Paiements"});
        ROLES.put("PRODUCTION_MANAGER", new String[]{"responsable de production", "Vous planifiez et lancez les ordres de fabrication, suivez les retards, les stocks et l'état des machines.", "Production, Atelier live, Jumeau numérique, Stocks"});
        ROLES.put("OPERATOR", new String[]{"opérateur", "Vous exécutez vos tâches de fabrication (Mes tâches), déclarez les incidents et les quantités produites.", "Mes tâches, Production, Atelier live, Incidents"});
        ROLES.put("WAREHOUSE", new String[]{"magasinier", "Vous suivez les stocks, les seuils et enregistrez les mouvements (réception, sortie, ajustement).", "Stocks, Mouvements, Articles"});
        ROLES.put("QUALITY", new String[]{"qualité", "Vous enregistrez les inspections, suivez les défauts (Pareto) et validez la qualité avant que la commande soit prête (RG08).", "Qualité, Inspections, Incidents"});
        ROLES.put("MAINTENANCE", new String[]{"maintenance", "Vous traitez les demandes de maintenance et surveillez les machines et leur télémétrie.", "Maintenance, Machines, Télémétrie, Atelier live"});
        ROLES.put("CUSTOMER", new String[]{"client", "Vous choisissez des produits dans la Boutique, personnalisez, payez (carte, PayPal, CMI, YouCan Pay, à la livraison, virement) et suivez vos commandes dans Mes commandes.", "Boutique, Mes commandes"});
    }

    private final BearerRelayClient relay;
    private final String order, production, inventory, iot;

    public BuiltinAssistant(BearerRelayClient relay,
                            @Value("${printflow.services.order:http://localhost:8083}") String order,
                            @Value("${printflow.services.production:http://localhost:8084}") String production,
                            @Value("${printflow.services.inventory:http://localhost:8085}") String inventory,
                            @Value("${printflow.services.iot:http://localhost:8086}") String iot) {
        this.relay = relay; this.order = order; this.production = production; this.inventory = inventory; this.iot = iot;
    }

    public record Answer(String text, List<String> sources) {}

    static String primaryRole(Set<String> roles) {
        for (String r : ROLES.keySet()) if (roles.contains("ROLE_" + r)) return r;
        return null;
    }

    private JsonNode live(String base, String path, List<String> sources, String name) {
        try { JsonNode n = relay.get(base, path, JsonNode.class); if (n != null) sources.add(name); return n; }
        catch (RuntimeException e) { return null; }
    }
    private static final java.util.Map<String, String> RULES_FR = java.util.Map.ofEntries(
        java.util.Map.entry("RG01", "une commande confirmée exige un client, au moins une ligne, une quantité positive et les spécifications."),
        java.util.Map.entry("RG02", "aucun lancement en production sans visuel approuvé."),
        java.util.Map.entry("RG03", "un ordre de fabrication référence la commande uniquement par son identifiant."),
        java.util.Map.entry("RG04", "les réservations de stock sont traçables et le stock disponible ne devient jamais négatif."),
        java.util.Map.entry("RG05", "les mouvements de stock sont un historique : une correction est un nouvel ajustement."),
        java.util.Map.entry("RG06", "la clôture d'une opération exige une quantité."),
        java.util.Map.entry("RG07", "les quantités bonnes et rebutées doivent être cohérentes avec la quantité terminée."),
        java.util.Map.entry("RG08", "une commande passe PRÊTE seulement après clôture de la production et validation qualité."),
        java.util.Map.entry("RG09", "un opérateur est limité par son rôle et ses affectations."),
        java.util.Map.entry("RG10", "la télémétrie est horodatée et liée à une machine connue."),
        java.util.Map.entry("RG11", "chaque changement de statut est historisé avec auteur et date."),
        java.util.Map.entry("RG12", "les rôles vivent dans Keycloak et sont appliqués par le backend."));
    private static final java.util.Map<String, String> STATUS_FR = java.util.Map.of("DRAFT","brouillon","CONFIRMED","confirmée","IN_PRODUCTION","en production","QUALITY_CHECK","contrôle qualité","READY","prête","SHIPPED","expédiée","DELIVERED","livrée","CANCELLED","annulée");
    private static boolean has(String q, String... w) { for (String s : w) if (q.contains(s)) return true; return false; }

    public Answer answer(String question) {
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
        String role = primaryRole(CurrentUser.roles());
        String[] g = role == null ? null : ROLES.get(role);
        List<String> sources = new ArrayList<>(List.of("Guide du rôle"));
        StringBuilder sb = new StringBuilder();
        boolean answered = false;
        boolean staff = role != null && !role.equals("CUSTOMER");

        if (has(q, "retard", "late")) {
            JsonNode n = staff ? live(production, "/api/production-orders/late", sources, "Production en retard") : null;
            if (n == null) sb.append("Je ne peux pas lire les retards de production avec votre rôle ou le service est indisponible.\n");
            else { int c = n.isArray() ? n.size() : n.path("content").size(); sb.append(c == 0 ? "Aucun ordre de fabrication n'est en retard." : c + " ordre(s) de fabrication en retard. Ouvrez Production pour les voir.").append("\n"); }
            answered = true;
        }
        if (has(q, "stock", "seuil", "matière", "matiere")) {
            JsonNode n = staff ? live(inventory, "/api/stock-alerts", sources, "Alertes stock") : null;
            if (n == null) sb.append("Les stocks ne sont pas accessibles avec votre rôle (ou service indisponible).\n");
            else { int c = n.isArray() ? n.size() : n.path("content").size(); sb.append(c == 0 ? "Aucun article n'est sous son seuil minimum." : c + " article(s) sous le seuil minimum. Ouvrez Stocks.").append("\n"); }
            answered = true;
        }
        if (has(q, "commande", "order") && !has(q, "comment", "créer", "creer", "retard")) {
            JsonNode n = staff ? live(order, "/api/orders/stats", sources, "Statistiques commandes") : null;
            if (n == null) sb.append("Je ne peux pas lire les statistiques de commandes avec votre rôle.\n");
            else { long total = 0; StringBuilder d = new StringBuilder(); var it = n.fields(); while (it.hasNext()) { var e = it.next(); long v = e.getValue().asLong(); total += v; if (v > 0) d.append(STATUS_FR.getOrDefault(e.getKey(), e.getKey())).append(" ").append(v).append(", "); }
                sb.append(total).append(" commande(s) au total : ").append(d.length() > 2 ? d.substring(0, d.length() - 2) : "aucune").append(".\n"); }
            answered = true;
        }
        if (has(q, "qualité", "qualite", "défaut", "defaut", "conformité")) {
            JsonNode n = staff ? live(iot, "/api/quality/kpis", sources, "KPI qualité") : null;
            if (n == null) sb.append("Les indicateurs qualité ne sont pas accessibles avec votre rôle.\n");
            else sb.append("Qualité : ").append(n.path("inspectedTotal").asLong()).append(" pièces inspectées, ").append(n.path("defectTotal").asLong()).append(" défectueuses, conformité ").append(String.format(Locale.FRANCE, "%.1f", n.path("conformityRate").asDouble() * 100)).append(" %.\n");
            answered = true;
        }
        if (has(q, "machine", "panne", "télémétrie", "telemetrie")) {
            JsonNode n = staff ? live(iot, "/api/machines?size=50", sources, "Machines") : null;
            if (n == null) sb.append("Les machines ne sont pas accessibles avec votre rôle.\n");
            else { Map<String, Integer> by = new TreeMap<>(); for (JsonNode m : n.path("content")) by.merge(m.path("status").asText("?"), 1, Integer::sum);
                sb.append(by.isEmpty() ? "Aucune machine enregistrée." : "Machines par état : " + by + ". Le Jumeau numérique les montre en 3D.").append("\n"); }
            answered = true;
        }
        if (has(q, "payer", "paiement", "payment", "carte", "cmi", "paypal")) {
            sb.append(role != null && role.equals("CUSTOMER")
                ? "Pour payer : Mes commandes, bouton « Payer », puis choisissez la méthode disponible (carte, PayPal, CMI, YouCan Pay, à la livraison ou virement). Un reçu est envoyé par e-mail.\n"
                : "Les paiements : écran Paiements (admin, direction, commercial). Les paiements à la livraison et par virement se valident à la main (Encaisser / Virement reçu).\n");
            answered = true;
        }
        if (has(q, "comment créer", "comment creer", "créer une commande", "nouvelle commande")) {
            sb.append("Créer une commande : Commandes, « Nouvelle commande » (assistant en 3 étapes : client, lignes, validation). Il faut un client, au moins une ligne avec quantité positive et les spécifications (RG01). La production ne se lance qu'avec un visuel approuvé (RG02).\n");
            answered = true;
        }
        var rg = java.util.regex.Pattern.compile("rg ?(\\d{1,2})").matcher(q);
        if (rg.find()) {
            String code = String.format("RG%02d", Integer.parseInt(rg.group(1)));
            String fr = RULES_FR.get(code); if (fr != null) { sb.append(code).append(" : ").append(fr).append("\n"); answered = true; }
            if (!answered) sb.append("Je ne connais pas la règle ").append(code).append(". Les règles vont de RG01 à RG12.\n");
            answered = true;
        }
        if (!answered || has(q, "mon rôle", "mon role", "que puis-je", "aide", "bonjour", "salut")) {
            if (g == null) sb.append("Je ne reconnais aucun rôle PrintFlow sur ce compte.\n");
            else sb.append("Vous êtes ").append(g[0]).append(". ").append(g[1]).append("\nÉcrans utiles : ").append(g[2]).append(".\n");
            if (!answered) sb.append("Je n'ai pas de modèle de langage branché : je réponds aux questions sur vos écrans, les règles RG01 à RG12, les retards, stocks, commandes, qualité, machines et paiements. Un administrateur peut ajouter un modèle dans Assistant IA pour des réponses libres.\n");
        }
        return new Answer(sb.toString().trim(), sources);
    }
}
