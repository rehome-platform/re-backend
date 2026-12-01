package com.rehome.rehome.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rehome.rehome.client.GeminiProductImageClient.ImageKind;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

@ExtendWith(OutputCaptureExtension.class)
class GeminiProductImageClientTest {
    private static final String ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/test-model:generateContent";
    private final ObjectMapper mapper = new ObjectMapper();
    private final byte[] image = {1, 2, 3, 4};
    private MockRestServiceServer server;
    private GeminiProductImageClient client;

    @BeforeEach
    void setup() {
        var builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com")
                .defaultHeader("x-goog-api-key", "test-key");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GeminiProductImageClient(builder.build(), mapper, "test-model");
    }

    @AfterEach
    void verifyRequests() {
        server.verify();
    }

    @Test
    void sendsActualImageBytesAndConstrainedSchemaUsingKeyHeader() throws Exception {
        server.expect(requestTo(ENDPOINT)).andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(request -> {
                    JsonNode body = mapper.readTree(((MockClientHttpRequest) request).getBodyAsString());
                    JsonNode inline = body.at("/contents/0/parts/0/inlineData");
                    assertThat(inline.path("mimeType").asText()).isEqualTo("image/webp");
                    assertThat(inline.path("data").asText())
                            .isEqualTo(Base64.getEncoder().encodeToString(image));
                    assertThat(body.at("/generationConfig/responseMimeType").asText())
                            .isEqualTo("application/json");
                    assertThat(body.at("/generationConfig/responseSchema/properties/kind/enum"))
                            .isEqualTo(mapper.valueToTree(List.of("TOP", "BOTTOM", "DRESS", "OTHER", "UNCERTAIN")));
                    assertThat(body.at("/systemInstruction/parts/0/text").asText())
                            .contains("skirts", "jumpsuit", "romper", "untrusted data")
                            .doesNotContain("Skirts are not BOTTOM", "including skirts, jumpsuits");
                    assertThat(body.toString()).doesNotContain("fileUri", "test-key");
                })
                .andRespond(withSuccess(response("{\"kind\":\"TOP\"}", "STOP"), MediaType.APPLICATION_JSON));

        assertThat(client.classify(image, "image/webp")).isEqualTo(ImageKind.TOP);
    }

