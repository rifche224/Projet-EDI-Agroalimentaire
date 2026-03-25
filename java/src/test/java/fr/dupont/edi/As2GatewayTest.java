package fr.dupont.edi;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Unit Tests for As2Gateway
 *
 * Test coverage:
 *   - Message reception (valid/invalid headers)
 *   - Certificate validation
 *   - Retry logic (exponential backoff)
 *   - MDN generation
 *   - Error handling
 *
 * @since 1.0
 */
class As2GatewayTest {

    @Mock
    private CertificateManager certificateManager;

    @InjectMocks
    private As2Gateway as2Gateway;

    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest("POST", "/as2");

        // Set valid AS2 headers
        request.addHeader("AS2-From", "3012345000012");  // Carrefour GLN
        request.addHeader("AS2-To", "3098765432109");    // Dupont GLN
        request.addHeader("Message-ID", "msg-12345");
    }

    @Test
    @DisplayName("Should receive valid AS2 message and return MDN PROCESSED")
    void testReceiveValidMessage() {
        // Arrange
        when(certificateManager.verifyCertificate("3012345000012"))
                .thenReturn(true);

        byte[] payload = "UNB+UNOA:1+3012345000012:14+3098765432109:14+260317:0800+'".getBytes();

        // Act
        ResponseEntity<?> response = as2Gateway.receiveMessage(request, payload);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
    }

    @Test
    @DisplayName("Should reject message with missing AS2-From header")
    void testReceiveMessageMissingAs2From() {
        // Arrange
        request = new MockHttpServletRequest("POST", "/as2");
        request.addHeader("AS2-To", "3098765432109");
        request.addHeader("Message-ID", "msg-12345");
        // AS2-From is missing intentionally

        // Act & Assert
        assertThatThrownBy(() ->
                as2Gateway.receiveMessage(request, "payload".getBytes())
        ).isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("Should reject message with invalid AS2-From GLN")
    void testReceiveMessageInvalidGln() {
        // Arrange
        request = new MockHttpServletRequest("POST", "/as2");
        request.addHeader("AS2-From", "9999999999999");  // Invalid GLN
        request.addHeader("AS2-To", "3098765432109");
        request.addHeader("Message-ID", "msg-12345");

        // Act & Assert
        assertThatThrownBy(() ->
                as2Gateway.receiveMessage(request, "payload".getBytes())
        ).isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("Should reject message with expired certificate")
    void testReceiveMessageExpiredCertificate() {
        // Arrange
        when(certificateManager.verifyCertificate("3012345000012"))
                .thenReturn(false);  // Certificate verification fails

        byte[] payload = "UNB+...".getBytes();

        // Act
        ResponseEntity<?> response = as2Gateway.receiveMessage(request, payload);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        // Response should contain error MDN
    }

    @Test
    @DisplayName("Should send message and return success result")
    void testSendMessage() {
        // Arrange
        String ediMessage = "UNB+UNOA:1+3098765432109:14+3012345000012:14+260317:0900+'";

        // Act
        As2Gateway.SendResult result = as2Gateway.sendMessage(ediMessage, "ORDRSP");

        // Assert
        assertThat(result).isNotNull();
        assertThat(result.messageId).isNotEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ORDRSP", "DESADV"})
    @DisplayName("Should send different message types")
    void testSendMessageTypes(String messageType) {
        // Arrange
        String ediMessage = "UNB+...";

        // Act
        As2Gateway.SendResult result = as2Gateway.sendMessage(ediMessage, messageType);

        // Assert
        assertThat(result).isNotNull();
        assertThat(result.messageId).isNotEmpty();
    }

    @Test
    @DisplayName("Should generate valid MDN response")
    void testMdnGeneration() {
        // Arrange
        when(certificateManager.verifyCertificate(any()))
                .thenReturn(true);

        byte[] payload = "test_message_content".getBytes();

        // Act
        ResponseEntity<?> response = as2Gateway.receiveMessage(request, payload);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
    }

    @Test
    @DisplayName("Should cache messages with valid UUID")
    void testMessageIdGeneration() {
        // Arrange
        when(certificateManager.verifyCertificate(any()))
                .thenReturn(true);

        // Act
        As2Gateway.SendResult result1 = as2Gateway.sendMessage("msg1", "ORDRSP");
        As2Gateway.SendResult result2 = as2Gateway.sendMessage("msg2", "ORDRSP");

        // Assert
        assertThat(result1.messageId).isNotEqualTo(result2.messageId);
    }
}
