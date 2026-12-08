package com.printflow.odooconnector.printflow;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * PrintFlow side: service URLs (read-only use) and how the connector authenticates on Keycloak.
 * <ul>
 *   <li>{@code bot-user} (CADRAGE §7 Q3, option a): dedicated technical user (like twin-site), password grant on
 *       the public client printflow-cli. Works today: ROLE_SALES can read order details, customers and catalog.</li>
 *   <li>{@code service-account} (option b): client-credentials of printflow-services (ROLE_SERVICE). Cleaner, but
 *       needs ROLE_SERVICE read access on order detail and customers (a change owned by the service authors).</li>
 * </ul>
 */
@ConfigurationProperties("printflow")
public record PrintFlowProperties(Services services, Auth auth) {

    public record Services(String order, String customer, String catalog, String inventory) {}

    public record Auth(String mode, String tokenUri, String clientId, String clientSecret, String username, String password) {

        public static final String BOT_USER = "bot-user";
        public static final String SERVICE_ACCOUNT = "service-account";

        public boolean serviceAccount() { return SERVICE_ACCOUNT.equals(mode); }

        /**
         * The same Keycloak, as the service account printflow-services (ROLE_SERVICE). Flow F3 reads stock with it
         * whatever the main mode: ROLE_SERVICE may already read inventory, the bot user (ROLE_SALES) may not.
         */
        public Auth asServiceAccount() {
            return new Auth(SERVICE_ACCOUNT, tokenUri, serviceAccount() ? clientId : null, clientSecret, null, null);
        }

        /** printflow-cli for the bot user, printflow-services for the service account, unless set explicitly. */
        public String effectiveClientId() {
            if (clientId != null && !clientId.isBlank()) return clientId;
            return serviceAccount() ? "printflow-services" : "printflow-cli";
        }

        /** Called at startup only when the connector is enabled: a disabled connector needs no credentials. */
        public void validate() {
            if (!BOT_USER.equals(mode) && !SERVICE_ACCOUNT.equals(mode)) {
                throw new IllegalStateException("PRINTFLOW_AUTH_MODE must be '" + BOT_USER + "' or '" + SERVICE_ACCOUNT + "', got '" + mode + "'");
            }
            require(tokenUri, "KEYCLOAK_TOKEN_URI");
            if (serviceAccount()) {
                require(clientSecret, "SERVICE_CLIENT_SECRET");
            } else {
                require(username, "ODOO_BOT_USER");
                require(password, "ODOO_BOT_PASSWORD");
            }
        }

        private static void require(String value, String env) {
            if (value == null || value.isBlank()) {
                throw new IllegalStateException(env + " must be set when ODOO_ENABLED=true");
            }
        }

        @Override
        public String toString() {
            return "Auth[mode=" + mode + ", tokenUri=" + tokenUri + ", clientId=" + effectiveClientId() + ", username=" + username + "]";
        }
    }
}
