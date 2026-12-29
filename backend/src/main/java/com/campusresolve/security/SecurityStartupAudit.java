package com.campusresolve.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Startup cryptographic configuration guard.
 * Logs prominent warnings if development fallback secrets are active, and fails startup
 * fast when `REQUIRE_CUSTOM_SECRETS=true` is enabled in production deployments.
 */
@Component
public class SecurityStartupAudit implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SecurityStartupAudit.class);

    private final CredentialCryptoService cryptoService;
    private final JwtService jwtService;
    private final boolean requireCustomSecrets;

    public SecurityStartupAudit(
            CredentialCryptoService cryptoService,
            JwtService jwtService,
            @Value("${app.security.require-custom-secrets:false}") boolean requireCustomSecrets) {
        this.cryptoService = cryptoService;
        this.jwtService = jwtService;
        this.requireCustomSecrets = requireCustomSecrets;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean defaultCrypto = cryptoService.isUsingDefaultMasterSecret();
        boolean defaultJwt = jwtService.isUsingDefaultSecret();

        if (!cryptoService.verifyCryptographicSelfTest()) {
            throw new IllegalStateException("Cryptographic self-test failed! Aborting startup.");
        }

        if (defaultCrypto || defaultJwt) {
            String msg = "Default development secret(s) detected (crypto=" + defaultCrypto
                    + ", jwt=" + defaultJwt + "). Replace APP_CRYPTO_MASTER_SECRET and JWT_SECRET before public production deployment.";
            if (requireCustomSecrets) {
                throw new IllegalStateException("REQUIRE_CUSTOM_SECRETS=true violation: " + msg);
            }
            log.warn("[SECURITY-AUDIT] {}", msg);
        }
    }
}
