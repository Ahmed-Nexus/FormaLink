package ma.wisd.formalink;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private static HttpServer server;
    private static String baseUrl;

    @BeforeAll
    static void startServer() throws IOException {
        server = Server.createServer(new InetSocketAddress("127.0.0.1", 0));
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
        CLIENT.close();
    }

    @Test
    void servesFrontendResourcesFromClasspath() throws Exception {
        HttpResponse<String> page = get("/");
        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("FormaLink"));
        assertType(page, "text/html");
        HttpResponse<String> css = get("/style.css?v=1");
        assertEquals(200, css.statusCode());
        assertType(css, "text/css");
        for (String path : new String[]{"/app.js", "/editors.js", "/explorer.js"}) {
            HttpResponse<String> script = get(path);
            assertEquals(200, script.statusCode(), path);
            assertType(script, "text/javascript");
        }
    }

    @Test
    void returnsHealthStatus() throws Exception {
        HttpResponse<String> response = get("/api/health");
        assertEquals(200, response.statusCode());
        assertType(response, "application/json");
        assertEquals(MAPPER.readTree("{\"status\":\"ok\"}"), MAPPER.readTree(response.body()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"etudiant", "bibliotheque", "catalogue"})
    void matchesExampleFilesInAllFourDirections(String name) throws Exception {
        String xml = example(name, "xml");
        String json = example(name, "json");
        String yaml = example(name, "yaml");

        assertEquals(MAPPER.readTree(json), new YAMLMapper().readTree(yaml));
        assertEquals(json, normalize(convert("xml", "json", xml)));
        assertEquals(xml, normalize(convert("json", "xml", json)));
        assertEquals(yaml, normalize(convert("xml", "yaml", xml)));
        assertEquals(xml, normalize(convert("yaml", "xml", yaml)));
    }

    private String example(String name, String format) throws Exception {
        HttpResponse<String> response = get("/examples/" + name + "." + format);
        assertEquals(200, response.statusCode());
        assertType(response, "application/" + format);
        return normalize(response.body());
    }

    private String normalize(String text) {
        return text.replace("\r\n", "\n").stripTrailing();
    }

    @Test
    void incorrectExampleDemonstratesAnXmlErrorOnly() throws Exception {
        HttpResponse<String> response = get("/examples/incorrect.xml");
        assertEquals(200, response.statusCode());
        assertType(response, "text/plain");
        assertPosition(post(payload("xml", "json", response.body())), 3);
        assertPosition(post(payload("xml", "yaml", response.body())), 3);
        assertError(get("/examples/incorrect.json"), 404);
        assertError(get("/examples/incorrect.yaml"), 404);
    }

    @Test
    void convertsAllFourDirectionsOverHttp() throws Exception {
        String xml = "<ville id=\"001\">Fès &amp; مكناس</ville>";
        String json = convert("xml", "json", xml);
        JsonNode city = MAPPER.readTree(json).get("ville");
        assertEquals("001", city.get("@id").textValue());
        assertEquals("Fès & مكناس", city.get("#text").textValue());
        assertEquals(xml, convert("json", "xml", json));
        String yaml = convert("xml", "yaml", xml);
        assertEquals(city, new YAMLMapper().readTree(yaml).get("ville"));
        assertEquals(xml, convert("yaml", "xml", yaml));
    }

    @Test
    void rejectsUnsupportedDirections() throws Exception {
        assertError(post(payload("json", "yaml", "{}")), 400);
        assertError(post(payload("yaml", "json", "a: 1")), 400);
        assertError(post(payload("xml", "xml", "<a/>")), 400);
        assertError(post(payload("csv", "xml", "a,b")), 400);
    }

    @Test
    void rejectsMalformedEnvelopesAndInvalidUtf8() throws Exception {
        String[] invalid = {"", "null", "[]", "{}", payload("xml", "json", "<a/>") + " {}",
                "{\"from\":\"json\",\"from\":\"xml\",\"to\":\"json\",\"content\":\"<a/>\"}",
                "{\"from\":\"xml\",\"to\":\"json\",\"content\":123}", payload("xml", "json", "   ")};
        for (String body : invalid) {
            assertError(post(body), 400);
        }
        assertError(post(HttpRequest.BodyPublishers.ofByteArray(new byte[]{(byte) 0xFF})), 400);
        assertPosition(post("{\n  \"from\": }"), 2);
    }

    @Test
    void reportsDocumentLocationsWithoutParserTraces() throws Exception {
        assertPosition(post(payload("xml", "json", "<r>\n<a></b></r>")), 2);
        assertPosition(post(payload("json", "xml", "{\n\"r\": }")), 2);
        assertPosition(post(payload("yaml", "xml", "r:\n  a: 1\n b: 2")), 3);
    }

    @Test
    void distinguishesUnknownRoutesFromWrongMethods() throws Exception {
        assertError(get("/api/health/extra"), 404);
        assertError(get("/index.html"), 404);
        assertError(get("/absente"), 404);
        HttpResponse<String> response = get("/api/convert");
        assertError(response, 405);
        assertEquals("POST", response.headers().firstValue("Allow").orElseThrow());
        for (String path : new String[]{"/", "/style.css", "/app.js", "/api/health", "/examples/etudiant.xml"}) {
            HttpRequest request = request(path).POST(HttpRequest.BodyPublishers.noBody()).build();
            response = send(request);
            assertError(response, 405);
            assertEquals("GET", response.headers().firstValue("Allow").orElseThrow());
        }
    }

    @Test
    void countsUtf8BytesIncludingEnvelopeAndLimitsChunkedBodies() throws Exception {
        String body = payload("xml", "json", "<r>é</r>");
        String limit = body + " ".repeat(1_000_000 - body.getBytes(StandardCharsets.UTF_8).length);
        assertEquals(200, post(limit).statusCode());
        assertError(post(limit + " "), 413);
        byte[] bytes = (limit + " ").getBytes(StandardCharsets.UTF_8);
        HttpRequest.BodyPublisher chunks = HttpRequest.BodyPublishers.ofInputStream(
                () -> new ByteArrayInputStream(bytes));
        assertEquals(-1, chunks.contentLength());
        assertError(post(chunks), 413);
        assertEquals(200, get("/api/health").statusCode());
    }

    private String convert(String from, String to, String content) throws Exception {
        HttpResponse<String> response = post(payload(from, to, content));
        assertEquals(200, response.statusCode(), response.body());
        assertType(response, "application/json");
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
        JsonNode json = MAPPER.readTree(response.body());
        assertTrue(json.path("success").asBoolean());
        assertTrue(json.path("result").isTextual());
        return json.get("result").textValue();
    }

    private String payload(String from, String to, String content) {
        ObjectNode json = MAPPER.createObjectNode();
        json.put("from", from);
        json.put("to", to);
        json.put("content", content);
        return json.toString();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(10));
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send(request(path).GET().build());
    }

    private HttpResponse<String> post(String body) throws Exception {
        return post(HttpRequest.BodyPublishers.ofString(body));
    }

    private HttpResponse<String> post(HttpRequest.BodyPublisher body) throws Exception {
        return send(request("/api/convert").header("Content-Type", "application/json").POST(body).build());
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void assertType(HttpResponse<String> response, String type) {
        assertEquals(type + "; charset=UTF-8", response.headers().firstValue("Content-Type").orElseThrow());
    }

    private String assertError(HttpResponse<String> response, int status) throws IOException {
        assertEquals(status, response.statusCode(), response.body());
        assertType(response, "application/json");
        JsonNode json = MAPPER.readTree(response.body());
        assertTrue(json.path("success").isBoolean());
        assertFalse(json.get("success").booleanValue());
        assertFalse(json.has("result"));
        String message = json.path("message").asText();
        assertFalse(message.isBlank());
        assertFalse(message.contains("Exception"));
        assertFalse(message.contains("java."));
        return message;
    }

    private void assertPosition(HttpResponse<String> response, int line) throws IOException {
        String message = assertError(response, 400);
        assertTrue(message.contains("ligne " + line + ", colonne "), message);
    }
}
