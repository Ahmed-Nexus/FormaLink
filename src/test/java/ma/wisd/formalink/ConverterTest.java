package ma.wisd.formalink;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConverterTest {
    private final ObjectMapper jsonMapper = new ObjectMapper();

    private String readExample(String file) throws IOException {
        try (InputStream input = getClass().getResourceAsStream("/public/examples/" + file)) {
            assertNotNull(input, file);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void keepsRootAttributesAndIndentedModuleArray() {
        String xml = """
                <etudiant id="001">
                    <nom>Ahmed</nom>
                    <master>WISD</master>
                    <module>XML</module>
                    <module>Java</module>
                </etudiant>
                """;
        String expected = """
                {
                  "etudiant": {
                    "@id": "001",
                    "nom": "Ahmed",
                    "master": "WISD",
                    "module": [
                      "XML",
                      "Java"
                    ]
                  }
                }
                """;

        assertEquals(expected.strip(), Converter.xmlToJson(xml).replace("\r\n", "\n"));
    }

    @Test
    void separatesPriceFromCurrency() throws IOException {
        assertConversion("<prix devise=\"MAD\">150</prix>", """
                {"prix": {"@devise": "MAD", "#text": "150"}}
                """);
    }

    @Test
    void preservesSimpleRootAndLeadingZeros() throws IOException {
        assertConversion("<code>001</code>", """
                {"code": "001"}
                """);
    }

    @Test
    void handlesEmptyElementsAndKeepsAttributes() throws IOException {
        assertConversion("""
                <fiche>
                    <nom/>
                    <adresse></adresse>
                    <ville>   </ville>
                    <photo type="png"/>
                </fiche>
                """, """
                {"fiche": {"nom": "", "adresse": "", "ville": "", "photo": {"@type": "png"}}}
                """);
    }

    @Test
    void convertsNestedStudentExample() throws IOException {
        String xml = readExample("etudiant.xml");
        String expected = readExample("etudiant.json");
        assertConversion(xml, expected);
    }

    @Test
    void groupsRepeatedObjectsEvenWhenSeparatedByOtherElements() throws IOException {
        assertConversion("""
                <classe>
                    <eleve id="01"><nom>A</nom></eleve>
                    <niveau>M1</niveau>
                    <eleve id="02"><nom>B</nom></eleve>
                    <eleve id="03"><nom>C</nom></eleve>
                </classe>
                """, """
                {"classe": {
                  "eleve": [
                    {"@id": "01", "nom": "A"},
                    {"@id": "02", "nom": "B"},
                    {"@id": "03", "nom": "C"}
                  ],
                  "niveau": "M1"
                }}
                """);
    }

    @Test
    void keepsAttributeAndChildWithSameName() throws IOException {
        assertConversion("<fiche id=\"001\"><id>002</id></fiche>", """
                {"fiche": {"@id": "001", "id": "002"}}
                """);
    }

    @Test
    void preservesAccentsSpecialCharactersAndInnerSpaces() throws IOException {
        assertConversion("""
                <libellé titre="L&apos;été &amp; l'hiver">
                    Fès  &amp;  Meknès &lt;3 &quot;WISD&quot;
                </libellé>
                """, """
                {"libellé": {"@titre": "L'été & l'hiver", "#text": "Fès  &  Meknès <3 \\"WISD\\""}}
                """);
    }

    @Test
    void combinesTextAndCdata() throws IOException {
        assertConversion("<note>Test <![CDATA[2 < 3 && 5 > 4]]> fini</note>", """
                {"note": "Test 2 < 3 && 5 > 4 fini"}
                """);
    }

    @Test
    void rejectsMissingOrBlankXml() {
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson(null));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson(""));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson("  \n\t "));
    }

    @Test
    void reportsLocationOfIncorrectClosingTag() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Converter.xmlToJson("<fiche>\n<nom>Ahmed</prenom></fiche>"));
        assertTrue(error.getMessage().contains("ligne 2"));
        assertTrue(error.getMessage().contains("colonne"));
    }

    @Test
    void rejectsMalformedDocuments() {
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson("<a/><b/>"));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson("<nom>Ahmed"));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson("<a>R & D</a>"));
    }

    @Test
    void rejectsMixedContentBeforeOrAfterChildren() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Converter.xmlToJson("<p>Bonjour <b>Ahmed</b> !</p>"));
        assertTrue(error.getMessage().contains("Contenu mixte"));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson("<p><b/>suite</p>"));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson("<p><![CDATA[texte]]><b/></p>"));
    }

    @Test
    void rejectsNamespacesOnElementsAndAttributes() {
        String[] documents = {
                "<fiche xmlns=\"urn:exemple\"/>",
                "<fiche><f:nom xmlns:f=\"urn:exemple\"/></fiche>",
                "<fiche xmlns:f=\"urn:exemple\" f:id=\"1\"/>",
                "<fiche xml:lang=\"fr\"/>"
        };
        for (String xml : documents) {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> Converter.xmlToJson(xml));
            assertTrue(error.getMessage().contains("espaces de noms"));
        }
    }

    @Test
    void rejectsDoctypeAndExternalEntities() {
        String doctype = "<!DOCTYPE fiche><fiche/>";
        String externalEntity = """
                <!DOCTYPE fiche [<!ENTITY valeur SYSTEM "urn:formalink:exemple">]>
                <fiche>&valeur;</fiche>
                """;
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson(doctype));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson(externalEntity));
    }

    @Test
    void rejectsExcessiveNestingBeforeRecursion() {
        String xml = "<niveau>".repeat(501) + "</niveau>".repeat(501);
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToJson(xml));
    }

    private void assertConversion(String xml, String expected) throws IOException {
        String actual = Converter.xmlToJson(xml);
        assertEquals(jsonMapper.readTree(expected), jsonMapper.readTree(actual));
    }

    @Test
    void jsonAndYamlExamplesDescribeTheSameStudent() throws IOException {
        YAMLMapper yamlMapper = new YAMLMapper();

        JsonNode jsonStudent = jsonMapper.readTree(readExample("etudiant.json"));
        JsonNode yamlStudent = yamlMapper.readTree(readExample("etudiant.yaml"));

        assertEquals("001", jsonStudent.at("/etudiant/@id").textValue());
        assertTrue(jsonStudent.at("/etudiant/modules/module").isArray());
        assertEquals(jsonStudent, yamlStudent);
    }

    @Test
    void writesIndentedStudentXml() {
        String json = """
                {"etudiant": {
                  "@id": "001",
                  "nom": "Ahmed",
                  "master": "WISD",
                  "module": ["XML", "Java"]
                }}
                """;
        String expected = """
                <etudiant id="001">
                    <nom>Ahmed</nom>
                    <master>WISD</master>
                    <module>XML</module>
                    <module>Java</module>
                </etudiant>
                """;
        assertEquals(expected.strip(), Converter.jsonToXml(json).replace("\r\n", "\n"));
    }

    @Test
    void writesSimpleRootsAndEmptyElements() {
        assertEquals("<code>001</code>", Converter.jsonToXml("{\"code\":\"001\"}"));
        assertEquals("<vide/>", Converter.jsonToXml("{\"vide\":null}"));
        assertEquals("<vide/>", Converter.jsonToXml("{\"vide\":{}}"));
        assertEquals("<vide/>", Converter.jsonToXml("{\"vide\":\"\"}"));
    }

    @Test
    void writesNumbersBooleansAndNulls() throws Exception {
        String json = """
                {"fiche": {"@actif": true, "age": 21, "prix": 123456789.123456789,
                           "inscrit": false, "ville": null, "note": [15, null, 17]}}
                """;
        assertSameXml("""
                <fiche actif="true"><age>21</age><prix>123456789.123456789</prix>
                    <inscrit>false</inscrit><ville/><note>15</note><note/><note>17</note>
                </fiche>
                """, Converter.jsonToXml(json));
    }

    @Test
    void writesTextWithAttributesInAnyOrder() {
        String json = """
                {"prix": {"#text": 150, "@devise": "MAD"}}
                """;
        assertEquals("<prix devise=\"MAD\">150</prix>", Converter.jsonToXml(json));
    }

    @Test
    void keepsEmptyAttributesAndDistinguishesChildrenWithTheSameName() throws Exception {
        String json = """
                {"fiche": {"@id": "001", "id": "002", "prix": {"@devise": null, "#text": null}}}
                """;
        assertSameXml("<fiche id=\"001\"><id>002</id><prix devise=\"\"/></fiche>", Converter.jsonToXml(json));
    }

    @Test
    void escapesTextAndAttributesWithoutLosingAccents() throws Exception {
        String json = """
                {"libellé": {"@titre": "L'été \\"à Fès\\" & <ici>", "#text": "2 < 3 & 5 > 4 à Meknès"}}
                """;
        String xml = Converter.jsonToXml(json);
        assertTrue(xml.contains("&amp;"));
        assertTrue(xml.contains("&lt;"));
        Element element = readRoot(xml);
        assertEquals("libellé", element.getTagName());
        assertEquals("L'été \"à Fès\" & <ici>", element.getAttribute("titre"));
        assertEquals("2 < 3 & 5 > 4 à Meknès", element.getTextContent());
    }

    @Test
    void writesRepeatedObjectsWithNestedArrays() throws Exception {
        String json = """
                {"classe": {"eleve": [
                  {"@id": "01", "nom": "Ahmed", "module": ["XML", "Java"]},
                  {"@id": "02", "nom": "Salma", "module": ["DOM"]}
                ]}}
                """;
        assertSameXml("""
                <classe>
                    <eleve id="01"><nom>Ahmed</nom><module>XML</module><module>Java</module></eleve>
                    <eleve id="02"><nom>Salma</nom><module>DOM</module></eleve>
                </classe>
                """, Converter.jsonToXml(json));
    }

    @Test
    void rejectsEmptyMalformedOrTrailingJson() {
        assertInvalidJson(null, "", "   \n\t", "{", "{\"a\":1,}", "{\"a\":1} {\"b\":2}", "{\"a\":1} texte");
    }

    @Test
    void requiresExactlyOneNamedRoot() {
        assertInvalidJson("{}", "null", "42", "true", "\"texte\"", "[]", "[{\"a\":1}]",
                "{\"a\":1,\"b\":2}", "{\"a\":[1]}", "{\"a\":[]}");
    }

    @Test
    void rejectsDuplicateKeysAtAnyDepth() {
        assertInvalidJson("{\"a\":1,\"a\":2}", "{\"a\":{\"b\":1,\"b\":2}}");
        String json = """
                {"classe": {"eleve": [{"@id": "01", "@id": "02"}]}}
                """;
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Converter.jsonToXml(json));
        assertTrue(error.getMessage().contains("dupliquée"));
    }

    @Test
    void rejectsInvalidXmlNamesAndNamespaceDeclarations() {
        assertInvalidJson("{\"\":1}", "{\"1nom\":1}", "{\"@id\":1}", "{\"#text\":1}",
                "{\"a\":{\"nom complet\":1}}", "{\"a\":{\"@\":1}}", "{\"a\":{\"@1id\":1}}",
                "{\"a:b\":1}", "{\"a\":{\"@xml:lang\":\"fr\"}}", "{\"a\":{\"@xmlns\":\"urn:test\"}}");
    }

    @Test
    void rejectsEmptyOrDirectlyNestedArrays() {
        assertInvalidJson("{\"a\":{\"b\":[]}}", "{\"a\":{\"b\":[1,[2]]}}");
    }

    @Test
    void rejectsObjectsAndArraysInAttributesOrText() {
        assertInvalidJson("{\"a\":{\"@id\":{}}}", "{\"a\":{\"@id\":[1]}}",
                "{\"a\":{\"#text\":{}}}", "{\"a\":{\"#text\":[1]}}");
    }

    @Test
    void rejectsMixedJsonContentInEitherOrder() {
        assertInvalidJson("{\"a\":{\"#text\":\"avant\",\"b\":1}}", "{\"a\":{\"b\":1,\"#text\":\"après\"}}");
    }

    @Test
    void rejectsCharactersForbiddenInXml() {
        assertInvalidJson("{\"a\":\"\\u0000\"}", "{\"a\":{\"@id\":\"\\u0001\"}}", "{\"a\":\"\\uD800\"}");
    }

    @Test
    void limitsJsonToXmlElementDepth() {
        String json = "{\"a\":".repeat(501) + "null" + "}".repeat(501);
        assertInvalidJson(json);
    }

    @Test
    void roundTripsStudentFile() throws Exception {
        String xml = readExample("etudiant.xml");
        assertSameXml(xml, Converter.jsonToXml(Converter.xmlToJson(xml)));
    }

    @Test
    void roundTripsNestedObjectsTextAndEmptyElements() throws Exception {
        String xml = """
                <catalogue>
                  <livre id="001"><titre>Été &amp; hiver</titre><prix devise="MAD">150</prix></livre>
                  <livre id="002"><titre>XML &lt; JSON</titre><prix/></livre>
                  <éditeur pays="Maroc" ville="Fès"/>
                </catalogue>
                """;
        assertSameXml(xml, Converter.jsonToXml(Converter.xmlToJson(xml)));
    }

    @Test
    void preservesXmlSyntaxWhenTheRootIsNamedHtml() throws Exception {
        String xml = """
                <html>
                    <head/>
                    <body><br/><img alt="Été &amp; hiver"/></body>
                </html>
                """;
        assertSameXml(xml, Converter.jsonToXml(Converter.xmlToJson(xml)));
        assertSameXml(xml, Converter.yamlToXml(Converter.xmlToYaml(xml)));
    }

    @Test
    void writesStudentAsYamlWithIndentedModules() throws Exception {
        String xml = """
                <etudiant id="001">
                    <nom>Ahmed</nom>
                    <master>WISD</master>
                    <module>XML</module>
                    <module>Java</module>
                </etudiant>
                """;
        String yaml = Converter.xmlToYaml(xml);
        String expected = """
                etudiant:
                  "@id": "001"
                  nom: Ahmed
                  master: WISD
                  module:
                    - XML
                    - Java
                """;
        YAMLMapper mapper = new YAMLMapper();
        assertEquals(mapper.readTree(expected), mapper.readTree(yaml));
        assertEquals(expected.strip(), yaml.replace("\r\n", "\n").strip());
        assertSameXml(xml, Converter.yamlToXml(expected));
    }

    @Test
    void readsYamlObjectsListsAndNulls() throws Exception {
        String yaml = """
                classe:
                  actif: true
                  eleve:
                    - "@id": "001"
                      nom: Ahmed
                      ville: Fès
                      note: [15, null, 17.50]
                    - "@id": "002"
                      nom: سلمى
                      ville: ~
                """;
        assertSameXml("""
                <classe>
                    <actif>true</actif>
                    <eleve id="001"><nom>Ahmed</nom><ville>Fès</ville><note>15</note><note/><note>17.50</note></eleve>
                    <eleve id="002"><nom>سلمى</nom><ville/></eleve>
                </classe>
                """, Converter.yamlToXml(yaml));
    }

    @Test
    void preservesLeadingZerosInQuotedAndPlainYaml() throws Exception {
        assertSameXml("<fiche id=\"001\"><code>0007</code><code>008</code><code>012</code></fiche>",
                Converter.yamlToXml("""
                        fiche:
                          "@id": 001
                          code: ["0007", 008, 012]
                        """));
    }

    @Test
    void roundTripsXmlThroughYamlWithAttributesTextAndSpecialCharacters() throws Exception {
        String xml = """
                <livre id="001">
                    <titre>Fès &amp; Meknès &lt;Maroc&gt;</titre>
                    <prix devise="MAD">150</prix>
                    <chapitre>XML</chapitre>
                    <chapitre>YAML</chapitre>
                    <vide/>
                </livre>
                """;
        String yaml = Converter.xmlToYaml(xml);
        assertSameXml(xml, Converter.yamlToXml(yaml));
    }

    @Test
    void roundTripsStudentYamlThroughXml() throws Exception {
        String yaml = readExample("etudiant.yaml");
        String xml = Converter.yamlToXml(yaml);
        assertSameXml(readExample("etudiant.xml"), xml);
        YAMLMapper mapper = new YAMLMapper();
        assertEquals(mapper.readTree(yaml), mapper.readTree(Converter.xmlToYaml(xml)));
    }

    @Test
    void keepsAmbiguousXmlTextAsYamlStrings() throws Exception {
        String xml = "<r><v>001</v><v>true</v><v>null</v><v>no</v><v>~</v><v/><v>3.50</v></r>";
        String yaml = Converter.xmlToYaml(xml);
        JsonNode values = new YAMLMapper().readTree(yaml).get("r").get("v");
        for (JsonNode value : values) {
            assertTrue(value.isTextual(), yaml);
        }
        assertSameXml(xml, Converter.yamlToXml(yaml));
    }

    @Test
    void rejectsEmptyMalformedAndMultipleYamlDocuments() {
        assertInvalidYaml(null, "", "  \n\t", "# vide", "---", "a: [1, 2",
                "a:\n  b: 1\n c: 2", "a: 1\n---\nb: 2", "---\na: 1\n...\n---\n");
        assertEquals("<a>1</a>", Converter.yamlToXml("---\na: 1\n..."));
    }

    @Test
    void rejectsDuplicateYamlKeysIncludingNestedKeys() {
        assertInvalidYaml("r: 1\nr: 2", "r:\n  a: 1\n  a: 2", "r: {a: 1, a: 2}",
                "r:\n  - nom: A\n    nom: B");
    }

    @Test
    void rejectsYamlWithoutASingleXmlRoot() {
        assertInvalidYaml("a: 1\nb: 2", "{}", "texte", "null", "- a\n- b", "r: [1, 2]");
    }

    @Test
    void rejectsYamlStructuresThatCannotBecomeXml() {
        assertInvalidYaml("1nom: A", "r: {a: []}", "r: {a: [[1]]}", "r: {\"@id\": [1]}",
                "r: {\"#text\": {x: 2}}", "r: {\"#text\": A, b: B}", "r: {\"@xmlns\": test}");
    }

    @Test
    void rejectsYamlAliasesAndExplicitTypes() {
        assertInvalidYaml("r:\n  a: &liste [1, 2]\n  b: *liste", "r: *absent",
                "r: !!binary QUJD", "r: !personne Ahmed", "r: !!set {a: null}");
    }

    @Test
    void enforcesYamlSizeDepthAndComplexityLimits() {
        String tooLong = "r: " + "a".repeat(1_000_000);
        String tooDeep = "{a: ".repeat(501) + "1" + "}".repeat(501);
        String tooManyValues = "r: {v: [" + "1,".repeat(50_001) + "2]}";
        assertThrows(IllegalArgumentException.class, () -> Converter.yamlToXml(tooLong));
        assertThrows(IllegalArgumentException.class, () -> Converter.yamlToXml(tooDeep));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Converter.yamlToXml(tooManyValues));
        assertTrue(error.getMessage().contains("complexe"));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToYaml("<r>" + tooLong + "</r>"));
    }

    @Test
    void limitsExpansionOfYamlListsIntoRepeatedTags() {
        String list = "r: {v: [" + "1,".repeat(10_000) + "2]}";
        String longNames = "r: {" + "a".repeat(501) + ": [" + "1,".repeat(2_000) + "2]}";
        assertInvalidYaml(list, longNames);
    }

    @Test
    void appliesExistingXmlRestrictionsToYamlOutput() {
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToYaml("<!DOCTYPE r><r/>"));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToYaml("<a>texte<b/></a>"));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToYaml("<a xmlns=\"urn:test\"/>"));
        assertThrows(IllegalArgumentException.class, () -> Converter.xmlToYaml("<a>"));
    }

    private void assertInvalidYaml(String... documents) {
        for (String yaml : documents) {
            assertThrows(IllegalArgumentException.class, () -> Converter.yamlToXml(yaml), yaml);
        }
    }

    private void assertInvalidJson(String... documents) {
        for (String json : documents) {
            assertThrows(IllegalArgumentException.class, () -> Converter.jsonToXml(json), json);
        }
    }

    private void assertSameXml(String expected, String actual) throws Exception {
        Element expectedRoot = readRoot(expected);
        Element actualRoot = readRoot(actual);
        removeIndentation(expectedRoot);
        removeIndentation(actualRoot);
        assertTrue(expectedRoot.isEqualNode(actualRoot), actual);
    }

    private Element readRoot(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultNSInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        InputSource source = new InputSource(new StringReader(xml));
        return factory.newDocumentBuilder().parse(source).getDocumentElement();
    }

    private void removeIndentation(Element element) {
        NodeList children = element.getChildNodes();
        if (children.getLength() == 1 && children.item(0).getNodeType() == Node.TEXT_NODE) {
            return;
        }
        for (int i = children.getLength() - 1; i >= 0; i--) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                removeIndentation((Element) child);
            } else if (child.getNodeType() == Node.TEXT_NODE && child.getNodeValue().isBlank()) {
                element.removeChild(child);
            }
        }
    }
}
