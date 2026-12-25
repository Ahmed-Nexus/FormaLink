package ma.wisd.formalink;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.core.util.Separators;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.util.TokenBuffer;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLParser;
import com.fasterxml.jackson.dataformat.yaml.util.StringQuotingChecker;

import java.io.IOException;

public class Converter {
    static final int MAX_INPUT_LENGTH = 1_000_000;
    static final int MAX_ELEMENT_DEPTH = 500;
    private static final int MAX_YAML_TOKENS = 50_000;
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();
    private static final YAMLMapper YAML_MAPPER = createYamlMapper();

    public static String xmlToJson(String xml) {
        JsonNode result = xmlToTree(xml);
        return writeJson(result);
    }

    public static String xmlToYaml(String xml) {
        JsonNode result = xmlToTree(xml);
        return writeYaml(result);
    }

    public static String jsonToXml(String json) {
        JsonNode root = parseJson(json);
        return XmlWriter.treeToXml(root);
    }

    public static String yamlToXml(String yaml) {
        JsonNode root = parseYaml(yaml);
        return XmlWriter.treeToXml(root);
    }

    private static String writeJson(JsonNode result) {
        Separators separators = Separators.createDefaultInstance()
                .withObjectFieldValueSpacing(Separators.Spacing.AFTER);
        DefaultPrettyPrinter printer = new DefaultPrettyPrinter(separators);
        printer.indentArraysWith(DefaultIndenter.SYSTEM_LINEFEED_INSTANCE);

        try {
            return JSON_MAPPER.writer(printer).writeValueAsString(result);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Impossible de générer le JSON.", exception);
        }
    }

    private static String writeYaml(JsonNode result) {
        try {
            return YAML_MAPPER.writeValueAsString(result);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Impossible de générer le YAML.", exception);
        }
    }

    private static YAMLMapper createYamlMapper() {
        StringQuotingChecker quotes = new StringQuotingChecker.Default() {
            @Override
            public boolean needToQuoteName(String name) {
                return name.startsWith("@") || name.equals("#text") || super.needToQuoteName(name);
            }
        };
        YAMLFactory factory = YAMLFactory.builder().stringQuotingChecker(quotes).build();
        return YAMLMapper.builder(factory)
                .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
                .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES)
                .enable(YAMLGenerator.Feature.ALWAYS_QUOTE_NUMBERS_AS_STRINGS)
                .enable(YAMLGenerator.Feature.INDENT_ARRAYS_WITH_INDICATOR)
                .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .build();
    }

    private static void checkInput(String input, String format) {
        if (input != null && input.length() > MAX_INPUT_LENGTH) {
            throw new IllegalArgumentException("Le document " + format + " dépasse la taille maximale autorisée.");
        }
        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException("Le document " + format + " est vide.");
        }
    }

    private static JsonNode xmlToTree(String xml) {
        checkInput(xml, "XML");
        return XmlReader.read(xml);
    }

    private static JsonNode parseJson(String json) {
        checkInput(json, "JSON");
        try {
            return JSON_MAPPER.reader()
                    .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                    .without(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
                    .readTree(json);
        } catch (JsonProcessingException exception) {
            throw invalidDocument("JSON", exception);
        }
    }

    private static JsonNode parseYaml(String yaml) {
        checkInput(yaml, "YAML");
        try (YAMLParser parser = YAML_MAPPER.getFactory().createParser(yaml);
             TokenBuffer tokens = new TokenBuffer(YAML_MAPPER, false)) {
            readYamlTokens(parser, tokens);
            return YAML_MAPPER.readTree(tokens.asParser());
        } catch (JsonProcessingException exception) {
            throw invalidDocument("YAML", exception);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Impossible de lire le document YAML.", exception);
        }
    }

    private static void readYamlTokens(YAMLParser parser, TokenBuffer tokens) throws IOException {
        int count = 0;
        while (parser.nextToken() != null) {
            count++;
            checkYamlToken(parser, count);
            if (parser.currentToken().isNumeric()) {
                tokens.writeString(parser.getText());
            } else {
                tokens.copyCurrentEvent(parser);
            }
        }
        if (count == 0) {
            throw new IllegalArgumentException("Le document YAML est vide.");
        }
    }

    private static void checkYamlToken(YAMLParser parser, int count) throws IOException {
        int depth = parser.getParsingContext().getNestingDepth();
        if (count > MAX_YAML_TOKENS || depth > MAX_ELEMENT_DEPTH) {
            throw new IllegalArgumentException("Document YAML trop complexe ou trop profond.");
        }
        if (parser.isCurrentAlias() || parser.getObjectId() != null || parser.getTypeId() != null) {
            throw new IllegalArgumentException("Ancres, alias et types YAML explicites non pris en charge.");
        }
    }

    private static IllegalArgumentException invalidDocument(String format, JsonProcessingException exception) {
        String message = exception.getOriginalMessage();
        if (message.startsWith("Duplicate field")) {
            return new IllegalArgumentException("Clé " + format + " dupliquée.", exception);
        }
        if (message.startsWith("Trailing token")) {
            return new IllegalArgumentException("Un seul document " + format + " est autorisé.", exception);
        }
        return new IllegalArgumentException("Document " + format + " mal formé.", exception);
    }
}
