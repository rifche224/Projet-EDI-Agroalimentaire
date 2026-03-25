package fr.dupont.edi;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.io.FileInputStream;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.security.PrivateKey;


@Component
public class CertificateManager {

    private static final Logger logger = LoggerFactory.getLogger(CertificateManager.class);

    @Value("${EDI_KS_PATH:./edi-keystore.jks}")
    private String keystorePath;

    @Value("${EDI_KS_PASSWORD:cherifPassword}")
    private String keystorePassword;

    private KeyStore keystore;
    private final Map<String, X509Certificate> certificateCache = new HashMap<>();


    @PostConstruct
    public void initialize() {
        try {
            loadKeyStore();
            logger.info("CertificateManager initialized");
        } catch (Exception e) {
            logger.error("Failed to initialize CertificateManager", e);
            throw new RuntimeException("KeyStore initialization failed", e);
        }
    }

    private void loadKeyStore() throws Exception {
        keystore = KeyStore.getInstance("JKS");
        try (FileInputStream fis = new FileInputStream(keystorePath)) {
            keystore.load(fis, keystorePassword.toCharArray());
            logger.info("KeyStore loaded from: {}", keystorePath);
        }
    }


    public X509Certificate getCertificate(String alias) {
        try {
            // Check cache first
            if (certificateCache.containsKey(alias)) {
                return certificateCache.get(alias);
            }

            // Load from KeyStore
            Certificate cert = keystore.getCertificate(alias);
            if (cert instanceof X509Certificate) {
                X509Certificate x509 = (X509Certificate) cert;
                certificateCache.put(alias, x509);
                return x509;
            }

            logger.warn("Certificate not found or is not X.509: {}", alias);
            return null;
        } catch (Exception e) {
            logger.error("Error retrieving certificate: {}", alias, e);
            return null;
        }
    }


    public boolean verifyCertificate(String alias) {
        try {
            X509Certificate cert = getCertificate(alias);
            if (cert == null) {
                logger.warn("Certificate not found: {}", alias);
                return false;
            }

            // Check expiration
            Date now = new Date();
            if (now.before(cert.getNotBefore())) {
                logger.warn("Certificate not yet valid: {}", alias);
                return false;
            }
            if (now.after(cert.getNotAfter())) {
                logger.warn("Certificate expired: {}", alias);
                return false;
            }

            // Check signature algorithm (reject weak hashing)
            String sigAlg = cert.getSigAlgName();
            if (sigAlg.contains("SHA1") || sigAlg.contains("MD5")) {
                logger.error("Certificate uses weak algorithm (SHA1/MD5): {} {}", alias, sigAlg);
                return false;
            }

            logger.debug("Certificate valid: {} (expires: {})", alias, cert.getNotAfter());
            return true;

        } catch (Exception e) {
            logger.error("Error verifying certificate: {}", alias, e);
            return false;
        }
    }

    public void monitorExpirations() {
        try {
            Enumeration<String> aliases = keystore.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                X509Certificate cert = getCertificate(alias);
                if (cert != null) {
                    checkExpiration(alias, cert);
                }
            }
        } catch (Exception e) {
            logger.error("Error monitoring certificate expirations", e);
        }
    }

    private void checkExpiration(String alias, X509Certificate cert) {
        Instant expiresAt = cert.getNotAfter().toInstant();
        Instant now = Instant.now();
        long daysUntilExpiration = ChronoUnit.DAYS.between(now, expiresAt);

        if (daysUntilExpiration < 0) {
            logger.error("CRITICAL: Certificate EXPIRED: {} (expired {} days ago)",
                    alias, Math.abs(daysUntilExpiration));
        } else if (daysUntilExpiration == 7) {
            logger.warn("WARNING: Certificate expires in 7 days: {}", alias);
        } else if (daysUntilExpiration == 30) {
            logger.warn("INFO: Certificate expires in 30 days: {}", alias);
        } else if (daysUntilExpiration < 7) {
            logger.error("CRITICAL: Certificate expires in {} days: {}", daysUntilExpiration, alias);
        }
    }

    public String getCertificateCN(String alias) {
        X509Certificate cert = getCertificate(alias);
        if (cert != null) {
            String dn = cert.getSubjectX500Principal().getName();
            // Parse DN to extract CN=value
            for (String part : dn.split(",")) {
                if (part.trim().startsWith("CN=")) {
                    return part.trim().substring(3);
                }
            }
        }
        return "";
    }

    
    public PrivateKey getPrivateKey(String alias) {
        try {
            java.security.Key key = keystore.getKey(alias, keystorePassword.toCharArray());
            if (key instanceof PrivateKey) {
                logger.debug("Private key retrieved for alias: {}", alias);
                return (PrivateKey) key;
            }
            logger.warn("No private key found for alias: {}", alias);
            return null;
        } catch (Exception e) {
            logger.error("Error retrieving private key for alias: {}", alias, e);
            return null;
        }
    }

    public void reloadKeyStore() throws Exception {
        certificateCache.clear();
        loadKeyStore();
        logger.info("KeyStore reloaded");
    }
}
