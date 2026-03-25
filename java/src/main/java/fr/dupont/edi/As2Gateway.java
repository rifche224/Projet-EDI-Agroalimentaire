package fr.dupont.edi;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.PrivateKey;
import java.security.Security;
import java.security.cert.X509Certificate;
import java.util.*;

import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;

import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.*;
import org.bouncycastle.cms.jcajce.*;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;


@Service
@RestController
@RequestMapping("/as2")

public class As2Gateway {

    static {
        // Make sure Bouncy Castle provider is registered for S/MIME operations
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    // Logger for AS2 Gateway operations
    private static final Logger logger = LoggerFactory.getLogger(As2Gateway.class);
    // CertificateManager handles loading and verifying X.509 certificates
    private final CertificateManager certificateManager;

    // Default GNLs and configuration values 
    @Value("${DUPONT_GLN:3098765432109}")
    private String dupontGln;

    @Value("${CARREFOUR_GLN:3012345000012}")
    private String carrefourGln;

    @Value("${EDI_KS_PATH:./edi-keystore.jks}")
    private String keystorePath;

    @Value("${INCOMING_MESSAGE_DIR:/tmp/incoming}")
    private String incomingDir;

    @Value("${CARREFOUR_AS2_URL:https://as2.carrefour.fr/as2}")
    private String carrefourAs2Url;

    @Value("${DUPONT_AS2_URL:https://as2.dupont.fr/as2}")
    private String dupontAs2Url;

    @Value("${EDI_DEV_MODE:true}")
    private boolean devMode;

    private static final int MAX_RETRIES = 3;
    private static final long RETRY_DELAY_MS = 15000;


    //CertificateManager initialized once (singleton)
    public As2Gateway(CertificateManager certificateManager) {
        this.certificateManager = certificateManager;
        logger.info("As2Gateway initialized");
    }

    // defintion the processing of incoming AS2 messages from Carrefour
    @PostMapping
    public ResponseEntity<?> receiveMessage(HttpServletRequest request, @RequestBody byte[] payload) {
        // intial log with key AS2 headers for traceability
        String messageId = request.getHeader("Message-ID");
        String as2From = request.getHeader("AS2-From");
        String as2To = request.getHeader("AS2-To");

        logger.info("Received AS2 message: MessageID={}, EndpointFrom={}, EndpointTo={}",
                messageId, as2From, as2To);

        try {
            // Step 1: Validate AS2 headers
            validateAs2Headers(as2From, as2To, messageId);

            // Step 2: Verify sender certificate
            boolean certValid = certificateManager.verifyCertificate(as2From);
            if (!certValid) {
                logger.error("Certificate verification failed for {}", as2From);
                return buildMdnResponse(messageId, "ERROR", "Certificate verification failed");
            }

            // Step 3: Decrypt & verify signature (using Bouncy Castle)
            byte[] ediPayload = decryptAndVerifySignature(payload);
            if (ediPayload == null) {
                return buildMdnResponse(messageId, "ERROR", "Failed to decrypt message");
            }

            // Step 4: Write to transit directory (for Python to pick up)
            String uuid = UUID.randomUUID().toString();
            
            Path incomingPath = Paths.get(incomingDir, uuid + ".edi");
            
            Files.createDirectories(incomingPath.getParent());
            
            Files.write(incomingPath, ediPayload);

            logger.info("Message written to: {}", incomingPath);

            // Step 5: Notify pipeline (file watcher will detect new file)
            notifyPipeline(uuid, incomingPath);

            // Step 6: Return synchronous MDN response to Carrefour
            return buildMdnResponse(messageId, "PROCESSED",
                    "Message received and queued for processing");

        } catch (Exception e) {
            logger.error("Error processing AS2 message: {}", messageId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }


// Implementation of different steps of AS2 functions

//First function validate AS2 Headers
    private void validateAs2Headers(String as2From, String as2To, String messageId) {
        if (as2From == null || as2From.isEmpty()) {
            throw new IllegalArgumentException("AS2 From header missing");
        }
        if (!as2From.equals(carrefourGln)) {
            throw new IllegalArgumentException(
                    "AS2 From mismatch: expected " + carrefourGln + ", got " + as2From);
        }
        if (as2To == null || as2To.isEmpty()) {
            throw new IllegalArgumentException("AS2 To header missing");
        }
        if (!as2To.equals(dupontGln)) {
            throw new IllegalArgumentException(
                    "AS2 To mismatch: expected " + dupontGln + ", got " + as2To);
        }
        if (messageId == null || messageId.isEmpty()) {
            throw new IllegalArgumentException("Message ID header missing");
        };
    }

//Second function decrypt and verify signature
    private byte[] decryptAndVerifySignature(byte[] payload) {
        try {
            if (devMode) {
                logger.warn("DEV MODE: Skipping crypto decryption and signature verification");
                return payload;
            }

            // Step 1: Decrypt EnvelopedData with Dupont's private key
            PrivateKey dupontKey = certificateManager.getPrivateKey("dupont");
            if (dupontKey == null) {
                logger.error("Dupont private key not found in KeyStore");
                return null;
            }
            // Allow to encrypt EDI(ediMessage=payload)Message with any certificate
            CMSEnvelopedData envelopedData = new CMSEnvelopedData(payload);
            RecipientInformationStore recipients = envelopedData.getRecipientInfos();
            Collection<RecipientInformation> recipientList = recipients.getRecipients();

            if (recipientList.isEmpty()) {
                logger.error("No recipient info found in EnvelopedData");
                return null;
            }

            byte[] signedBytes = recipientList.iterator().next()
                    .getContent(new JceKeyTransEnvelopedRecipient(dupontKey).setProvider("BC"));

            // Step 2: Verify signature with Carrefour's certificate
            X509Certificate carrefourCert = certificateManager.getCertificate("carrefour");
            if (carrefourCert == null) {
                logger.error("Carrefour certificate not found in KeyStore");
                return null;
            }

            CMSSignedData signedData = new CMSSignedData(signedBytes);
            JcaSimpleSignerInfoVerifierBuilder verifierBuilder = new JcaSimpleSignerInfoVerifierBuilder().setProvider("Bouncy Castle");

            for (SignerInformation signer : signedData.getSignerInfos().getSigners()) {
                if (!signer.verify(verifierBuilder.build(carrefourCert))) {
                    logger.error("Signature verification failed for signer: {}", signer.getSID());
                    return null;
                }
            }

            // Step 3: Extract EDIFACT content
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            signedData.getSignedContent().write(baos);

            logger.debug("Decryption and verification content successful ({} bytes)", baos.size());
            return baos.toByteArray();

        } catch (Exception e) {
            logger.error("Error during decryption/verification", e);
            return null;
        }
    }

//Third function notify pipeline
    private void notifyPipeline(String uuid, Path filePath) {
        // File watcher in Python pipeline will detect new file
        logger.info("Pipeline notified: file={}", filePath.getFileName());
    }


//Fourth function build MDN response
    private ResponseEntity<?> buildMdnResponse(String messageId, String disposition, String statusText) {
        Map<String, Object> mdn = new LinkedHashMap<>();
        mdn.put("original_message_id", messageId);
        mdn.put("disposition", disposition);
        mdn.put("status_text", statusText);
        mdn.put("mdn_timestamp", new Date());
        mdn.put("recipient", dupontGln);

        logger.info("MDN generated: disposition={}, messageId={}", disposition, messageId);
        return ResponseEntity.ok(mdn);
    }

// Function to send AS2 message to Carrefour (destination)
    public SendResult sendMessage(String ediMessage, String messageType) {
        String messageId = UUID.randomUUID().toString();
        try {
            logger.info("Sending AS2 message : type={}, id={}", messageType, messageId);
            byte[] signedPayload = signMessage(ediMessage);
            byte[] encryptedPayload = encryptForCarrefour(signedPayload);
            boolean sent = sendWithRetry(encryptedPayload, messageId, messageType);
            if (sent) {
                logger.info("Message sent successfully: id={}", messageId);
                return new SendResult(true, messageId, "Message sent Successfully");
            } else {
                logger.error("Message send failed after {} retries: id={}", MAX_RETRIES, messageId);
                return new SendResult(false, messageId, "Send failed after retries");
            }
        } catch (Exception e) {
            logger.error("Error sending AS2 message", e);
            return new SendResult(false, messageId, e.getMessage());
        }
    }


// Function to sign message using Dupont's private key (SHA256 with RSA)
    private byte[] signMessage(String ediMessage) throws Exception {
        if (devMode) {
            logger.warn("DEV MODE: Skipping message signing");
            return ediMessage.getBytes(StandardCharsets.UTF_8);
        }

        PrivateKey dupontKey = certificateManager.getPrivateKey("dupont");
        X509Certificate dupontCert = certificateManager.getCertificate("dupont");

        if (dupontKey == null || dupontCert == null) {
            throw new IllegalStateException("Dupont private key or certificate not found in KeyStore");
        }

        CMSSignedDataGenerator generator = new CMSSignedDataGenerator();

        ContentSigner sha256Signer = new JcaContentSignerBuilder("SHA256withRSA")
                .setProvider("BC")
                .build(dupontKey);

        generator.addSignerInfoGenerator(
                new JcaSignerInfoGeneratorBuilder(
                        new JcaDigestCalculatorProviderBuilder().setProvider("BC").build()
                ).build(sha256Signer, dupontCert)
        );

        generator.addCertificates(new JcaCertStore(List.of(dupontCert)));

        CMSSignedData signedData = generator.generate(
                new CMSProcessableByteArray(ediMessage.getBytes(StandardCharsets.UTF_8)),
                true  // encapsulate content
        );

        logger.debug("✓ Message signed with SHA256withRSA");
        return signedData.getEncoded();
    }


// Function to encrypt message for Carrefour using their public certificate (AES-256-CBC)
    private byte[] encryptForCarrefour(byte[] payload) throws Exception {
        if (devMode) {
            logger.warn("DEV MODE: Skipping message encryption");
            return payload;
        }

        X509Certificate carrefourCert = certificateManager.getCertificate("carrefour");
        if (carrefourCert == null) {
            throw new IllegalStateException("Carrefour certificate not found in KeyStore");
        }

        CMSEnvelopedDataGenerator generator = new CMSEnvelopedDataGenerator();
        generator.addRecipientInfoGenerator(
                new JceKeyTransRecipientInfoGenerator(carrefourCert).setProvider("BC")
        );

        CMSEnvelopedData envelopedData = generator.generate(
                new CMSProcessableByteArray(payload),
                new JceCMSContentEncryptorBuilder(CMSAlgorithm.AES256_CBC).setProvider("BouncyCastle").build()
        );

        logger.debug("Message encrypted with AES256_CBC for Carrefour");
        return envelopedData.getEncoded();
    }


// Function to send AS2 message to Carrefour with retry logic
    private boolean sendWithRetry(byte[] payload, String messageId, String messageType) {
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                logger.debug("AS2 send attempt {}/{}: messageId={}", attempt, MAX_RETRIES, messageId);

                try (CloseableHttpClient client = HttpClients.createDefault()) {
                    HttpPost post = new HttpPost(carrefourAs2Url);

                    // RFC 4130 mandatory headers
                    post.setHeader("AS2_Version", "1.1");
                    post.setHeader("AS2_From", dupontGln);
                    post.setHeader("AS2_To", carrefourGln);
                    post.setHeader("Message_ID", "<" + messageId + "@dupont.fr>");
                    post.setHeader("MIME_Version", "1.0");
                    post.setHeader("Content_Type", "application/pkcs7-mime; smime-type=enveloped-data; name=smime.p7m");
                    post.setHeader("Disposition_Notification_To", dupontAs2Url);
                    post.setHeader("Disposition_Notification_Options", "signed-receipt-protocol=optional,pkcs7-signature; " + "signed-receipt-micalg=optional,sha-256");
                    post.setEntity(new ByteArrayEntity(payload, ContentType.parse("application/pkcs7-mime")));

                    try (CloseableHttpResponse response = client.execute(post)) {
                        int statusCode = response.getCode();
                        if (statusCode == 200) {
                            logger.info("MDN received from Carrefour: status={}, messageId={}", statusCode, messageId);
                            return true;
                        }
                        throw new IOException("Unexpected HTTP status: " + statusCode);
                    }
                }

            } catch (Exception e) {
                logger.warn("Attempt {}/{} failed: {}", attempt, MAX_RETRIES, e.getMessage());
                if (attempt < MAX_RETRIES) {
                    try {
                        long delay = RETRY_DELAY_MS * attempt;
                        logger.debug("Retrying in {}ms", delay);
                        Thread.sleep(delay);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            }
        }
        return false;
    }


    // Result object for send operations
    public static class SendResult {
        public boolean success;
        public String messageId;
        public String message;

        public SendResult(boolean success, String messageId, String message) {
            this.success = success;
            this.messageId = messageId;
            this.message = message;
        }
    }
}
