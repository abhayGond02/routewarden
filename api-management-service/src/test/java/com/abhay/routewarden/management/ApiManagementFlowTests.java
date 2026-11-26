package com.abhay.routewarden.management;

import com.jayway.jsonpath.JsonPath;
import com.abhay.routewarden.management.service.ApiKeyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests of the control plane through its REST API (in-memory H2, Kafka mocked):
 * login, tenant provisioning, route validation, API keys and what the gateway can download.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApiManagementFlowTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private KafkaTemplate<String, String> kafkaTemplate;

    @BeforeEach
    void kafkaAcceptsMessages() {
        when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenReturn(new CompletableFuture<>());
    }

    @Test
    void platformAdminCanLogIn() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"platform-admin\",\"password\":\"platform123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("PLATFORM_ADMIN"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"));
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"platform-admin\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void requestsWithoutTokenAreRejected() throws Exception {
        mockMvc.perform(get("/api/platform/organizations")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/gateway/routes")).andExpect(status().isUnauthorized());
    }

    @Test
    void tenantFlowPublishesRoutesAndApiKeysToTheGateway() throws Exception {
        String platform = login("platform-admin", "platform123");

        // 1. Platform admin creates and activates an organization with one tenant admin
        String organization = body(mockMvc.perform(post("/api/platform/organizations")
                        .header("Authorization", "Bearer " + platform)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Flow Foods\",\"slug\":\"flowfoods\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn());
        Integer organizationId = JsonPath.read(organization, "$.id");

        mockMvc.perform(post("/api/platform/organizations/" + organizationId + "/tenant-admin")
                        .header("Authorization", "Bearer " + platform)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"flowfoods-admin\",\"password\":\"flowfoods123\",\"enabled\":true}"))
                .andExpect(status().isCreated());

        mockMvc.perform(patch("/api/platform/organizations/" + organizationId + "/status")
                        .header("Authorization", "Bearer " + platform)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());

        String tenant = login("flowfoods-admin", "flowfoods123");

        // 2. A tenant cannot use platform endpoints
        mockMvc.perform(get("/api/platform/organizations").header("Authorization", "Bearer " + tenant))
                .andExpect(status().isForbidden());

        // 3. Routes must start with the tenant's own slug
        mockMvc.perform(post("/api/tenant/routes").header("Authorization", "Bearer " + tenant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(route("orders", "/someone-else/orders/**")))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/tenant/routes").header("Authorization", "Bearer " + tenant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(route("orders", "/flowfoods/orders/**")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.configurationVersion").value(1))
                .andExpect(jsonPath("$.apiKeyRequired").value(true));

        // 4. Create an API key: the plain key is returned exactly once
        String created = body(mockMvc.perform(post("/api/tenant/api-keys").header("Authorization", "Bearer " + tenant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Mobile app\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.apiKey", startsWith("gk_")))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn());
        String plainKey = JsonPath.read(created, "$.apiKey");
        Integer keyId = JsonPath.read(created, "$.id");
        assertThat(plainKey).hasSize(3 + 32);
        assertThat((String) JsonPath.read(created, "$.keyPrefix")).isEqualTo(plainKey.substring(0, 11));

        mockMvc.perform(get("/api/tenant/api-keys").header("Authorization", "Bearer " + tenant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].apiKey").doesNotExist());

        verify(kafkaTemplate, atLeastOnce()).send(eq("gateway-configuration-events"), anyString(), contains("API_KEY_CREATED"));

        // 5. The gateway account downloads the route and the key's hash (never the key itself)
        String gateway = login("gateway-service", "gateway123");

        mockMvc.perform(get("/api/gateway/routes").header("Authorization", "Bearer " + gateway))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.routeId == 'orders' && @.organizationId == " + organizationId + ")]").exists());

        String keys = body(mockMvc.perform(get("/api/gateway/api-keys").header("Authorization", "Bearer " + gateway))
                .andExpect(status().isOk()).andReturn());
        List<String> hashes = JsonPath.read(keys, "$[*].keyHash");
        assertThat(hashes).contains(ApiKeyService.sha256Hex(plainKey));
        assertThat(keys).doesNotContain(plainKey);

        // 6. Tenants cannot read the gateway endpoints
        mockMvc.perform(get("/api/gateway/api-keys").header("Authorization", "Bearer " + tenant))
                .andExpect(status().isForbidden());

        // 7. Revoking a key removes it from the gateway's list
        mockMvc.perform(delete("/api/tenant/api-keys/" + keyId).header("Authorization", "Bearer " + tenant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        String keysAfterRevoke = body(mockMvc.perform(get("/api/gateway/api-keys").header("Authorization", "Bearer " + gateway))
                .andExpect(status().isOk()).andReturn());
        assertThat(keysAfterRevoke).doesNotContain(ApiKeyService.sha256Hex(plainKey));
    }

    private String login(String username, String password) throws Exception {
        String response = body(mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn());
        return JsonPath.read(response, "$.token");
    }

    private static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString();
    }

    private static String route(String routeId, String pathPattern) {
        return "{\"routeId\":\"" + routeId + "\",\"name\":\"Orders\",\"pathPattern\":\"" + pathPattern + "\"," +
                "\"targetBaseUrl\":\"http://localhost:9090\",\"targetPathPrefix\":\"/v1/orders\"," +
                "\"requestsPerMinute\":60,\"responseTimeoutMs\":2000,\"idempotencyEnabled\":false,\"active\":true," +
                "\"allowedMethods\":[\"GET\",\"POST\"],\"headerRules\":[]}";
    }
}
