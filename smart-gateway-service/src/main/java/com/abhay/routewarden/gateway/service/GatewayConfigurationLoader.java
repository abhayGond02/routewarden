package com.abhay.routewarden.gateway.service;

import com.abhay.routewarden.gateway.client.ManagementApiClient;
import com.abhay.routewarden.gateway.dto.GatewayApiKey;
import com.abhay.routewarden.gateway.dto.GatewayRoute;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Loads the gateway configuration (routes + API keys) from API Management:
 *   - once when the gateway starts,
 *   - every time a configuration-change event arrives from Kafka,
 *   - and every 30 seconds as a safety net, in case an event was missed or
 *     API Management was not running when the gateway started.
 */
@Component
public class GatewayConfigurationLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(GatewayConfigurationLoader.class);

    private final ManagementApiClient managementApiClient;
    private final RouteRegistry routeRegistry;
    private final ApiKeyRegistry apiKeyRegistry;

    public GatewayConfigurationLoader(ManagementApiClient managementApiClient,
                                      RouteRegistry routeRegistry, ApiKeyRegistry apiKeyRegistry) {

        this.managementApiClient = managementApiClient;
        this.routeRegistry = routeRegistry;
        this.apiKeyRegistry = apiKeyRegistry;
    }

    @Override
    public void run(ApplicationArguments arguments) {
       refreshSafely();
    }

    @Scheduled(initialDelayString = "${gateway.configuration.refresh-interval-ms:30000}",
            fixedDelayString = "${gateway.configuration.refresh-interval-ms:30000}")
    public void scheduledRefresh() {
        refreshSafely();
    }

    public synchronized void refresh() {
        List<GatewayRoute> routes = managementApiClient.fetchActiveRoutes();
        List<GatewayApiKey> apiKeys = managementApiClient.fetchActiveApiKeys();

        routeRegistry.replaceAll(routes);
        apiKeyRegistry.replaceAll(apiKeys);

        String summary = routes.size() + " active routes, " + apiKeys.size() + " active API keys";
        if(!summary.equals(lastSummary)) {
            log.info("Gateway configuration loaded: {}", summary);
            lastSummary = summary;
        }
        else {
            log.debug("Gateway configuration refreshed: {}", summary);
        }
    }

    private String lastSummary;

    /** Like {@link #refresh()} but never throws: the gateway keeps its last known configuration. */
    public boolean refreshSafely() {
        try {
            refresh();
            return true;
        }
        catch(RuntimeException exception) {
            log.warn("Could not load gateway configuration from API Management ({}). " +
                    "Keeping the previous configuration and retrying later.", exception.getMessage());
            return false;
        }
    }
}