    @ParameterizedTest
    @EnumSource(ImageKind.class)
    void readsEverySupportedClassification(ImageKind kind) throws Exception {
        reply(response("{\"kind\":\"" + kind.name() + "\"}", "STOP"));
        assertThat(client.classify(image, "image/jpeg")).isEqualTo(kind);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "not JSON", "```json\n{\"kind\":\"TOP\"}\n```", "[]", "null",
            "{\"kind\":true}", "{\"kind\":\"UNKNOWN\"}", "{\"kind\":\"top\"}",
            "{\"kind\":\"TOP\",\"extra\":true}", "{\"kind\":\"OTHER\",\"kind\":\"TOP\"}",
            "{\"kind\":\"TOP\"} {\"kind\":\"OTHER\"}", "{}"
    })
    void malformedOrUntrustedVerdictsDoNotAllowUpload(String verdict) throws Exception {
        reply(response(verdict, "STOP"));
        assertUnavailable();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"candidates\":[]}", "{\"candidates\":[{},{}]}",
            "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{}}]}"})
    void incompleteProviderResponsesDoNotAllowUpload(String json) {
        reply(json);
        assertUnavailable();
    }

    @ParameterizedTest
    @ValueSource(strings = {"MAX_TOKENS", "OTHER", ""})
    void truncatedOrUnfinishedVerdictIsRejectedEvenIfItContainsTop(String finishReason, CapturedOutput output) throws Exception {
        reply(response("{\"kind\":\"TOP\"}", finishReason));
        assertUnavailable();
        assertThat(output.getAll()).contains("reason=INCOMPLETE_CLASSIFICATION",
                "finishReason=" + (finishReason.isBlank() ? "UNKNOWN" : finishReason));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SAFETY", "BLOCKLIST", "PROHIBITED_CONTENT", "IMAGE_SAFETY"})
    void blockedCandidateIsNotAValidGarment(String finishReason) throws Exception {
        reply(response("{\"kind\":\"TOP\"}", finishReason));
        assertThat(client.classify(image, "image/jpeg")).isEqualTo(ImageKind.OTHER);
    }

    @Test
    void blockedPromptIsNotAValidGarment() {
        reply("{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
        assertThat(client.classify(image, "image/jpeg")).isEqualTo(ImageKind.OTHER);
    }

    @Test
    void ignoresThoughtPartsAndReadsOnlyFinalVerdict() throws Exception {
        reply(mapper.writeValueAsString(Map.of("candidates", List.of(Map.of(
                "finishReason", "STOP", "content", Map.of("parts", List.of(
                        Map.of("thought", true, "text", "Internal analysis is not a verdict."),
                        Map.of("text", "{\"kind\":\"BOTTOM\"}"))))))));
        assertThat(client.classify(image, "image/png")).isEqualTo(ImageKind.BOTTOM);
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 429, 500, 503})
    void providerHttpErrorsReturnUnavailable(int status, CapturedOutput output) {
        server.expect(requestTo(ENDPOINT))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body("Provider details must stay private"));
        assertUnavailable();
        assertThat(output.getAll()).contains("reason=HTTP_ERROR", "httpStatus=" + status)
                .doesNotContain("Provider details must stay private", "test-key");
    }

    @Test
    void timeoutDoesNotAllowUpload(CapturedOutput output) {
        server.expect(requestTo(ENDPOINT)).andRespond(withException(new SocketTimeoutException("timed out")));
        assertUnavailable();
        assertThat(output.getAll()).contains("reason=TIMEOUT", "cause=SocketTimeoutException",
                "elapsedMs=", "connectTimeoutSeconds=3", "readTimeoutSeconds=60");
    }

    @Test
    void timeoutWhileReadingBodyPreservesHttpStatus(CapturedOutput output) {
        server.expect(requestTo(ENDPOINT)).andRespond(request ->
                new MockClientHttpResponse(new byte[0], HttpStatus.OK) {
                    @Override public InputStream getBody() {
                        return new InputStream() {
                            @Override public int read() throws IOException {
                                throw new SocketTimeoutException("Private provider details test-key");
                            }
                        };
                    }
                });
        assertUnavailable();
        assertThat(output.getAll()).contains("httpStatus=200", "reason=TIMEOUT", "cause=SocketTimeoutException")
                .doesNotContain("Private provider details", "test-key");
    }

    @Test
    void dnsFailureIsDistinguishedFromTimeout(CapturedOutput output) {
        server.expect(requestTo(ENDPOINT)).andRespond(withException(new UnknownHostException("Private host")));
        assertUnavailable();
        assertThat(output.getAll()).contains("reason=DNS_ERROR").doesNotContain("Private host");
    }

    @Test
    void networkPermissionFailureDoesNotLeakExceptionMessage(CapturedOutput output) {
        server.expect(requestTo(ENDPOINT))
                .andRespond(withException(new SocketException("Permission denied: private details test-key")));
        assertUnavailable();
        assertThat(output.getAll()).contains("reason=NETWORK_ACCESS_DENIED", "cause=SocketException")
                .doesNotContain("private details", "test-key");
    }

    @Test
    void unreadableResponseBodyIsNotMisreportedAsInvalidVerdict(CapturedOutput output) {
        server.expect(requestTo(ENDPOINT)).andRespond(request ->
                new MockClientHttpResponse(new byte[0], HttpStatus.OK) {
                    @Override public InputStream getBody() {
                        return new InputStream() {
                            @Override public int read() throws IOException {
                                throw new IOException("Private read failure test-key");
                            }
                        };
                    }
                });
        assertUnavailable();
        assertThat(output.getAll()).contains("httpStatus=200", "reason=RESPONSE_READ_FAILED")
                .doesNotContain("INVALID_CLASSIFICATION", "Private read failure", "test-key");
    }

    @Test
    void providerMessageIsLoggedWithApiKeyRedacted(CapturedOutput output) {
        server.expect(requestTo(ENDPOINT)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"status\":\"RESOURCE_EXHAUSTED\",\"message\":\"Quota exceeded; key AIza123456789012345678901234567890123\"}}"));
        assertUnavailable();
        assertThat(output.getAll()).contains("httpStatus=429", "providerStatus=RESOURCE_EXHAUSTED")
                .contains("providerMessage=Quota exceeded; key [REDACTED]")
                .doesNotContain("AIza123456789012345678901234567890123");
    }

    @Test
    void arbitraryProviderStatusIsNotCopiedToLogs(CapturedOutput output) {
        server.expect(requestTo(ENDPOINT)).andRespond(withStatus(HttpStatus.FORBIDDEN)
                .body("{\"error\":{\"status\":\"PRIVATE_SECRET\"}}"));
        assertUnavailable();
        assertThat(output.getAll()).contains("providerStatus=UNKNOWN").doesNotContain("PRIVATE_SECRET");
    }

    @Test
    void validJsonWithWrongMimeTypeIsStillDecoded() throws Exception {
        server.expect(requestTo(ENDPOINT)).andRespond(withSuccess(response("{\"kind\":\"TOP\"}", "STOP"),
                MediaType.TEXT_PLAIN));
        assertThat(client.classify(image, "image/png")).isEqualTo(ImageKind.TOP);
    }

    @Test
    void gzipResponseIsDecodedEvenWhenProviderIgnoresIdentityEncoding() throws Exception {
        var buffer = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(buffer)) {
            gzip.write(response("{\"kind\":\"BOTTOM\"}", "STOP").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        server.expect(requestTo(ENDPOINT)).andExpect(header(HttpHeaders.ACCEPT_ENCODING, "identity"))
                .andRespond(withSuccess(buffer.toByteArray(), MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.CONTENT_ENCODING, "gzip"));
        assertThat(client.classify(image, "image/png")).isEqualTo(ImageKind.BOTTOM);
    }

    @Test
    void invalidProviderJsonIsDiagnosedWithoutLeakingBody(CapturedOutput output) {
        reply("Private body test-key");
        assertUnavailable();
        assertThat(output.getAll()).contains("httpStatus=200", "reason=INVALID_PROVIDER_JSON")
                .doesNotContain("Private body", "test-key");
    }

    @Test
    void duplicateFieldsInProviderEnvelopeDoNotAllowUpload() throws Exception {
        reply("{\"candidates\":[]," + response("{\"kind\":\"TOP\"}", "STOP").substring(1));
        assertUnavailable();
    }

    @Test
    void oversizedProviderResponseIsRejectedBeforeParsing(CapturedOutput output) {
        server.expect(requestTo(ENDPOINT)).andRespond(withSuccess(new byte[1_000_001], MediaType.APPLICATION_JSON));
        assertUnavailable();
        assertThat(output.getAll()).contains("httpStatus=200", "reason=RESPONSE_TOO_LARGE");
    }

    @Test
    void emptyProviderBodyDoesNotAllowUpload() {
        server.expect(requestTo(ENDPOINT)).andRespond(withSuccess());
        assertUnavailable();
    }

    @Test
    void missingApiKeyDoesNotCallProviderOrAllowUpload() {
        client = new GeminiProductImageClient(RestClient.builder(), mapper, " ", "test-model", 3, 15);
        assertUnavailable();
    }

    @Test
    void oversizedInlineImageIsRejectedBeforeAnyProviderCall() {
        assertThatThrownBy(() -> client.classify(new byte[14_000_001], "image/jpeg"))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.FILE_TOO_LARGE));
    }

    private void assertUnavailable() {
        assertThatThrownBy(() -> client.classify(image, "image/jpeg"))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_IMAGE_VALIDATION_UNAVAILABLE);
                    assertThat(ex.getMessage()).doesNotContain("test-key", "Provider details");
                });
    }

    private void reply(String json) {
        server.expect(requestTo(ENDPOINT)).andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
    }

    private String response(String text, String finishReason) throws Exception {
        return mapper.writeValueAsString(Map.of("candidates", List.of(Map.of(
                "finishReason", finishReason, "content", Map.of("parts", List.of(Map.of("text", text)))))));
    }
}
