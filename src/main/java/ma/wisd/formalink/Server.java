package ma.wisd.formalink;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

public class Server {
    private static final int MAX_REQUEST_BYTES = 1_000_000;
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    public static void main(String[] args) throws IOException {
        int port = readPort();
        HttpServer server = createServer(new InetSocketAddress("0.0.0.0", port));
        server.setExecutor(Executors.newFixedThreadPool(4));
        server.start();
        System.out.println("FormaLink disponible sur http://localhost:" + port);
    }

    private static int readPort() {
        String value = System.getenv("PORT");
        if (value == null || value.isBlank()) {
            return 8080;
        }
        try {
            int port = Integer.parseInt(value.strip());
            if (port >= 1 && port <= 65535) {
                return port;
            }
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("PORT doit être un nombre entier.");
        }
        throw new IllegalArgumentException("PORT doit être compris entre 1 et 65535.");
    }

    static HttpServer createServer(InetSocketAddress address) throws IOException {
        HttpServer server = HttpServer.create(address, 0);
        server.createContext("/", Server::handleRequest);
        return server;
    }

    private static void handleRequest(HttpExchange exchange) throws IOException {
        try {
            route(exchange);
        } catch (Exception exception) {
            if (exchange.getResponseCode() == -1) {
                sendError(exchange, 500, "Erreur interne du serveur.");
            }
        } finally {
            exchange.close();
        }
    }

    private static void route(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getRawPath();
        switch (path) {
            case "/" -> serveFile(exchange, "index.html", "text/html");
            case "/style.css" -> serveFile(exchange, "style.css", "text/css");
            case "/app.js", "/editors.js", "/explorer.js" ->
                    serveFile(exchange, path.substring(1), "text/javascript");
            case "/examples/etudiant.xml", "/examples/bibliotheque.xml", "/examples/catalogue.xml" ->
                    serveFile(exchange, path.substring(1), "application/xml");
            case "/examples/etudiant.json", "/examples/bibliotheque.json", "/examples/catalogue.json" ->
                    serveFile(exchange, path.substring(1), "application/json");
            case "/examples/etudiant.yaml", "/examples/bibliotheque.yaml", "/examples/catalogue.yaml" ->
                    serveFile(exchange, path.substring(1), "application/yaml");
            case "/examples/incorrect.xml" -> serveFile(exchange, "examples/incorrect.xml", "text/plain");
            case "/api/health" -> {
                if (allowMethod(exchange, "GET")) {
                    sendJson(exchange, 200, MAPPER.createObjectNode().put("status", "ok"));
                }
            }
            case "/api/convert" -> {
                if (allowMethod(exchange, "POST")) {
                    handleConversion(exchange);
                }
            }
            default -> sendError(exchange, 404, "Route introuvable.");
        }
    }

    private static boolean allowMethod(HttpExchange exchange, String method) throws IOException {
        if (method.equals(exchange.getRequestMethod())) {
            return true;
        }
        exchange.getResponseHeaders().set("Allow", method);
        sendError(exchange, 405, "Méthode non autorisée. Utilisez " + method + ".");
        return false;
    }

    private static void serveFile(HttpExchange exchange, String name, String type) throws IOException {
        if (!allowMethod(exchange, "GET")) {
            return;
        }
        try (InputStream resource = Server.class.getResourceAsStream("/public/" + name)) {
            if (resource == null) {
                throw new IOException("Ressource de l’application indisponible.");
            }
            sendResponse(exchange, 200, type, resource.readAllBytes());
        }
    }

    private static byte[] readRequestBody(HttpExchange exchange) throws IOException {
        String length = exchange.getRequestHeaders().getFirst("Content-Length");
        if (length != null && Long.parseLong(length) > MAX_REQUEST_BYTES) {
            return null;
        }
        byte[] body = exchange.getRequestBody().readNBytes(MAX_REQUEST_BYTES + 1);
        if (body.length > MAX_REQUEST_BYTES) {
            return null;
        }
        return body;
    }

    private static void handleConversion(HttpExchange exchange) throws IOException {
        byte[] body = readRequestBody(exchange);
        if (body == null) {
            rejectLargeRequest(exchange);
            return;
        }

        String result;
        try {
            result = convertRequest(body);
        } catch (CharacterCodingException exception) {
            sendError(exchange, 400, "La requête doit être encodée en UTF-8.");
            return;
        } catch (JsonProcessingException exception) {
            sendError(exchange, 400, withPosition("Le JSON de la requête est incorrect.", exception));
            return;
        } catch (IllegalArgumentException exception) {
            sendError(exchange, 400, withPosition(exception.getMessage(), exception.getCause()));
            return;
        }

        ObjectNode response = MAPPER.createObjectNode();
        response.put("success", true);
        response.put("result", result);
        sendJson(exchange, 200, response);
    }

    private static String convertRequest(byte[] body) throws CharacterCodingException, JsonProcessingException {
        ByteBuffer bytes = ByteBuffer.wrap(body);
        String json = StandardCharsets.UTF_8.newDecoder().decode(bytes).toString();
        JsonNode request = MAPPER.readTree(json);
        if (!request.isObject()) {
            throw new IllegalArgumentException("La requête doit contenir un objet JSON.");
        }
        String from = requiredText(request, "from");
        String to = requiredText(request, "to");
        String content = requiredText(request, "content");
        return convert(from, to, content);
    }

    private static String requiredText(JsonNode request, String field) {
        JsonNode value = request.path(field);
        if (!value.isTextual() || value.textValue().isBlank()) {
            throw new IllegalArgumentException("Le champ « " + field + " » doit être une chaîne non vide.");
        }
        return value.textValue();
    }

    private static String convert(String from, String to, String content) {
        if (from.equals("xml") && to.equals("json")) {
            return Converter.xmlToJson(content);
        }
        if (from.equals("json") && to.equals("xml")) {
            return Converter.jsonToXml(content);
        }
        if (from.equals("xml") && to.equals("yaml")) {
            return Converter.xmlToYaml(content);
        }
        if (from.equals("yaml") && to.equals("xml")) {
            return Converter.yamlToXml(content);
        }
        throw new IllegalArgumentException("Cette conversion n’est pas autorisée.");
    }

    private static String withPosition(String message, Throwable cause) {
        if (cause != null && cause.getCause() instanceof MarkedYAMLException yamlError) {
            Mark mark = yamlError.getProblemMark();
            if (mark != null) {
                return message + " Erreur à la ligne " + (mark.getLine() + 1)
                        + ", colonne " + (mark.getColumn() + 1) + ".";
            }
        }
        if (cause instanceof JsonProcessingException jsonError) {
            JsonLocation location = jsonError.getLocation();
            if (location != null && location.getLineNr() > 0) {
                String position = " Erreur à la ligne " + location.getLineNr();
                if (location.getColumnNr() > 0) {
                    position += ", colonne " + location.getColumnNr();
                }
                return message + position + ".";
            }
        }
        return message;
    }

    private static void rejectLargeRequest(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("Connection", "close");
        sendError(exchange, 413, "La requête dépasse la limite de 1 Mo.");
    }

    private static void sendError(HttpExchange exchange, int status, String message) throws IOException {
        ObjectNode error = MAPPER.createObjectNode();
        error.put("success", false);
        error.put("message", message);
        sendJson(exchange, status, error);
    }

    private static void sendJson(HttpExchange exchange, int status, ObjectNode response) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        sendResponse(exchange, status, "application/json", MAPPER.writeValueAsBytes(response));
    }

    private static void sendResponse(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=UTF-8");
        if (body.length == 0 || exchange.getRequestMethod().equals("HEAD")) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }
}
