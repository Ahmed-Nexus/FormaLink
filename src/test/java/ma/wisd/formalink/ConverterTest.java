package ma.wisd.formalink;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConverterTest {
    private final ObjectMapper jsonMapper = new ObjectMapper();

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
        String xml = Files.readString(Path.of("examples/etudiant.xml"));
        String expected = Files.readString(Path.of("examples/etudiant.json"));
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

        JsonNode jsonStudent = jsonMapper.readTree(new File("examples/etudiant.json"));
        JsonNode yamlStudent = yamlMapper.readTree(new File("examples/etudiant.yaml"));

        assertEquals(jsonStudent, yamlStudent);
    }
}
