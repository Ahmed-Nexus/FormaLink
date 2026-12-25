package ma.wisd.formalink;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.core.util.Separators;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import java.io.IOException;
import java.io.StringReader;

public class Converter {
    private static final ObjectMapper MAPPER = new ObjectMapper();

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
        factory.setAttribute("jdk.xml.maxElementDepth", 500);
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
}
