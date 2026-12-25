package ma.wisd.formalink;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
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

class XmlReader {
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    static JsonNode read(String xml) {
        Document document = parseXml(xml);
        Element root = document.getDocumentElement();
        ObjectNode result = NODES.objectNode();
        result.set(root.getTagName(), elementToJson(root));
        return result;
    }

    private static Document parseXml(String xml) {
        try {
            DocumentBuilder builder = createDocumentBuilder();
            InputSource source = new InputSource(new StringReader(xml));
            return builder.parse(source);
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
        factory.setAttribute("jdk.xml.maxElementDepth", Converter.MAX_ELEMENT_DEPTH);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);

        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setErrorHandler(new DefaultHandler());
        return builder;
    }

    private static JsonNode elementToJson(Element element) {
        rejectNamespace(element);
        ObjectNode object = NODES.objectNode();
        readAttributes(element, object);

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
        return elementValue(element, object, value, hasChildElements);
    }

    private static JsonNode elementValue(Element element, ObjectNode object, String value, boolean hasChildElements) {
        if (hasChildElements && !value.isEmpty()) {
            throw new IllegalArgumentException("Contenu mixte non pris en charge dans <" + element.getTagName() + ">.");
        }
        if (!hasChildElements && !element.hasAttributes()) {
            return NODES.textNode(value);
        }
        if (!value.isEmpty()) {
            object.put("#text", value);
        }
        return object;
    }

    private static void readAttributes(Element element, ObjectNode object) {
        NamedNodeMap attributes = element.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            Node attribute = attributes.item(i);
            rejectNamespace(attribute);
            object.put("@" + attribute.getNodeName(), attribute.getNodeValue());
        }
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
