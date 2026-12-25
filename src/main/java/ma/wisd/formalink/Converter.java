package ma.wisd.formalink;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.core.util.Separators;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.w3c.dom.DOMException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.Map;

public class Converter {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_ELEMENT_DEPTH = 500;

    public static String xmlToJson(String xml) {
        Document document = parseXml(xml);
        Element root = document.getDocumentElement();
        ObjectNode result = MAPPER.createObjectNode();
        result.set(root.getTagName(), elementToJson(root));

        Separators separators = Separators.createDefaultInstance()
                .withObjectFieldValueSpacing(Separators.Spacing.AFTER);
        DefaultPrettyPrinter printer = new DefaultPrettyPrinter(separators);
        printer.indentArraysWith(DefaultIndenter.SYSTEM_LINEFEED_INSTANCE);

        try {
            return MAPPER.writer(printer).writeValueAsString(result);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Impossible de générer le JSON.", exception);
        }
    }

    private static Document parseXml(String xml) {
        if (xml == null || xml.isBlank()) {
            throw new IllegalArgumentException("Le document XML est vide.");
        }

        try {
            DocumentBuilder builder = createDocumentBuilder();
            return builder.parse(new InputSource(new StringReader(xml)));
        } catch (SAXParseException exception) {
            String position = "ligne " + exception.getLineNumber() + ", colonne " + exception.getColumnNumber();
            throw new IllegalArgumentException("XML mal formé ou interdit (" + position + ").", exception);
        } catch (SAXException exception) {
            throw new IllegalArgumentException("Document XML invalide.", exception);
        } catch (ParserConfigurationException | IOException exception) {
            throw new IllegalStateException("Impossible de lire le document XML.", exception);
        }
    }

