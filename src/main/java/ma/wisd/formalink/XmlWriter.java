package ma.wisd.formalink;

import com.fasterxml.jackson.databind.JsonNode;
import org.w3c.dom.DOMException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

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
import java.io.StringWriter;
import java.util.Map;

class XmlWriter {
    private static final int MAX_LIST_ITEMS = 10_000;

    static String treeToXml(JsonNode root) {
        if (root == null || !root.isObject() || root.size() != 1) {
            throw new IllegalArgumentException("Le document doit contenir une seule propriété racine.");
        }
        Map.Entry<String, JsonNode> property = root.properties().iterator().next();
        String rootName = property.getKey();
        JsonNode rootValue = property.getValue();
        if (rootValue.isArray()) {
            throw new IllegalArgumentException("La racine XML ne peut pas être un tableau.");
        }

        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultNSInstance();
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document document = builder.newDocument();
            Element element = nodeToElement(document, rootName, rootValue, 1);
            document.appendChild(element);
            return writeXml(document);
        } catch (DOMException exception) {
            throw new IllegalArgumentException("Nom d'élément ou d'attribut XML invalide.", exception);
        } catch (ParserConfigurationException | TransformerException exception) {
            throw new IllegalStateException("Impossible de générer le XML.", exception);
        }
    }

    private static Element nodeToElement(Document document, String name, JsonNode value, int depth) {
        if (depth > Converter.MAX_ELEMENT_DEPTH) {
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

        appendProperties(element, value, depth);
        return element;
    }

    private static void appendProperties(Element element, JsonNode value, int depth) {
        Document document = element.getOwnerDocument();
        for (Map.Entry<String, JsonNode> property : value.properties()) {
            String key = property.getKey();
            JsonNode child = property.getValue();
            if (key.startsWith("@")) {
                setAttribute(element, key.substring(1), child);
            } else if (key.equals("#text")) {
                element.appendChild(document.createTextNode(xmlText(child)));
            } else {
                if (value.has("#text")) {
                    throw new IllegalArgumentException("Contenu mixte non pris en charge dans <" + element.getTagName() + ">.");
                }
                appendElements(element, key, child, depth + 1);
            }
        }
    }

    private static void setAttribute(Element element, String name, JsonNode value) {
        if (name.contains(":") || name.equals("xmlns")) {
            throw new IllegalArgumentException("Les espaces de noms XML ne sont pas pris en charge.");
        }
        element.setAttribute(name, xmlText(value));
    }

    private static void appendElements(Element parent, String name, JsonNode value, int depth) {
        Document document = parent.getOwnerDocument();
        if (!value.isArray()) {
            parent.appendChild(nodeToElement(document, name, value, depth));
            return;
        }
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Un tableau vide ne peut pas être représenté en XML.");
        }
        long totalNameLength = (long) name.length() * value.size();
        if (value.size() > MAX_LIST_ITEMS || totalNameLength > Converter.MAX_INPUT_LENGTH) {
            throw new IllegalArgumentException("Trop de balises ou de caractères à générer pour cette liste.");
        }
        for (JsonNode item : value) {
            if (item.isArray()) {
                throw new IllegalArgumentException("Les tableaux directement imbriqués ne sont pas pris en charge.");
            }
            parent.appendChild(nodeToElement(document, name, item, depth));
        }
    }

    private static String xmlText(JsonNode value) {
        if (value.isContainerNode()) {
            throw new IllegalArgumentException("Un attribut ou #text doit contenir une valeur simple.");
        }
        String text = value.asText("");
        int index = 0;
        while (index < text.length()) {
            int character = text.codePointAt(index);
            boolean forbiddenControl = character < 0x20 && character != '\t' && character != '\n' && character != '\r';
            boolean isolatedSurrogate = character >= 0xD800 && character <= 0xDFFF;
            if (forbiddenControl || isolatedSurrogate || character == 0xFFFE || character == 0xFFFF) {
                throw new IllegalArgumentException("Caractère interdit en XML 1.0.");
            }
            index += Character.charCount(character);
        }
        return text;
    }

    private static String writeXml(Document document) throws TransformerException {
        TransformerFactory factory = TransformerFactory.newDefaultInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");

        Transformer transformer = factory.newTransformer();
        transformer.setOutputProperty(OutputKeys.METHOD, "xml");
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        transformer.setOutputProperty(OutputKeys.INDENT, "yes");
        transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4");

        StringWriter output = new StringWriter();
        transformer.transform(new DOMSource(document), new StreamResult(output));
        return output.toString().stripTrailing();
    }
}
