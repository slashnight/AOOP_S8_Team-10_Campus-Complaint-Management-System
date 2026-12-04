package com.campusresolve.security;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Transparently encrypts sensitive entity columns with AES-256-GCM (`ENCv1:...`)
 * before writing to the database and decrypts them in memory when read.
 */
@Component
@Converter
public class AesGcmAttributeConverter implements AttributeConverter<String, String> {

    private static volatile CredentialCryptoService staticCrypto;

    public AesGcmAttributeConverter() {
    }

    @Autowired
    public AesGcmAttributeConverter(CredentialCryptoService cryptoService) {
        staticCrypto = cryptoService;
    }

    static void registerInstance(CredentialCryptoService instance) {
        staticCrypto = instance;
    }

    @Override
    public String convertToDatabaseColumn(String attribute) {
        if (attribute == null || attribute.isEmpty()) return attribute;
        CredentialCryptoService svc = staticCrypto;
        return svc != null ? svc.encryptAtRest(attribute) : attribute;
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isEmpty()) return dbData;
        CredentialCryptoService svc = staticCrypto;
        return svc != null ? svc.decryptAtRest(dbData) : dbData;
    }
}