    private static DocumentBuilder createDocumentBuilder() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultNSInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setAttribute("jdk.xml.maxElementDepth", MAX_ELEMENT_DEPTH);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);

        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setErrorHandler(new DefaultHandler());
        return builder;
    }

    private static JsonNode elementToJson(Element element) {
        rejectNamespace(element);
        ObjectNode object = MAPPER.createObjectNode();
        NamedNodeMap attributes = element.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            Node attribute = attributes.item(i);
            rejectNamespace(attribute);
            object.put("@" + attribute.getNodeName(), attribute.getNodeValue());
        }

        StringBuilder text = new StringBuilder();
        boolean hasChildElements = false;
        NodeList children = element.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                hasChildElements = true;
                Element childElement = (Element) child;
                JsonNode childValue = elementToJson(childElement);
                addChild(object, childElement.getTagName(), childValue);
            } else if (child.getNodeType() == Node.TEXT_NODE || child.getNodeType() == Node.CDATA_SECTION_NODE) {
                text.append(child.getNodeValue());
            }
        }

        String value = text.toString().strip();
        if (hasChildElements && !value.isEmpty()) {
            throw new IllegalArgumentException("Contenu mixte non pris en charge dans <" + element.getTagName() + ">.");
        }
        if (!hasChildElements && !element.hasAttributes()) {
            return MAPPER.getNodeFactory().textNode(value);
        }
        if (!value.isEmpty()) {
            object.put("#text", value);
        }
        return object;
    }

    private static void rejectNamespace(Node node) {
        if (node.getNamespaceURI() != null) {
            throw new IllegalArgumentException("Les espaces de noms XML ne sont pas pris en charge.");
        }
    }

    private static void addChild(ObjectNode parent, String name, JsonNode value) {
        JsonNode previous = parent.get(name);
        if (previous == null) {
            parent.set(name, value);
        } else if (previous.isArray()) {
            ArrayNode array = (ArrayNode) previous;
            array.add(value);
        } else {
            ArrayNode array = parent.putArray(name);
            array.add(previous);
            array.add(value);
        }
    }

    public static String jsonToXml(String json) {
        JsonNode root = parseJson(json);
        Map.Entry<String, JsonNode> property = root.properties().iterator().next();
        if (property.getValue().isArray()) {
            throw new IllegalArgumentException("La racine XML ne peut pas être un tableau.");
        }

        try {
            DocumentBuilder builder = createDocumentBuilder();
            Document document = builder.newDocument();
            Element element = jsonToElement(document, property.getKey(), property.getValue(), 1);
            document.appendChild(element);
            return writeXml(document);
        } catch (DOMException exception) {
            throw new IllegalArgumentException("Nom d'élément ou d'attribut XML invalide.", exception);
        } catch (ParserConfigurationException | TransformerException exception) {
            throw new IllegalStateException("Impossible de générer le XML.", exception);
        }
    }

    private static JsonNode parseJson(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("Le document JSON est vide.");
        }

        JsonNode root;
        try {
            root = MAPPER.reader()
                    .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                    .without(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
                    .readTree(json);
        } catch (JsonProcessingException exception) {
            if (exception.getOriginalMessage().startsWith("Duplicate field")) {
                throw new IllegalArgumentException("Clé JSON dupliquée.", exception);
            }
            throw new IllegalArgumentException("Document JSON mal formé.", exception);
        }
        if (!root.isObject() || root.size() != 1) {
            throw new IllegalArgumentException("Le JSON doit contenir une seule propriété racine.");
        }
        return root;
    }

    private static Element jsonToElement(Document document, String name, JsonNode value, int depth) {
        if (depth > MAX_ELEMENT_DEPTH) {
            throw new IllegalArgumentException("Profondeur maximale dépassée pour le document XML.");
        }
        if (name.contains(":")) {
            throw new IllegalArgumentException("Les espaces de noms XML ne sont pas pris en charge.");
        }
        Element element = document.createElement(name);
        if (value.isNull()) {
            return element;
        }
        if (value.isValueNode()) {
            element.appendChild(document.createTextNode(xmlText(value)));
            return element;
        }

        for (Map.Entry<String, JsonNode> property : value.properties()) {
            String key = property.getKey();
            JsonNode child = property.getValue();
            if (key.startsWith("@")) {
                String attribute = key.substring(1);
                if (attribute.contains(":") || attribute.equals("xmlns")) {
                    throw new IllegalArgumentException("Les espaces de noms XML ne sont pas pris en charge.");
                }
                element.setAttribute(attribute, xmlText(child));
            } else if (key.equals("#text")) {
                element.appendChild(document.createTextNode(xmlText(child)));
            } else {
                if (value.has("#text")) {
                    throw new IllegalArgumentException("Contenu mixte non pris en charge dans <" + name + ">.");
                }
                appendElements(element, key, child, depth + 1);
            }
        }
        return element;
    }

    private static void appendElements(Element parent, String name, JsonNode value, int depth) {
        Document document = parent.getOwnerDocument();
        if (!value.isArray()) {
            parent.appendChild(jsonToElement(document, name, value, depth));
            return;
        }
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Un tableau vide ne peut pas être représenté en XML.");
        }
        for (JsonNode item : value) {
            if (item.isArray()) {
                throw new IllegalArgumentException("Les tableaux directement imbriqués ne sont pas pris en charge.");
            }
            parent.appendChild(jsonToElement(document, name, item, depth));
        }
    }

    private static String xmlText(JsonNode value) {
        if (value.isContainerNode()) {
            throw new IllegalArgumentException("Un attribut ou #text doit contenir une valeur simple.");
        }
        String text = value.asText("");
        for (int i = 0; i < text.length(); ) {
            int character = text.codePointAt(i);
            boolean forbiddenControl = character < 0x20 && character != '\t' && character != '\n' && character != '\r';
            boolean isolatedSurrogate = character >= 0xD800 && character <= 0xDFFF;
            if (forbiddenControl || isolatedSurrogate || character == 0xFFFE || character == 0xFFFF) {
                throw new IllegalArgumentException("Caractère interdit en XML 1.0.");
            }
            i += Character.charCount(character);
        }
        return text;
    }

    private static String writeXml(Document document) throws TransformerException {
        TransformerFactory factory = TransformerFactory.newDefaultInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");

        Transformer transformer = factory.newTransformer();
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        transformer.setOutputProperty(OutputKeys.INDENT, "yes");
        transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4");

        StringWriter output = new StringWriter();
        transformer.transform(new DOMSource(document), new StreamResult(output));
        return output.toString().stripTrailing();
    }
}
