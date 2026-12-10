package com.campusresolve.cli;

import com.campusresolve.CampusResolveApplication;
import com.campusresolve.service.contracts.AdminGovernanceService;
import com.campusresolve.service.contracts.AdminGovernanceService.ProvisionUserCommand;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * Headless Encrypted Vault CLI entry point invoked by `npm run vault:add-user` when the server is offline.
 * Strictly provisions non-admin accounts only (COMPLAINT_STAFF, TEACHER, STUDENT); Admin creation is forbidden.
 */
public final class VaultUserCli {

    private VaultUserCli() {}

    public static void main(String[] args) {
        PrintStream realOut = System.out;
        PrintStream realErr = System.err;

        String action = System.getenv("CAMPUSRESOLVE_CLI_ACTION");
        boolean isListAction = "LIST".equalsIgnoreCase(action != null ? action.trim() : "");
        String encodedPayload = System.getenv("CAMPUSRESOLVE_CLI_PAYLOAD_B64");
        if (!isListAction && (encodedPayload == null || encodedPayload.isBlank())) {
            realErr.println("VAULT_CLI_ERROR:Missing CAMPUSRESOLVE_CLI_PAYLOAD_B64 environment payload.");
            realErr.flush();
            System.exit(1);
        }

        int exitCode = 0;
        SpringApplication app = new SpringApplication(CampusResolveApplication.class);
        try (ConfigurableApplicationContext ctx = app.run(
                "--server.port=0",
                "--spring.main.banner-mode=off",
                "--logging.level.root=OFF")) {

            ObjectMapper mapper = ctx.getBean(ObjectMapper.class);
            AdminGovernanceService governanceService = ctx.getBean(AdminGovernanceService.class);

            Map<String, Object> result;
            if (isListAction) {
                result = governanceService.getVaultCredentialsSummary();
            } else {
                String json = new String(Base64.getDecoder().decode(encodedPayload.trim()), StandardCharsets.UTF_8);
                JsonNode node = mapper.readTree(json);
                ProvisionUserCommand cmd = new ProvisionUserCommand(
                        node.path("targetType").asText(""),
                        node.path("name").asText(""),
                        node.path("idOrSerial").asText(""),
                        node.path("email").asText(""),
                        node.path("branch").asText(""),
                        node.path("department").asText(""),
                        node.path("phoneNumber").asText(""),
                        node.path("secretOrPassword").asText("")
                );
                result = governanceService.provisionEncryptedUser(cmd);
            }
            realOut.println("VAULT_CLI_RESULT:" + mapper.writeValueAsString(result));
            realOut.flush();
        } catch (Exception e) {
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root && (root.getMessage() == null || root.getMessage().isBlank())) {
                root = root.getCause();
            }
            String msg = e.getMessage() != null && !e.getMessage().isBlank()
                    ? e.getMessage()
                    : (root.getMessage() != null ? root.getMessage() : e.getClass().getSimpleName());
            realErr.println("VAULT_CLI_ERROR:" + msg.replaceAll("[\\r\\n]+", " "));
            realErr.flush();
            exitCode = 1;
        }
        System.exit(exitCode);
    }
}
